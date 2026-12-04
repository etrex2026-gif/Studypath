package com.example.domain.engine

import com.example.domain.model.*
import com.example.util.StudyDate

object ScheduleRecurrenceEngine {

    fun occurrenceId(scheduleId: String, date: StudyDate): String =
        "${scheduleId}_${date.toIsoString()}"

    fun occursOnDate(schedule: StudySchedule, date: StudyDate, includeDisabled: Boolean = false): Boolean {
        if (!includeDisabled && !schedule.enabled) return false
        if (date < schedule.startDate) return false
        if (schedule.endDate != null && date > schedule.endDate) return false

        return when (schedule.repeat.type) {
            RepeatType.ONCE -> date == schedule.startDate
            RepeatType.DAILY -> true
            RepeatType.WEEKLY -> date.weekday in schedule.repeat.weekdays
            RepeatType.EVERY_N_DAYS -> {
                val interval = schedule.repeat.intervalDays ?: return false
                if (interval <= 0) return false
                val diff = schedule.startDate.daysUntil(date)
                diff >= 0 && (diff % interval.toLong() == 0L)
            }
        }
    }

    /**
     * Counts 1-based occurrence index starting strictly from schedule.startDate (not last-opened date).
     */
    fun occurrenceSequenceNumber(schedule: StudySchedule, targetDate: StudyDate): Int {
        if (!occursOnDate(schedule, targetDate, includeDisabled = true)) return 0
        return when (schedule.repeat.type) {
            RepeatType.ONCE -> 1
            RepeatType.DAILY -> (schedule.startDate.daysUntil(targetDate) + 1L).toInt()
            RepeatType.EVERY_N_DAYS -> {
                val interval = schedule.repeat.intervalDays ?: 1
                ((schedule.startDate.daysUntil(targetDate) / interval.toLong()) + 1L).toInt()
            }
            RepeatType.WEEKLY -> {
                var count = 0
                var cursor = schedule.startDate
                while (cursor <= targetDate) {
                    if (cursor.weekday in schedule.repeat.weekdays) count++
                    cursor = cursor.plusDays(1)
                }
                count
            }
        }
    }

    fun resolveContent(
        schedule: StudySchedule,
        date: StudyDate,
        packagesById: Map<String, ContentPackage>,
    ): OccurrenceContentState {
        val pkgId = schedule.packageId?.takeIf { it.isNotBlank() }
            ?: return OccurrenceContentState.ContentNotAssigned
        val pkg = packagesById[pkgId]
            ?: return OccurrenceContentState.PackageMissing(pkgId)

        // 1. Explicit dateOverride takes precedence over weekday/sequence mapping
        val overrideDay = pkg.days.firstOrNull { it.dateOverride == date }
        if (overrideDay != null) {
            return if (overrideDay.restDay) {
                OccurrenceContentState.RestDay(pkg, overrideDay)
            } else {
                OccurrenceContentState.LessonReady(pkg, overrideDay)
            }
        }

        // 2. Match weekday or sequential occurrence
        return when (schedule.contentMapping) {
            ContentMapping.MATCH_WEEKDAY -> {
                val matched = pkg.days.firstOrNull { it.dayKey == date.weekday }
                when {
                    matched == null -> OccurrenceContentState.WeekdayMissingInPackage(pkg, date.weekday)
                    matched.restDay -> OccurrenceContentState.RestDay(pkg, matched)
                    else -> OccurrenceContentState.LessonReady(pkg, matched)
                }
            }
            ContentMapping.SEQUENTIAL_OCCURRENCE -> {
                val sortedDays = pkg.days.sortedBy { it.sequenceNumber }
                if (sortedDays.isEmpty()) {
                    return OccurrenceContentState.SequenceExhausted(pkg)
                }
                val occIndex = occurrenceSequenceNumber(schedule, date)
                if (occIndex <= 0) {
                    return OccurrenceContentState.SequenceExhausted(pkg)
                }
                val resolvedDay = if (occIndex <= sortedDays.size) {
                    sortedDays[occIndex - 1]
                } else {
                    when (schedule.sequenceBehavior) {
                        SequenceBehavior.STOP_AFTER_LAST -> return OccurrenceContentState.SequenceExhausted(pkg)
                        SequenceBehavior.REPEAT_FROM_FIRST -> sortedDays[(occIndex - 1) % sortedDays.size]
                    }
                }
                if (resolvedDay.restDay) {
                    OccurrenceContentState.RestDay(pkg, resolvedDay)
                } else {
                    OccurrenceContentState.LessonReady(pkg, resolvedDay)
                }
            }
        }
    }

