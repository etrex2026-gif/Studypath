package com.example.data.repository

import com.example.domain.model.*
import com.example.util.*
import java.util.UUID

class ScheduleRepository(private val store: AtomicFileStore) {

    fun loadSchedules(profileId: String): List<StudySchedule> {
        val obj = store.readJsonObjectOrNull(store.schedulesFile(profileId)) ?: return emptyList()
        val arr = obj.arrOrNull("schedules") ?: return emptyList()
        return arr.items.mapNotNull { item -> parseSchedule(item as? JsonValue.Obj) }
    }

    fun saveSchedules(profileId: String, schedules: List<StudySchedule>) {
        store.ensureProfileStructure(profileId)
        val json = toJson(SchedulesFile(SchedulesFile.CURRENT_FORMAT_VERSION, schedules))
        store.writeJsonAtomically(store.schedulesFile(profileId), json)
    }

    fun upsertSchedule(profileId: String, schedule: StudySchedule): List<StudySchedule> {
        val current = loadSchedules(profileId)
        val exists = current.any { it.scheduleId == schedule.scheduleId }
        val updated = if (exists) {
            current.map { if (it.scheduleId == schedule.scheduleId) schedule else it }
        } else {
            current + schedule
        }
        saveSchedules(profileId, updated)
        return updated
    }

    fun newScheduleId(): String = "schedule_${UUID.randomUUID().toString().replace("-", "").take(10)}"

    fun toggleEnabled(profileId: String, scheduleId: String): List<StudySchedule> {
        val updated = loadSchedules(profileId).map {
            if (it.scheduleId == scheduleId) it.copy(enabled = !it.enabled) else it
        }
        saveSchedules(profileId, updated)
        return updated
    }

    fun duplicateSchedule(profileId: String, scheduleId: String): StudySchedule? {
        val current = loadSchedules(profileId)
        val original = current.firstOrNull { it.scheduleId == scheduleId } ?: return null
        val copy = original.copy(
            scheduleId = newScheduleId(),
            sectionName = "${original.sectionName} (Copy)",
        )
        saveSchedules(profileId, current + copy)
        return copy
    }

    fun deleteSchedule(profileId: String, scheduleId: String): List<StudySchedule> {
        val updated = loadSchedules(profileId).filterNot { it.scheduleId == scheduleId }
        saveSchedules(profileId, updated)
        return updated
    }

    fun deleteSchedulesForSubject(profileId: String, subjectId: String): List<StudySchedule> {
        val updated = loadSchedules(profileId).filterNot { it.subjectId == subjectId }
        saveSchedules(profileId, updated)
        return updated
    }

    fun assignPackage(profileId: String, scheduleId: String, packageId: String?): List<StudySchedule> {
        val updated = loadSchedules(profileId).map {
            if (it.scheduleId == scheduleId) it.copy(packageId = packageId) else it
        }
        saveSchedules(profileId, updated)
        return updated
    }

    private fun parseSchedule(obj: JsonValue.Obj?): StudySchedule? {
        if (obj == null) return null
        val id = obj.stringOrNull("scheduleId") ?: return null
        val sectionName = obj.stringOrNull("sectionName") ?: return null
        val subjectId = obj.stringOrNull("subjectId") ?: return null
        val mode = LearningMode.fromString(obj.stringOrNull("learningMode")) ?: return null
        val startTime = StudyTime.parseOrNull(obj.stringOrNull("startTime")) ?: return null
        val endTime = StudyTime.parseOrNull(obj.stringOrNull("endTime")) ?: return null
        val startDate = StudyDate.parseOrNull(obj.stringOrNull("startDate")) ?: return null
        val endDate = StudyDate.parseOrNull(obj.stringOrNull("endDate"))

        val repeatObj = obj.objOrNull("repeat") ?: return null
        val repeatType = RepeatType.fromString(repeatObj.stringOrNull("type"))
        val weekdays = repeatObj.arrOrNull("weekdays")?.items
            ?.mapNotNull { StudyWeekday.fromString((it as? JsonValue.Str)?.value) }
            ?: emptyList()
        val intervalDays = repeatObj.intOrNull("intervalDays")

        val contentMapping = ContentMapping.fromString(obj.stringOrNull("contentMapping"))
        val sequenceBehavior = SequenceBehavior.fromString(obj.stringOrNull("sequenceBehavior"))
        val packageId = obj.stringOrNull("packageId")

        val remObj = obj.objOrNull("reminder")
        val reminder = ReminderConfig(
            enabled = remObj?.boolOrNull("enabled") ?: true,
            minutesBefore = remObj?.intOrNull("minutesBefore") ?: 10,
        )
        val enabled = obj.boolOrNull("enabled") ?: true

        return StudySchedule(
            scheduleId = id,
            sectionName = sectionName,
            subjectId = subjectId,
            learningMode = mode,
            startTime = startTime,
            endTime = endTime,
            startDate = startDate,
            endDate = endDate,
            repeat = RepeatRule(repeatType, weekdays, intervalDays),
            contentMapping = contentMapping,
            sequenceBehavior = sequenceBehavior,
            packageId = packageId,
            reminder = reminder,
            enabled = enabled,
        )
    }

    fun toJson(file: SchedulesFile): JsonValue.Obj = StudyJson.objOf(
        "formatVersion" to StudyJson.num(file.formatVersion),
        "schedules" to StudyJson.arr(file.schedules.map { s ->
            StudyJson.objOf(
                "scheduleId" to StudyJson.str(s.scheduleId),
                "sectionName" to StudyJson.str(s.sectionName),
                "subjectId" to StudyJson.str(s.subjectId),
                "learningMode" to StudyJson.str(s.learningMode.name),
                "startTime" to StudyJson.str(s.startTime.toIsoString()),
                "endTime" to StudyJson.str(s.endTime.toIsoString()),
                "startDate" to StudyJson.str(s.startDate.toIsoString()),
                "endDate" to StudyJson.str(s.endDate?.toIsoString()),
                "repeat" to StudyJson.objOf(
                    "type" to StudyJson.str(s.repeat.type.name),
                    "weekdays" to StudyJson.arr(s.repeat.weekdays.map { StudyJson.str(it.name) }),
                    "intervalDays" to StudyJson.num(s.repeat.intervalDays),
                ),
                "contentMapping" to StudyJson.str(s.contentMapping.name),
                "sequenceBehavior" to StudyJson.str(s.sequenceBehavior.name),
                "packageId" to StudyJson.str(s.packageId),
                "reminder" to StudyJson.objOf(
                    "enabled" to StudyJson.bool(s.reminder.enabled),
                    "minutesBefore" to StudyJson.num(s.reminder.minutesBefore),
                ),
                "enabled" to StudyJson.bool(s.enabled),
            )
        }),
    )
}
