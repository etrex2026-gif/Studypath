package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.*
import com.example.ui.StudyPathUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LearningModeBadge
import com.example.ui.components.SubjectDot
import com.example.util.StudyDate

@Composable
fun ScheduleWeekScreen(
    state: StudyPathUiState,
    occurrencesForDate: (StudyDate) -> List<ScheduledOccurrence>,
    onCreateSection: () -> Unit,
    onEditSection: (StudySchedule) -> Unit,
    onStartOccurrence: (ScheduledOccurrence) -> Unit,
    onToggleEnabled: (String) -> Unit,
    onDuplicateSection: (String) -> Unit,
    onDeleteSection: (String) -> Unit,
    onAssignPackage: (StudySchedule) -> Unit,
) {
    var viewAllSections by remember { mutableStateOf(false) }
    var weekMonday by remember { mutableStateOf(state.todayDate.mondayOfWeek()) }
    var selectedDate by remember { mutableStateOf(state.todayDate) }
    var filterSubjectId by remember { mutableStateOf<String?>(null) }
    var filterMode by remember { mutableStateOf<LearningMode?>(null) }
    var deleteCandidate by remember { mutableStateOf<StudySchedule?>(null) }

    val weekDates = remember(weekMonday) { weekMonday.weekDatesMondayToSunday() }
    val subjectsById = remember(state.subjects) { state.subjects.associateBy { it.subjectId } }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Study Schedule",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                SingleChoiceSegmentedButtonRow {
                    SegmentedButton(
                        selected = !viewAllSections,
                        onClick = { viewAllSections = false },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("Week") }
                    SegmentedButton(
                        selected = viewAllSections,
                        onClick = { viewAllSections = true },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("Sections") }
                }
            }

            // Filters row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = filterSubjectId == null && filterMode == null,
                    onClick = {
                        filterSubjectId = null
                        filterMode = null
                    },
                    label = { Text("All") },
                )
                LearningMode.entries.forEach { mode ->
                    FilterChip(
                        selected = filterMode == mode,
                        onClick = { filterMode = if (filterMode == mode) null else mode },
                        label = { Text(mode.shortLabel) },
                    )
                }
                state.subjects.filter { !it.archived }.forEach { sub ->
                    FilterChip(
                        selected = filterSubjectId == sub.subjectId,
                        onClick = {
                            filterSubjectId = if (filterSubjectId == sub.subjectId) null else sub.subjectId
                        },
                        leadingIcon = { SubjectDot(sub.colorTag, size = 8.dp) },
                        label = { Text(sub.name) },
                    )
                }
            }

            if (!viewAllSections) {
                // Monday–Sunday week navigation
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {
                        weekMonday = weekMonday.plusDays(-7)
                        selectedDate = weekMonday
                    }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous week")
                    }
                    TextButton(onClick = {
                        weekMonday = state.todayDate.mondayOfWeek()
                        selectedDate = state.todayDate
                    }) {
                        Text(
                            text = "${weekDates.first().formatShort()} – ${weekDates.last().formatShort()}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    IconButton(onClick = {
                        weekMonday = weekMonday.plusDays(7)
                        selectedDate = weekMonday
                    }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next week")
                    }
                }

                // Monday to Sunday day strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    weekDates.forEach { d ->
                        val isSelected = d == selectedDate
                        val isToday = d == state.todayDate
                        val dayCount = occurrencesForDate(d).count { occ ->
                            occ.schedule.enabled &&
                                (filterSubjectId == null || occ.schedule.subjectId == filterSubjectId) &&
                                (filterMode == null || occ.schedule.learningMode == filterMode)
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("week_day_${d.weekday.name.lowercase()}"),
                            onClick = { selectedDate = d },
                            shape = RoundedCornerShape(12.dp),
                            color = when {
                                isSelected -> MaterialTheme.colorScheme.primary
                                isToday -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            },
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = d.weekday.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = d.day.toString(),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (dayCount > 0) "$dayCount" else "·",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                    else MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }

                val dayOccurrences = occurrencesForDate(selectedDate).filter { occ ->
                    (filterSubjectId == null || occ.schedule.subjectId == filterSubjectId) &&
                        (filterMode == null || occ.schedule.learningMode == filterMode)
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            text = selectedDate.formatFriendly(),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (dayOccurrences.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Default.CalendarToday,
                                title = "No sessions on ${selectedDate.weekday.displayName}",
                                subtitle = "Tap Add Section to schedule a study block for this day or weekly pattern.",
                                actionLabel = "Add Section",
                                onAction = onCreateSection,
                            )
                        }
                    } else {
                        items(dayOccurrences, key = { it.occurrenceId }) { occ ->
                            ScheduleOccurrenceManageCard(
                                occurrence = occ,
                                onStart = { onStartOccurrence(occ) },
                                onEdit = { onEditSection(occ.schedule) },
                                onToggleEnabled = { onToggleEnabled(occ.schedule.scheduleId) },
                                onDuplicate = { onDuplicateSection(occ.schedule.scheduleId) },
                                onAssignPackage = { onAssignPackage(occ.schedule) },
                                onDelete = { deleteCandidate = occ.schedule },
                            )
                        }
                    }
                }
            } else {
                // All Study Sections List View
                val filteredSchedules = state.schedules.filter { s ->
                    (filterSubjectId == null || s.subjectId == filterSubjectId) &&
                        (filterMode == null || s.learningMode == filterMode)
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (filteredSchedules.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Default.ViewAgenda,
                                title = "No study sections yet",
                                subtitle = "Create study sections for your subjects and assign weekly JSON packages.",
                                actionLabel = "Create Study Section",
                                onAction = onCreateSection,
                            )
                        }
                    } else {
                        items(filteredSchedules, key = { it.scheduleId }) { sched ->
                            StudySectionListCard(
                                schedule = sched,
                                subject = subjectsById[sched.subjectId],
                                packageTitle = state.packages.firstOrNull { it.packageId == sched.packageId }?.title,
                                onEdit = { onEditSection(sched) },
                                onToggleEnabled = { onToggleEnabled(sched.scheduleId) },
                                onDuplicate = { onDuplicateSection(sched.scheduleId) },
                                onAssignPackage = { onAssignPackage(sched) },
                                onDelete = { deleteCandidate = sched },
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onCreateSection,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_section_fab"),
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add Study Section")
        }
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete Study Section?") },
            text = {
                Text("Deleting '${target.sectionName}' removes future scheduled sessions and reminders. Past completed progress snapshots are preserved.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSection(target.scheduleId)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ScheduleOccurrenceManageCard(
    occurrence: ScheduledOccurrence,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onToggleEnabled: () -> Unit,
    onDuplicate: () -> Unit,
    onAssignPackage: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val sched = occurrence.schedule

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (sched.enabled) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
        border = BorderStroke(
            1.dp,
            if (occurrence.hasOverlap) Color(0xFFD97706) else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubjectDot(occurrence.subject?.colorTag ?: SubjectColorTag.BLUE)
                    Text(
                        text = "${sched.startTime.format12Hour()} – ${sched.endTime.format12Hour()}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!sched.enabled) {
                        Text(
                            text = "PAUSED",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (occurrence.hasOverlap) {
                        Text(
                            text = "OVERLAP",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFD97706),
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Section actions")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { menuExpanded = false; onEdit() },
                        )
                        DropdownMenuItem(
                            text = { Text(if (sched.enabled) "Pause" else "Resume") },
                            leadingIcon = { Icon(if (sched.enabled) Icons.Default.Pause else Icons.Default.PlayArrow, null) },
                            onClick = { menuExpanded = false; onToggleEnabled() },
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                            onClick = { menuExpanded = false; onDuplicate() },
                        )
                        DropdownMenuItem(
                            text = { Text("Assign Package") },
                            leadingIcon = { Icon(Icons.Default.Inventory2, null) },
                            onClick = { menuExpanded = false; onAssignPackage() },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { menuExpanded = false; onDelete() },
                        )
                    }
                }
            }

            Text(
                text = sched.sectionName,
                style = MaterialTheme.typography.titleMedium,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LearningModeBadge(sched.learningMode)
                Text(
                    text = occurrence.subject?.name ?: "No subject",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            when (val cs = occurrence.contentState) {
                is OccurrenceContentState.LessonReady -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = cs.day.topic.ifBlank { cs.contentPackage.title },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (sched.enabled) {
                            FilledTonalButton(onClick = onStart) {
                                Text(if (occurrence.isCompleted) "Review" else "Open")
                            }
                        }
                    }
                }
                is OccurrenceContentState.RestDay -> {
                    Text(
                        text = "Rest day in '${cs.contentPackage.title}'",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is OccurrenceContentState.ContentNotAssigned,
                is OccurrenceContentState.PackageMissing -> {
                    OutlinedButton(onClick = onAssignPackage) {
                        Text(stringResource(R.string.content_not_assigned) + " — Assign")
                    }
                }
                is OccurrenceContentState.SequenceExhausted -> {
                    OutlinedButton(onClick = onAssignPackage) {
                        Text(stringResource(R.string.import_next_week))
                    }
                }
                is OccurrenceContentState.WeekdayMissingInPackage -> {
                    Text(
                        text = "No ${cs.weekday.displayName} lesson in '${cs.contentPackage.title}'",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun StudySectionListCard(
    schedule: StudySchedule,
    subject: Subject?,
    packageTitle: String?,
    onEdit: () -> Unit,
    onToggleEnabled: () -> Unit,
    onDuplicate: () -> Unit,
    onAssignPackage: () -> Unit,
    onDelete: () -> Unit,
) {
    val repeatSummary = when (schedule.repeat.type) {
        RepeatType.ONCE -> "Once on ${schedule.startDate.toIsoString()}"
        RepeatType.DAILY -> "Daily from ${schedule.startDate.toIsoString()}"
        RepeatType.WEEKLY -> schedule.repeat.weekdays.joinToString(", ") { it.shortLabel }
        RepeatType.EVERY_N_DAYS -> "Every ${schedule.repeat.intervalDays ?: 1} days from ${schedule.startDate.toIsoString()}"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubjectDot(subject?.colorTag ?: SubjectColorTag.BLUE)
                    Text(
                        text = schedule.sectionName,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                LearningModeBadge(schedule.learningMode)
            }
            Text(
                text = "${subject?.name ?: "Unknown"} • ${schedule.startTime.format12Hour()} – ${schedule.endTime.format12Hour()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = repeatSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            Text(
                text = if (packageTitle != null) "Package: $packageTitle" else stringResource(R.string.content_not_assigned),
                style = MaterialTheme.typography.bodySmall,
                color = if (packageTitle != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("Edit") }
                OutlinedButton(onClick = onToggleEnabled, modifier = Modifier.weight(1f)) {
                    Text(if (schedule.enabled) "Pause" else "Resume")
                }
                IconButton(onClick = onAssignPackage) {
                    Icon(Icons.Default.Inventory2, contentDescription = "Assign Package")
                }
                IconButton(onClick = onDuplicate) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Section")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Section")
                }
            }
        }
    }
}