    fun generateOccurrencesForDate(
        date: StudyDate,
        schedules: List<StudySchedule>,
        subjectsById: Map<String, Subject>,
        packagesById: Map<String, ContentPackage>,
        completedOccurrenceIds: Set<String>,
        activeOccurrenceId: String?,
        includeDisabled: Boolean = false,
    ): List<ScheduledOccurrence> {
        val matching = schedules
            .filter { occursOnDate(it, date, includeDisabled = includeDisabled) }
            .sortedWith(compareBy({ it.startTime }, { it.endTime }))

        val overlappingIds = mutableSetOf<String>()
        for (i in matching.indices) {
            for (j in i + 1 until matching.size) {
                if (timesOverlap(matching[i], matching[j])) {
                    overlappingIds.add(matching[i].scheduleId)
                    overlappingIds.add(matching[j].scheduleId)
                }
            }
        }

        return matching.map { sched ->
            val occId = occurrenceId(sched.scheduleId, date)
            ScheduledOccurrence(
                occurrenceId = occId,
                date = date,
                schedule = sched,
                subject = subjectsById[sched.subjectId],
                contentState = resolveContent(sched, date, packagesById),
                isCompleted = occId in completedOccurrenceIds,
                isInProgress = occId == activeOccurrenceId && occId !in completedOccurrenceIds,
                hasOverlap = sched.scheduleId in overlappingIds,
            )
        }
    }

    /**
     * Checks a candidate schedule against existing schedules across up to 90 days from startDate
     * (and endDate if earlier) to catch any real date + time conflict.
     */
    fun detectConflicts(
        candidate: StudySchedule,
        existingSchedules: List<StudySchedule>,
        lookaheadDays: Int = 90,
    ): List<ScheduleConflict> {
        if (!candidate.enabled) return emptyList()
        val others = existingSchedules.filter { it.enabled && it.scheduleId != candidate.scheduleId }
        if (others.isEmpty()) return emptyList()

        val conflicts = mutableListOf<ScheduleConflict>()
        val windowEnd = candidate.endDate ?: candidate.startDate.plusDays(lookaheadDays)
        val hardEnd = minOf(windowEnd, candidate.startDate.plusDays(lookaheadDays))

        var cursor = candidate.startDate
        while (cursor <= hardEnd) {
            if (occursOnDate(candidate, cursor)) {
                for (other in others) {
                    if (occursOnDate(other, cursor) && timesOverlap(candidate, other)) {
                        conflicts.add(
                            ScheduleConflict(
                                date = cursor,
                                firstSectionName = candidate.sectionName,
                                firstStartTime = candidate.startTime,
                                firstEndTime = candidate.endTime,
                                secondSectionName = other.sectionName,
                                secondStartTime = other.startTime,
                                secondEndTime = other.endTime,
                            )
                        )
                        if (conflicts.size >= 5) return conflicts
                    }
                }
            }
            cursor = cursor.plusDays(1)
        }
        return conflicts
    }

    fun timesOverlap(a: StudySchedule, b: StudySchedule): Boolean {
        return a.startTime < b.endTime && b.startTime < a.endTime
    }

    fun validateScheduleTimes(startTime: com.example.util.StudyTime, endTime: com.example.util.StudyTime): String? {
        return when {
            endTime < startTime ->
                "Cross-midnight sessions (where end time is earlier than start time) are not supported in StudyPath v1. Please split into separate day sessions."
            endTime == startTime ->
                "End time must be later than start time."
            else -> null
        }
    }
}
