package com.example.domain.model

import com.example.util.StudyDate
import com.example.util.StudyTime
import com.example.util.StudyWeekday

enum class RepeatType(val label: String) {
    ONCE("Once"),
    WEEKLY("Selected Weekdays"),
    DAILY("Daily"),
    EVERY_N_DAYS("Every N Days");

    companion object {
        fun fromString(value: String?): RepeatType =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: WEEKLY
    }
}

data class RepeatRule(
    val type: RepeatType,
    val weekdays: List<StudyWeekday> = emptyList(),
    val intervalDays: Int? = null,
)

enum class ContentMapping(val label: String) {
    MATCH_WEEKDAY("Match package weekday"),
    SEQUENTIAL_OCCURRENCE("Next lesson in sequence");

    companion object {
        fun fromString(value: String?): ContentMapping =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: MATCH_WEEKDAY
    }
}

enum class SequenceBehavior(val label: String) {
    STOP_AFTER_LAST("Stop after last lesson"),
    REPEAT_FROM_FIRST("Repeat from first lesson");

    companion object {
        fun fromString(value: String?): SequenceBehavior =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: STOP_AFTER_LAST
    }
}

data class ReminderConfig(
    val enabled: Boolean = true,
    val minutesBefore: Int = 10,
)

data class StudySchedule(
    val scheduleId: String,
    val sectionName: String,
    val subjectId: String,
    val learningMode: LearningMode,
    val startTime: StudyTime,
    val endTime: StudyTime,
    val startDate: StudyDate,
    val endDate: StudyDate? = null,
    val repeat: RepeatRule,
    val contentMapping: ContentMapping,
    val sequenceBehavior: SequenceBehavior = SequenceBehavior.STOP_AFTER_LAST,
    val packageId: String? = null,
    val reminder: ReminderConfig = ReminderConfig(),
    val enabled: Boolean = true,
)

data class SchedulesFile(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val schedules: List<StudySchedule> = emptyList(),
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}

sealed class OccurrenceContentState {
    data class LessonReady(
        val contentPackage: ContentPackage,
        val day: PackageDay,
    ) : OccurrenceContentState()

    data class RestDay(
        val contentPackage: ContentPackage,
        val day: PackageDay,
    ) : OccurrenceContentState()

    data object ContentNotAssigned : OccurrenceContentState()
    data class PackageMissing(val missingPackageId: String) : OccurrenceContentState()
    data class SequenceExhausted(val contentPackage: ContentPackage) : OccurrenceContentState()
    data class WeekdayMissingInPackage(val contentPackage: ContentPackage, val weekday: StudyWeekday) : OccurrenceContentState()
}

data class ScheduledOccurrence(
    val occurrenceId: String,
    val date: StudyDate,
    val schedule: StudySchedule,
    val subject: Subject?,
    val contentState: OccurrenceContentState,
    val isCompleted: Boolean,
    val isInProgress: Boolean,
    val hasOverlap: Boolean = false,
)

data class ScheduleConflict(
    val date: StudyDate,
    val firstSectionName: String,
    val firstStartTime: StudyTime,
    val firstEndTime: StudyTime,
    val secondSectionName: String,
    val secondStartTime: StudyTime,
    val secondEndTime: StudyTime,
)
