package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.repository.ProfileRepository
import com.example.data.repository.ScheduleRepository
import com.example.data.repository.SettingsRepository
import com.example.data.repository.SubjectRepository
import com.example.domain.engine.ScheduleRecurrenceEngine
import com.example.util.AtomicFileStore
import com.example.util.JsonValue
import com.example.util.StudyDate
import com.example.util.StudyJson
import java.io.File

sealed class ReminderScheduleStatus {
    data class Scheduled(val upcomingCount: Int) : ReminderScheduleStatus()
    data object DisabledInAppSettings : ReminderScheduleStatus()
    data object PermissionDenied : ReminderScheduleStatus()
    data object OsNotificationsBlocked : ReminderScheduleStatus()
}

class ReminderScheduler(private val context: Context) {

    private val store = AtomicFileStore(context)
    private val settingsRepo = SettingsRepository(store)
    private val profileRepo = ProfileRepository(store)
    private val scheduleRepo = ScheduleRepository(store)
    private val subjectRepo = SubjectRepository(store)

    private fun registryFile(): File = File(context.filesDir, "app-data/scheduled-reminders.json")

    fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Study Session Reminders",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Offline local reminders before your scheduled StudyPath sessions."
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun checkNotificationAvailability(): ReminderScheduleStatus {
        val settings = settingsRepo.loadSettings()
        if (!settings.notificationsEnabled) return ReminderScheduleStatus.DisabledInAppSettings
        if (!hasNotificationPermission()) return ReminderScheduleStatus.PermissionDenied
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return ReminderScheduleStatus.OsNotificationsBlocked
        }
        return ReminderScheduleStatus.Scheduled(0)
    }

    /**
     * Cancels all previously registered reminders and schedules upcoming occurrences
     * across all profiles for the next 14 days without duplicates.
     */
    @Synchronized
    fun rescheduleAllProfiles(): ReminderScheduleStatus {
        ensureNotificationChannel()
        cancelAllRegisteredAlarms()

        val availability = checkNotificationAvailability()
        if (availability !is ReminderScheduleStatus.Scheduled) {
            return availability
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nowMillis = System.currentTimeMillis()
        val today = StudyDate.today()
        val profiles = profileRepo.listProfiles()

        val scheduledEntries = mutableListOf<JsonValue.Obj>()
        val seenKeys = mutableSetOf<String>()

        for (profile in profiles) {
            val schedules = scheduleRepo.loadSchedules(profile.profileId)
            val subjectsById = subjectRepo.loadSubjects(profile.profileId).associateBy { it.subjectId }

            for (offset in 0 until LOOKAHEAD_DAYS) {
                val date = today.plusDays(offset)
                for (sched in schedules) {
                    if (!sched.enabled || !sched.reminder.enabled) continue
                    if (!ScheduleRecurrenceEngine.occursOnDate(sched, date)) continue

                    val cal = date.toLocalCalendar(sched.startTime.hour, sched.startTime.minute)
                    val triggerMillis = cal.timeInMillis - (sched.reminder.minutesBefore * 60_000L)
                    if (triggerMillis <= nowMillis) continue

                    val uniqueKey = "${profile.profileId}|${sched.scheduleId}|${date.toIsoString()}"
                    if (!seenKeys.add(uniqueKey)) continue

                    val requestCode = uniqueKey.hashCode()
                    val subjectName = subjectsById[sched.subjectId]?.name ?: "Study"
                    val pendingIntent = buildReminderPendingIntent(
                        requestCode = requestCode,
                        profileId = profile.profileId,
                        profileName = profile.name,
                        scheduleId = sched.scheduleId,
                        sectionName = sched.sectionName,
                        subjectName = subjectName,
                        learningMode = sched.learningMode.label,
                        occurrenceDate = date.toIsoString(),
                        startTimeText = sched.startTime.format12Hour(),
                        minutesBefore = sched.reminder.minutesBefore,
                    )

                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        pendingIntent,
                    )

                    scheduledEntries.add(
                        StudyJson.objOf(
                            "requestCode" to StudyJson.num(requestCode),
                            "uniqueKey" to StudyJson.str(uniqueKey),
                            "triggerAtMillis" to StudyJson.num(triggerMillis),
                        )
                    )
                }
            }
        }

        store.writeJsonAtomically(
            registryFile(),
            StudyJson.objOf(
                "formatVersion" to StudyJson.num(1),
                "alarms" to StudyJson.arr(scheduledEntries),
            ),
        )

        return ReminderScheduleStatus.Scheduled(scheduledEntries.size)
    }

    @Synchronized
    fun cancelAllRegisteredAlarms() {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val obj = store.readJsonObjectOrNull(registryFile())
        val items = obj?.arrOrNull("alarms")?.items ?: emptyList()
        for (item in items) {
            val aObj = item as? JsonValue.Obj ?: continue
            val reqCode = aObj.intOrNull("requestCode") ?: continue
            val intent = Intent(context, ReminderReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
        if (registryFile().exists()) {
            store.writeJsonAtomically(
                registryFile(),
                StudyJson.objOf("formatVersion" to StudyJson.num(1), "alarms" to StudyJson.arr(emptyList())),
            )
        }
    }

    private fun buildReminderPendingIntent(
        requestCode: Int,
        profileId: String,
        profileName: String,
        scheduleId: String,
        sectionName: String,
        subjectName: String,
        learningMode: String,
        occurrenceDate: String,
        startTimeText: String,
        minutesBefore: Int,
    ): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_NOTIFICATION_ID, requestCode)
            putExtra(EXTRA_PROFILE_ID, profileId)
            putExtra(EXTRA_PROFILE_NAME, profileName)
            putExtra(EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(EXTRA_SECTION_NAME, sectionName)
            putExtra(EXTRA_SUBJECT_NAME, subjectName)
            putExtra(EXTRA_LEARNING_MODE, learningMode)
            putExtra(EXTRA_OCCURRENCE_DATE, occurrenceDate)
            putExtra(EXTRA_START_TIME, startTimeText)
            putExtra(EXTRA_MINUTES_BEFORE, minutesBefore)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_ID = "studypath_reminders"
        const val LOOKAHEAD_DAYS = 14

        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_PROFILE_ID = "extra_profile_id"
        const val EXTRA_PROFILE_NAME = "extra_profile_name"
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
        const val EXTRA_SECTION_NAME = "extra_section_name"
        const val EXTRA_SUBJECT_NAME = "extra_subject_name"
        const val EXTRA_LEARNING_MODE = "extra_learning_mode"
        const val EXTRA_OCCURRENCE_DATE = "extra_occurrence_date"
        const val EXTRA_START_TIME = "extra_start_time"
        const val EXTRA_MINUTES_BEFORE = "extra_minutes_before"

        fun createLaunchIntent(
            context: Context,
            profileId: String,
            scheduleId: String,
            occurrenceDate: String,
        ): Intent {
            return Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_PROFILE_ID, profileId)
                putExtra(EXTRA_SCHEDULE_ID, scheduleId)
                putExtra(EXTRA_OCCURRENCE_DATE, occurrenceDate)
            }
        }
    }
}
