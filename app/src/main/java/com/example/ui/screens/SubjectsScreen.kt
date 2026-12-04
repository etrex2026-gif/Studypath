package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable
fun SubjectsScreen(
    state: StudyPathUiState,
    onCreateSubject: (String, SubjectColorTag) -> Unit,
    onUpdateSubject: (String, String, SubjectColorTag) -> Unit,
    onSetSubjectArchived: (String, Boolean) -> Unit,
    onDeleteSubjectPermanently: (String) -> Unit,
    onImportJsonClick: () -> Unit,
    onExportPackageClick: (ContentPackage) -> Unit,
    onDeletePackage: (String) -> Unit,
    onAssignPackageToSchedule: (String, String?) -> Unit,
    onCreateSectionForSubject: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Subjects, 1 = Imported Packages
    var showArchived by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<Subject?>(null) }
    var deleteSubjectCandidate by remember { mutableStateOf<Subject?>(null) }
    var deletePackageCandidate by remember { mutableStateOf<ContentPackage?>(null) }
    var assignPkgCandidate by remember { mutableStateOf<ContentPackage?>(null) }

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
                text = "Subjects & Content",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            FilledTonalButton(
                onClick = onImportJsonClick,
                modifier = Modifier.testTag("import_content_button"),
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import JSON")
            }
        }

        Spacer(Modifier.height(10.dp))

        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Subjects (${state.subjects.count { !it.archived }})") },
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Packages (${state.packages.size})") },
            )
        }

        if (selectedTab == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = showArchived,
                    onClick = { showArchived = !showArchived },
                    label = { Text(if (showArchived) "Showing Archived" else "Show Archived") },
                )
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("create_subject_button"),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Subject")
                }
            }

            val visibleSubjects = state.subjects.filter { it.archived == showArchived }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (visibleSubjects.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.Book,
                            title = if (showArchived) "No archived subjects" else "No subjects yet",
                            subtitle = "Create subjects like English, Biology, or Mathematics to organize your study sections and weekly JSON packs.",
                            actionLabel = if (showArchived) null else "Create Subject",
                            onAction = if (showArchived) null else {
                                { showCreateDialog = true }
                            },
                        )
                    }
                } else {
                    items(visibleSubjects, key = { it.subjectId }) { sub ->
                        val subSections = state.schedules.filter { it.subjectId == sub.subjectId }
                        SubjectCard(
                            subject = sub,
                            sections = subSections,
                            packages = state.packages,
                            onRename = { editingSubject = sub },
                            onArchiveToggle = { onSetSubjectArchived(sub.subjectId, !sub.archived) },
                            onDelete = { deleteSubjectCandidate = sub },
                            onAddSection = onCreateSectionForSubject,
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.packages.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.Inventory2,
                            title = "No content packages imported",
                            subtitle = "Prepare a weekly 7-day JSON learning package outside the app and import it offline from your device.",
                            actionLabel = "Import .json Package",
                            onAction = onImportJsonClick,
                        )
                    }
                } else {
                    items(state.packages, key = { it.packageId }) { pkg ->
                        val assignedCount = state.schedules.count { it.packageId == pkg.packageId }
                        PackageCard(
                            pkg = pkg,
                            assignedSectionCount = assignedCount,
                            onAssign = { assignPkgCandidate = pkg },
                            onExport = { onExportPackageClick(pkg) },
                            onDelete = { deletePackageCandidate = pkg },
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        NewSubjectDialog(
            title = "Create Subject",
            onCreate = { name, color ->
                onCreateSubject(name, color)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    editingSubject?.let { target ->
        NewSubjectDialog(
            initialName = target.name,
            initialColor = target.colorTag,
            title = "Edit Subject",
            onCreate = { name, color ->
                onUpdateSubject(target.subjectId, name, color)
                editingSubject = null
            },
            onDismiss = { editingSubject = null },
        )
    }

    deleteSubjectCandidate?.let { target ->
        val completedCount = state.progress.attempts.count { it.subjectId == target.subjectId && it.completed }
        AlertDialog(
            onDismissRequest = { deleteSubjectCandidate = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Remove '${target.name}'?") },
            text = {
                Text(
                    if (completedCount > 0) {
                        "'${target.name}' has $completedCount completed study record(s). Archiving hides it while keeping progress history. Permanent deletion removes its sections and related progress."
                    } else {
                        "Choose whether to archive '${target.name}' or permanently delete it and its study sections."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSubjectPermanently(target.subjectId)
                        deleteSubjectCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete Permanently")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!target.archived) {
                        OutlinedButton(onClick = {
                            onSetSubjectArchived(target.subjectId, true)
                            deleteSubjectCandidate = null
                        }) {
                            Text("Archive")
                        }
                    }
                    TextButton(onClick = { deleteSubjectCandidate = null }) {
                        Text("Cancel")
                    }
                }
            },
        )
    }

    deletePackageCandidate?.let { pkg ->
        AlertDialog(
            onDismissRequest = { deletePackageCandidate = null },
            title = { Text("Delete '${pkg.title}'?") },
            text = {
                Text("Sections linked to this package will show '${stringResource(R.string.content_not_assigned)}', while your completed progress history remains safe.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePackage(pkg.packageId)
                        deletePackageCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete Package") }
            },
            dismissButton = {
                TextButton(onClick = { deletePackageCandidate = null }) { Text("Cancel") }
            },
        )
    }

    assignPkgCandidate?.let { pkg ->
        val matchingSchedules = state.schedules.filter { it.learningMode == pkg.learningMode }
        AlertDialog(
            onDismissRequest = { assignPkgCandidate = null },
            title = { Text("Assign '${pkg.title}'") },
            text = {
                if (matchingSchedules.isEmpty()) {
                    Text("No study sections with mode ${pkg.learningMode.label} exist yet. Create a matching section in Schedule first.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Select a ${pkg.learningMode.label} section:")
                        matchingSchedules.forEach { sched ->
                            OutlinedButton(
                                onClick = {
                                    onAssignPackageToSchedule(sched.scheduleId, pkg.packageId)
                                    assignPkgCandidate = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(sched.sectionName)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { assignPkgCandidate = null }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun SubjectCard(
    subject: Subject,
    sections: List<StudySchedule>,
    packages: List<ContentPackage>,
    onRename: () -> Unit,
    onArchiveToggle: () -> Unit,
    onDelete: () -> Unit,
    onAddSection: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SubjectDot(subject.colorTag, size = 14.dp)
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Row {
                    IconButton(onClick = onRename) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename ${subject.name}")
                    }
                    IconButton(onClick = onArchiveToggle) {
                        Icon(
                            if (subject.archived) Icons.Default.Unarchive else Icons.Default.Archive,
                            contentDescription = if (subject.archived) "Restore ${subject.name}" else "Archive ${subject.name}",
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${subject.name}")
                    }
                }
            }

            if (sections.isEmpty()) {
                Text(
                    text = "No study sections linked yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                sections.forEach { sec ->
                    val pkg = packages.firstOrNull { it.packageId == sec.packageId }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sec.sectionName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = pkg?.title ?: stringResource(R.string.content_not_assigned),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (pkg != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                )
                            }
                            LearningModeBadge(sec.learningMode)
                        }
                    }
                }
            }

            OutlinedButton(onClick = onAddSection) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Study Section")
            }
        }
    }
}

@Composable
private fun PackageCard(
    pkg: ContentPackage,
    assignedSectionCount: Int,
    onAssign: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(pkg.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${pkg.subjectName} • ${pkg.days.size} days • ID: ${pkg.packageId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LearningModeBadge(pkg.learningMode)
            }
            Text(
                text = "Assigned to $assignedSectionCount section(s)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onAssign, modifier = Modifier.weight(1f)) {
                    Text("Assign to Section")
                }
                OutlinedButton(onClick = onExport) {
                    Icon(Icons.Default.Share, contentDescription = "Export ${pkg.title} JSON", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${pkg.title}")
                }
            }
        }
    }
}
