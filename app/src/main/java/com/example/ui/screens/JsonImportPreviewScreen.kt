package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.*
import com.example.ui.PackageImportSession
import com.example.ui.StudyPathViewModel
import com.example.ui.components.LearningModeBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JsonImportPreviewScreen(
    session: PackageImportSession,
    subjects: List<Subject>,
    schedules: List<StudySchedule>,
    onConfirmImport: (
        action: StudyPathViewModel.ImportDuplicateAction,
        selectedSubjectId: String?,
        createSubjectName: String?,
    ) -> Unit,
    onAssignToSchedule: (scheduleId: String, packageId: String) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)

    val pkg = session.validation.contentPackage
    val activeSubjects = remember(subjects) { subjects.filter { !it.archived } }

    var selectedSubjectId by remember(session) {
        mutableStateOf(session.matchingSubject?.subjectId)
    }
    var createMissingSubject by remember(session) {
        mutableStateOf(session.matchingSubject == null && pkg != null)
    }
    var duplicateAction by remember(session) {
        mutableStateOf(
            if (session.isDuplicateId) StudyPathViewModel.ImportDuplicateAction.IMPORT_AS_NEW_ID
            else StudyPathViewModel.ImportDuplicateAction.SAVE_NEW_OR_NORMAL
        )
    }
    var replaceConfirmed by remember(session) { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("JSON Package Import") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close import preview")
                    }
                },
            )
        },
    ) { innerPadding ->
        if (session.importedPackage != null) {
            // Success Screen with Assign to Schedule action
            val imported = session.importedPackage
            val matchingSchedules = schedules.filter { it.learningMode == imported.learningMode }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = Color(0xFFD1FAE5),
                    modifier = Modifier.size(68.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Import successful",
                            tint = Color(0xFF059669),
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                Text("Package Imported Offline", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "'${imported.title}' (${imported.learningMode.label}) is now saved in your local profile storage.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Assign to a Study Section", style = MaterialTheme.typography.titleMedium)
                        if (matchingSchedules.isEmpty()) {
                            Text(
                                "No ${imported.learningMode.label} sections exist yet. Create one in Schedule to link this package.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            matchingSchedules.forEach { sched ->
                                OutlinedButton(
                                    onClick = {
                                        onAssignToSchedule(sched.scheduleId, imported.packageId)
                                        onClose()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Assign to '${sched.sectionName}'")
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Done")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Validation Errors Card
                if (session.validation.errors.isNotEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Error,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text(
                                        "Validation Failed (${session.validation.errors.size} error(s))",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                                session.validation.errors.forEach { err ->
                                    Text(
                                        text = "• $err",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                    }
                }

                if (session.validation.warnings.isNotEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("Warnings", style = MaterialTheme.typography.titleSmall)
                                session.validation.warnings.forEach { w ->
                                    Text("• $w", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                if (pkg != null) {
                    // Metadata Card
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(pkg.title, style = MaterialTheme.typography.titleLarge)
                                    LearningModeBadge(pkg.learningMode)
                                }
                                Text(
                                    "Subject: ${pkg.subjectName} • Language: ${pkg.language} • Days: ${pkg.days.size}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    "Package ID: ${pkg.packageId}" +
                                        (pkg.weekStartDate?.let { " • Week starting ${it.toIsoString()}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "Scheduling note: Weekly schedules match weekday to dayKey; Every-N-Days schedules advance by sequenceNumber (1–7). Matching dateOverride takes precedence.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }

                    // Duplicate packageId handling
                    if (session.isDuplicateId) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "Duplicate Package ID Detected",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "A package with ID '${pkg.packageId}' already exists in this profile." +
                                            if (session.linkedCompletedSessionsCount > 0) {
                                                " It is linked to ${session.linkedCompletedSessionsCount} completed session(s); importing with a new ID preserves full history."
                                            } else "",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = duplicateAction == StudyPathViewModel.ImportDuplicateAction.IMPORT_AS_NEW_ID,
                                            onClick = {
                                                duplicateAction = StudyPathViewModel.ImportDuplicateAction.IMPORT_AS_NEW_ID
                                            },
                                            label = { Text("Import as New ID") },
                                        )
                                        FilterChip(
                                            selected = duplicateAction == StudyPathViewModel.ImportDuplicateAction.REPLACE_EXISTING,
                                            onClick = {
                                                duplicateAction = StudyPathViewModel.ImportDuplicateAction.REPLACE_EXISTING
                                            },
                                            label = { Text("Replace Existing") },
                                        )
                                    }
                                    if (duplicateAction == StudyPathViewModel.ImportDuplicateAction.REPLACE_EXISTING) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Checkbox(
                                                checked = replaceConfirmed,
                                                onCheckedChange = { replaceConfirmed = it },
                                            )
                                            Text(
                                                "I confirm replacing '${pkg.packageId}' (a backup copy will be kept).",
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Missing Subject Mapping Prompt
                    if (session.matchingSubject == null) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "Map Subject '${pkg.subjectName}'",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        "No active local subject named '${pkg.subjectName}' exists. Create it now or choose an existing subject.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        RadioButton(
                                            selected = createMissingSubject,
                                            onClick = {
                                                createMissingSubject = true
                                                selectedSubjectId = null
                                            },
                                        )
                                        Text("Create new subject '${pkg.subjectName}'")
                                    }
                                    activeSubjects.forEach { sub ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            RadioButton(
                                                selected = !createMissingSubject && selectedSubjectId == sub.subjectId,
                                                onClick = {
                                                    createMissingSubject = false
                                                    selectedSubjectId = sub.subjectId
                                                },
                                            )
                                            Text("Use existing: ${sub.name}")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 7-day Breakdown
                    item {
                        Text(
                            "Week Coverage (${pkg.days.size} entries)",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    items(pkg.days, key = { it.dayId }) { day ->
                        DayPreviewCard(day)
                    }

                    // Confirm / Cancel actions
                    item {
                        val canConfirm = session.validation.isValid &&
                            (!session.isDuplicateId ||
                                duplicateAction == StudyPathViewModel.ImportDuplicateAction.IMPORT_AS_NEW_ID ||
                                (duplicateAction == StudyPathViewModel.ImportDuplicateAction.REPLACE_EXISTING && replaceConfirmed)) &&
                            (session.matchingSubject != null || createMissingSubject || selectedSubjectId != null)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onClose,
                                modifier = Modifier.weight(1f),
                            ) { Text("Cancel") }
                            Button(
                                onClick = {
                                    onConfirmImport(
                                        duplicateAction,
                                        selectedSubjectId,
                                        if (createMissingSubject) pkg.subjectName else null,
                                    )
                                },
                                enabled = canConfirm,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("confirm_import_button"),
                            ) { Text("Confirm Import") }
                        }
                    }
                } else {
                    item {
                        Button(
                            onClick = onClose,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Close")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayPreviewCard(day: PackageDay) {
    val contentSummary = when (val c = day.content) {
        DayContent.EmptyRestContent -> "Rest Day"
        is DayContent.NotesQuizContent -> "${c.noteBlocks.size} note block(s), ${c.questions.size} question(s)"
        is DayContent.ReadingContent -> "${c.passages.size} passage(s), ${c.questions.size} question(s)"
        is DayContent.SpellingContent -> "${c.words.size} spelling word(s)"
        is DayContent.VideoContent -> "${c.videos.size} video(s)"
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "#${day.sequenceNumber} • ${day.dayKey.displayName}" +
                        (day.dateOverride?.let { " (${it.toIsoString()})" } ?: ""),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = if (day.restDay) "Rest Day" else day.topic.ifBlank { "Untitled Topic" },
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = contentSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
