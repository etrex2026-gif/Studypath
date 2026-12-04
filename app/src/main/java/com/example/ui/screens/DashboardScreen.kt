package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.*
import com.example.notifications.ReminderScheduleStatus
import com.example.ui.StudyPathUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LearningModeBadge
import com.example.ui.components.ProfileAvatar
import com.example.ui.components.SubjectDot
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Indigo500
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy950
import com.example.util.StudyTime
import java.io.File

@Composable
fun DashboardScreen(
    state: StudyPathUiState,
    profilePhotoFile: File?,
    onSwitchProfile: () -> Unit,
    onStartOccurrence: (ScheduledOccurrence) -> Unit,
    onContinueActiveSession: (ActiveSessionSnapshot) -> Unit,
    onAssignContentToSchedule: (StudySchedule) -> Unit,
    onCreateSchedule: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val profile = state.activeProfile ?: return
    val nowTime = StudyTime.now()
    val nextSession = state.todayOccurrences.firstOrNull { occ ->
        !occ.isCompleted && occ.schedule.endTime >= nowTime &&
            occ.contentState !is OccurrenceContentState.RestDay
    } ?: state.todayOccurrences.firstOrNull { occ ->
        !occ.isCompleted && occ.contentState !is OccurrenceContentState.RestDay
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header with Student Photo, Greeting, Date & Switch/Lock
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Navy950, Navy800, Indigo500)))
                    .padding(20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ProfileAvatar(
                        name = profile.name,
                        photoFile = profilePhotoFile,
                        size = 56.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hi, ${profile.name}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = state.todayDate.formatFriendly(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFCBD5E1),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onSwitchProfile,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.testTag("dashboard_switch_profile_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwitchAccount,
                            contentDescription = "Lock and switch profile",
                        )
                    }
                }
            }
        }

        // Notification permission/status explanation if disabled
        if (state.reminderStatus is ReminderScheduleStatus.PermissionDenied ||
            state.reminderStatus is ReminderScheduleStatus.OsNotificationsBlocked
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Default.NotificationsOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Study reminders are not active",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = if (state.reminderStatus is ReminderScheduleStatus.PermissionDenied) {
                                    "Allow notification permission so StudyPath can deliver offline reminders before sessions."
                                } else {
                                    "Notifications are currently turned off in Android system settings."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        TextButton(
                            onClick = if (state.reminderStatus is ReminderScheduleStatus.PermissionDenied) {
                                onRequestNotificationPermission
                            } else {
                                onOpenSettings
                            }
                        ) {
                            Text(if (state.reminderStatus is ReminderScheduleStatus.PermissionDenied) "Enable" else "Settings")
                        }
                    }
                }
            }
        }

        // Continue Studying Card (only if unfinished activity exists)
        state.progress.activeInProgress?.let { active ->
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onContinueActiveSession(active) }
                        .testTag("continue_studying_card"),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = "Continue studying",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "CONTINUE STUDYING",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${active.subjectName} • ${active.sectionName}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (active.topic.isNotBlank()) {
                                Text(
                                    text = active.topic,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Button(onClick = { onContinueActiveSession(active) }) {
                            Text("Resume")
                        }
                    }
                }
            }
        }

        // Next Upcoming Session Card
        if (nextSession != null) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("next_session_card"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "NEXT SESSION",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold,
                            )
                            LearningModeBadge(nextSession.schedule.learningMode)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SubjectDot(nextSession.subject?.colorTag ?: SubjectColorTag.BLUE)
                            Text(
                                text = nextSession.schedule.sectionName,
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                        Text(
                            text = "${nextSession.subject?.name ?: "Subject"} • ${nextSession.schedule.startTime.format12Hour()} – ${nextSession.schedule.endTime.format12Hour()}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        when (val cs = nextSession.contentState) {
                            is OccurrenceContentState.LessonReady -> {
                                if (cs.day.topic.isNotBlank()) {
                                    Text(
                                        text = "Topic: ${cs.day.topic}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                Button(
                                    onClick = { onStartOccurrence(nextSession) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("next_session_start_button"),
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Start Session")
                                }
                            }
                            is OccurrenceContentState.ContentNotAssigned,
                            is OccurrenceContentState.PackageMissing -> {
                                OutlinedButton(
                                    onClick = { onAssignContentToSchedule(nextSession.schedule) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Default.UploadFile, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.add_learning_content))
                                }
                            }
                            is OccurrenceContentState.SequenceExhausted -> {
                                OutlinedButton(
                                    onClick = { onAssignContentToSchedule(nextSession.schedule) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.import_next_week))
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }

        // Progress Summary Row (derived strictly from real local data)
        item {
            val sum = state.progressSummary
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Progress Summary",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (sum.plannedToday == 0 && !sum.hasHistory && sum.plannedThisWeek == 0) {
                        Text(
                            text = "Create your weekly schedule and complete sessions to see real daily, weekly, and streak progress.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SummaryMetricTile(
                                label = "Today",
                                value = if (sum.plannedToday == 0) "—" else "${sum.completedToday}/${sum.plannedToday}",
                                sub = sum.dailyCompletionPercent?.let { "$it% done" } ?: "No sessions",
                                modifier = Modifier.weight(1f),
                            )
                            SummaryMetricTile(
                                label = "This Week",
                                value = if (sum.plannedThisWeek == 0) "—" else "${sum.completedThisWeek}/${sum.plannedThisWeek}",
                                sub = sum.weeklyCompletionPercent?.let { "$it% done" } ?: "No sessions",
                                modifier = Modifier.weight(1f),
                            )
                            SummaryMetricTile(
                                label = "Streak",
                                value = sum.currentStreakDays?.let { "${it}d" } ?: "—",
                                sub = if (sum.currentStreakDays != null) "Active streak" else "Needs history",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Today's Schedule Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Today's Schedule",
                    style = MaterialTheme.typography.titleLarge,
                )
                TextButton(
                    onClick = onCreateSchedule,
                    modifier = Modifier.testTag("today_create_schedule_button"),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Section")
                }
            }
        }

        if (state.todayOccurrences.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.EventAvailable,
                    title = stringResource(R.string.no_sessions_today),
                    subtitle = "Plan your Monday-to-Sunday study timetable with notes, reading, spelling, or video lessons.",
                    actionLabel = stringResource(R.string.create_schedule),
                    onAction = onCreateSchedule,
                    modifier = Modifier.testTag("empty_today_schedule_card"),
                )
            }
        } else {
            items(state.todayOccurrences, key = { it.occurrenceId }) { occ ->
                TodayOccurrenceCard(
                    occurrence = occ,
                    onClick = {
                        when (occ.contentState) {
                            is OccurrenceContentState.LessonReady,
                            is OccurrenceContentState.RestDay -> onStartOccurrence(occ)
                            is OccurrenceContentState.ContentNotAssigned,
                            is OccurrenceContentState.PackageMissing,
                            is OccurrenceContentState.SequenceExhausted,
                            is OccurrenceContentState.WeekdayMissingInPackage ->
                                onAssignContentToSchedule(occ.schedule)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SummaryMetricTile(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

@Composable
private fun TodayOccurrenceCard(
    occurrence: ScheduledOccurrence,
    onClick: () -> Unit,
) {
    val statusText: String
    val statusColor: Color
    when {
        occurrence.isCompleted -> {
            statusText = "Completed"
            statusColor = Emerald600
        }
        occurrence.isInProgress -> {
            statusText = "In Progress"
            statusColor = Indigo500
        }
        occurrence.contentState is OccurrenceContentState.RestDay -> {
            statusText = "Rest Day"
            statusColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        occurrence.contentState is OccurrenceContentState.ContentNotAssigned -> {
            statusText = stringResource(R.string.content_not_assigned)
            statusColor = MaterialTheme.colorScheme.error
        }
        occurrence.contentState is OccurrenceContentState.PackageMissing -> {
            statusText = "Package missing"
            statusColor = MaterialTheme.colorScheme.error
        }
        occurrence.contentState is OccurrenceContentState.SequenceExhausted -> {
            statusText = stringResource(R.string.import_next_week)
            statusColor = Color(0xFFD97706)
        }
        else -> {
            statusText = "Planned"
            statusColor = MaterialTheme.colorScheme.primary
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("today_session_${occurrence.schedule.scheduleId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.width(74.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = occurrence.schedule.startTime.format12Hour(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = occurrence.schedule.endTime.format12Hour(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SubjectDot(occurrence.subject?.colorTag ?: SubjectColorTag.BLUE, size = 10.dp)
                    Text(
                        text = occurrence.subject?.name ?: "Unknown Subject",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (occurrence.hasOverlap) {
                        Text(
                            text = "• Overlap",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFD97706),
                        )
                    }
                }
                Text(
                    text = occurrence.schedule.sectionName,
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LearningModeBadge(occurrence.schedule.learningMode)
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Icon(
                imageVector = if (occurrence.isCompleted) Icons.Default.CheckCircle else Icons.Default.ChevronRight,
                contentDescription = statusText,
                tint = if (occurrence.isCompleted) Emerald600 else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
