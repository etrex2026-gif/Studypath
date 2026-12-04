package com.example.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val scheduler = ReminderScheduler(context)
        scheduler.ensureNotificationChannel()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val notificationId = intent.getIntExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, 1001)
        val profileId = intent.getStringExtra(ReminderScheduler.EXTRA_PROFILE_ID).orEmpty()
        val profileName = intent.getStringExtra(ReminderScheduler.EXTRA_PROFILE_NAME).orEmpty()
        val scheduleId = intent.getStringExtra(ReminderScheduler.EXTRA_SCHEDULE_ID).orEmpty()
        val sectionName = intent.getStringExtra(ReminderScheduler.EXTRA_SECTION_NAME).orEmpty()
        val subjectName = intent.getStringExtra(ReminderScheduler.EXTRA_SUBJECT_NAME).orEmpty()
        val learningMode = intent.getStringExtra(ReminderScheduler.EXTRA_LEARNING_MODE).orEmpty()
        val occurrenceDate = intent.getStringExtra(ReminderScheduler.EXTRA_OCCURRENCE_DATE).orEmpty()
        val startTime = intent.getStringExtra(ReminderScheduler.EXTRA_START_TIME).orEmpty()
        val minutesBefore = intent.getIntExtra(ReminderScheduler.EXTRA_MINUTES_BEFORE, 0)

        val tapIntent = ReminderScheduler.createLaunchIntent(
            context = context,
            profileId = profileId,
            scheduleId = scheduleId,
            occurrenceDate = occurrenceDate,
        )
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val timingText = if (minutesBefore <= 0) "Starting now ($startTime)" else "Starts in $minutesBefore min ($startTime)"
        val title = "$subjectName: $sectionName"
        val body = if (profileName.isNotBlank()) {
            "$profileName • $learningMode • $timingText"
        } else {
            "$learningMode • $timingText"
        }

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }
}
