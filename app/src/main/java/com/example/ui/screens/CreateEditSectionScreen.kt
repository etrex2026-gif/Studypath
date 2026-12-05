package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.engine.ScheduleRecurrenceEngine
import com.example.domain.model.*
import com.example.util.StudyDate
import com.example.util.StudyTime
import com.example.util.StudyWeekday
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateEditSectionScreen(
    existingSchedule: StudySchedule?,
    subjects: List<Subject>,
    packages: List<ContentPackage>,
    defaultReminderMinutes: Int,
    newScheduleId: () -> String,
    detectConflicts: (StudySchedule) -> List<ScheduleConflict>,
    onCreateInlineSubject: (name: String, colorTag: SubjectColorTag, onCreated: (Subject) -> Unit) -> Unit,
    onImportPackageClick: () -> Unit,
    onSave: (StudySchedule) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val activeSubjects = remember(subjects) { subjects.filter { !it.archived } }

    var sectionName by remember { mutableStateOf(existingSchedule?.sectionName ?: "") }
    var selectedSubjectId by remember {
        mutableStateOf(existingSchedule?.subjectId ?: activeSubjects.firstOrNull()?.subjectId)
    }
    var learningMode by remember { mutableStateOf(existingSchedule?.learningMode ?: LearningMode.NOTES_QUIZ) }
    var startTime by remember { mutableStateOf(existingSchedule?.startTime ?: StudyTime(9, 0)) }
    var endTime by remember { mutableStateOf(existingSchedule?.endTime ?: StudyTime(9, 45)) }
    var startDate by remember { mutableStateOf(existingSchedule?.startDate ?: StudyDate.today()) }
    var endDate by remember { mutableStateOf(existingSchedule?.endDate) }

    var repeatType by remember { mutableStateOf(existingSchedule?.repeat?.type ?: RepeatType.WEEKLY) }
    var selectedWeekdays by remember {
        mutableStateOf(
            existingSchedule?.repeat?.weekdays?.takeIf { it.isNotEmpty() }
                ?: listOf(StudyDate.today().weekday)
        )
    }
    var intervalDaysText by remember {
        mutableStateOf((existingSchedule?.repeat?.intervalDays ?: 2).toString())
    }

    var contentMapping by remember {
        mutableStateOf(
            existingSchedule?.contentMapping ?: ContentMapping.MATCH_WEEKDAY
        )
    }
    var sequenceBehavior by remember {
        mutableStateOf(existingSchedule?.sequenceBehavior ?: SequenceBehavior.STOP_AFTER_LAST)
    }
    var selectedPackageId by remember { mutableStateOf(existingSchedule?.packageId) }

    var reminderEnabled by remember { mutableStateOf(existingSchedule?.reminder?.enabled ?: true) }
    var reminderMinutesText by remember {
        mutableStateOf((existingSchedule?.reminder?.minutesBefore ?: defaultReminderMinutes).toString())
    }

    var validationError by remember { mutableStateOf<String?>(null) }
    var pendingConflicts by remember { mutableStateOf<List<ScheduleConflict>>(emptyList()) }
    var candidateToConfirm by remember { mutableStateOf<StudySchedule?>(null) }

    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    var showStartDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }
    var showNewSubjectDialog by remember { mutableStateOf(false) }

    val matchingPackages = remember(packages, learningMode) {
        packages.filter { it.learningMode == learningMode }
    }

    LaunchedEffect(selectedPackageId) {
        if (selectedPackageId != null) {
            packages.find { it.packageId == selectedPackageId }?.let { pkg ->
                learningMode = pkg.learningMode
                if (sectionName.isBlank()) {
                    sectionName = pkg.title
                }
                val matchingSub = activeSubjects.find { it.name.equals(pkg.subjectName, ignoreCase = true) }
                if (matchingSub != null) {
                    selectedSubjectId = matchingSub.subjectId
                }
                val activeDays = pkg.days.filter { !it.restDay }
                if (activeDays.isNotEmpty()) {
                    selectedWeekdays = activeDays.map { it.dayKey }.distinct().sortedBy { it.dayIndexMondayFirst }
                    val firstDay = activeDays.firstOrNull()
                    if (firstDay?.startTime != null) {
                        startTime = firstDay.startTime
                    }
                    if (firstDay?.endTime != null) {
                        endTime = firstDay.endTime
                    }
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(if (existingSchedule == null) "Create Study Section" else "Edit Study Section") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                value = sectionName,
                onValueChange = { sectionName = it },
                label = { Text("Schedule Name / Section Name") },
                placeholder = { Text("e.g., My Mathematics Plan") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("section_name_input"),
            )

            // Content Package Selection (JSON Source of Truth)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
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
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Dataset, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("1. Select Imported JSON Package", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = onImportPackageClick) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import JSON")
                        }
                    }

                    if (packages.isEmpty()) {
                        Text(
                            "No JSON packages imported yet. Tap 'Import JSON' above to load your study content.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = selectedPackageId == null,
                                onClick = { selectedPackageId = null },
                                label = { Text("Manual Setup (No Package)") },
                            )
                            packages.forEach { pkg ->
                                FilterChip(
                                    selected = selectedPackageId == pkg.packageId,
                                    onClick = { selectedPackageId = pkg.packageId },
                                    label = { Text("${pkg.title} (${pkg.learningMode.shortLabel})") },
                                )
                            }
                        }

                        val selectedPkg = packages.find { it.packageId == selectedPackageId }
                        if (selectedPkg != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "Package Source: ${selectedPkg.title}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Subject: ${selectedPkg.subjectName} • Mode: ${selectedPkg.learningMode.label} • Active Days: ${selectedPkg.days.count { !it.restDay }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "All schedule details, times, topics, and lessons are automatically configured from JSON.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Subject Selector + Inline Creation
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Subject", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { showNewSubjectDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Subject")
                    }
                }
                if (activeSubjects.isEmpty()) {
                    OutlinedButton(
                        onClick = { showNewSubjectDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Create your first Subject")
                    }
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        activeSubjects.forEach { sub ->
                            FilterChip(
                                selected = selectedSubjectId == sub.subjectId,
                                onClick = { selectedSubjectId = sub.subjectId },
                                label = { Text(sub.name) },
                            )
                        }
                    }
                }
            }

            // Learning Mode
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Learning Mode", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LearningMode.entries.forEach { mode ->
                        FilterChip(
                            selected = learningMode == mode,
                            onClick = { learningMode = mode },
                            label = { Text(mode.label) },
                        )
                    }
                }
            }

            // Start and End Time
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { showStartTimePicker = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start: ${startTime.format12Hour()}")
                }
                OutlinedButton(
                    onClick = { showEndTimePicker = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("End: ${endTime.format12Hour()}")
                }
            }

            // Start Date and Optional End Date
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { showStartDatePicker = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start: ${startDate.toIsoString()}")
                }
                OutlinedButton(
                    onClick = { showEndDatePicker = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(endDate?.let { "End: ${it.toIsoString()}" } ?: "End Date: None")
                }
            }
            if (endDate != null) {
                TextButton(onClick = { endDate = null }) {
                    Text("Clear End Date")
                }
            }

            // Repeat Rule
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Repeat Rule", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RepeatType.entries.forEach { rt ->
                        FilterChip(
                            selected = repeatType == rt,
                            onClick = {
                                repeatType = rt
                                contentMapping = if (rt == RepeatType.EVERY_N_DAYS) {
                                    ContentMapping.SEQUENTIAL_OCCURRENCE
                                } else {
                                    ContentMapping.MATCH_WEEKDAY
                                }
                            },
                            label = { Text(rt.label) },
                        )
                    }
                }

                if (repeatType == RepeatType.WEEKLY) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        StudyWeekday.entries.forEach { day ->
                            val selected = day in selectedWeekdays
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedWeekdays = if (selected) {
                                        selectedWeekdays - day
                                    } else {
                                        (selectedWeekdays + day).sortedBy { it.dayIndexMondayFirst }
                                    }
                                },
                                label = { Text(day.shortLabel) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (repeatType == RepeatType.EVERY_N_DAYS) {
                    OutlinedTextField(
                        value = intervalDaysText,
                        onValueChange = { intervalDaysText = it.filter { c -> c.isDigit() } },
                        label = { Text("Repeat every N days (positive integer)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Content Progression Mapping
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Content Progression", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ContentMapping.entries.forEach { cm ->
                        FilterChip(
                            selected = contentMapping == cm,
                            onClick = { contentMapping = cm },
                            label = { Text(cm.label) },
                        )
                    }
                }
                if (contentMapping == ContentMapping.SEQUENTIAL_OCCURRENCE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SequenceBehavior.entries.forEach { sb ->
                            FilterChip(
                                selected = sequenceBehavior == sb,
                                onClick = { sequenceBehavior = sb },
                                label = { Text(sb.label) },
                            )
                        }
                    }
                }
            }



            // Reminder Settings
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
                        Text("Local Session Reminder", style = MaterialTheme.typography.titleSmall)
                        Switch(
                            checked = reminderEnabled,
                            onCheckedChange = { reminderEnabled = it },
                        )
                    }
                    if (reminderEnabled) {
                        OutlinedTextField(
                            value = reminderMinutesText,
                            onValueChange = { reminderMinutesText = it.filter { c -> c.isDigit() } },
                            label = { Text("Minutes before session (0 = at start time)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (!validationError.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = validationError!!,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Button(
                onClick = {
                    val cleanName = sectionName.trim()
                    val subId = selectedSubjectId
                    val timeErr = ScheduleRecurrenceEngine.validateScheduleTimes(startTime, endTime)
                    val intervalVal = intervalDaysText.toIntOrNull()
                    val remMins = (reminderMinutesText.toIntOrNull() ?: defaultReminderMinutes).coerceIn(0, 120)

                    when {
                        cleanName.isEmpty() -> validationError = "Please enter a section name."
                        subId.isNullOrBlank() -> validationError = "Please select or create a subject."
                        timeErr != null -> validationError = timeErr
                        endDate != null && endDate!! < startDate ->
                            validationError = "End date cannot be earlier than start date."
                        repeatType == RepeatType.WEEKLY && selectedWeekdays.isEmpty() ->
                            validationError = "Select at least one weekday for weekly recurrence."
                        repeatType == RepeatType.EVERY_N_DAYS && (intervalVal == null || intervalVal <= 0) ->
                            validationError = "Interval days must be a positive integer."
                        else -> {
                            validationError = null
                            val candidate = StudySchedule(
                                scheduleId = existingSchedule?.scheduleId ?: newScheduleId(),
                                sectionName = cleanName,
                                subjectId = subId,
                                learningMode = learningMode,
                                startTime = startTime,
                                endTime = endTime,
                                startDate = startDate,
                                endDate = endDate,
                                repeat = RepeatRule(
                                    type = repeatType,
                                    weekdays = if (repeatType == RepeatType.WEEKLY) selectedWeekdays else emptyList(),
                                    intervalDays = if (repeatType == RepeatType.EVERY_N_DAYS) intervalVal else null,
                                ),
                                contentMapping = contentMapping,
                                sequenceBehavior = sequenceBehavior,
                                packageId = selectedPackageId,
                                reminder = ReminderConfig(reminderEnabled, remMins),
                                enabled = existingSchedule?.enabled ?: true,
                            )
                            val conflicts = detectConflicts(candidate)
                            if (conflicts.isNotEmpty()) {
                                pendingConflicts = conflicts
                                candidateToConfirm = candidate
                            } else {
                                onSave(candidate)
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_section_button"),
            ) {
                Text(if (existingSchedule == null) "Save Study Section" else "Update Study Section")
            }
        }
    }

    // Overlap Warning Dialog
    if (pendingConflicts.isNotEmpty() && candidateToConfirm != null) {
        AlertDialog(
            onDismissRequest = { pendingConflicts = emptyList(); candidateToConfirm = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Overlapping Study Sessions") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This schedule overlaps with existing session(s):")
                    pendingConflicts.take(3).forEach { c ->
                        Text(
                            text = "• ${c.date.toIsoString()}: '${c.firstSectionName}' (${c.firstStartTime.format12Hour()}–${c.firstEndTime.format12Hour()}) overlaps with '${c.secondSectionName}' (${c.secondStartTime.format12Hour()}–${c.secondEndTime.format12Hour()})",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val toSave = candidateToConfirm!!
                    pendingConflicts = emptyList()
                    candidateToConfirm = null
                    onSave(toSave)
                }) {
                    Text("Allow Intentional Overlap")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingConflicts = emptyList()
                    candidateToConfirm = null
                }) {
                    Text("Go Back & Fix")
                }
            },
        )
    }

    if (showStartTimePicker) {
        TimePickerModal(
            initial = startTime,
            onConfirm = { startTime = it; showStartTimePicker = false },
            onDismiss = { showStartTimePicker = false },
        )
    }
    if (showEndTimePicker) {
        TimePickerModal(
            initial = endTime,
            onConfirm = { endTime = it; showEndTimePicker = false },
            onDismiss = { showEndTimePicker = false },
        )
    }
    if (showStartDatePicker) {
        DatePickerModal(
            initial = startDate,
            onConfirm = { startDate = it; showStartDatePicker = false },
            onDismiss = { showStartDatePicker = false },
        )
    }
    if (showEndDatePicker) {
        DatePickerModal(
            initial = endDate ?: startDate,
            onConfirm = { endDate = it; showEndDatePicker = false },
            onDismiss = { showEndDatePicker = false },
        )
    }
    if (showNewSubjectDialog) {
        NewSubjectDialog(
            onCreate = { name, color ->
                onCreateInlineSubject(name, color) { created ->
                    selectedSubjectId = created.subjectId
                    showNewSubjectDialog = false
                }
            },
            onDismiss = { showNewSubjectDialog = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerModal(
    initial: StudyTime,
    onConfirm: (StudyTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = { onConfirm(StudyTime(state.hour, state.minute)) }) { Text("Set Time") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        text = { TimePicker(state = state) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerModal(
    initial: StudyDate,
    onConfirm: (StudyDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialUtcMillis = remember(initial) {
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(initial.year, initial.month - 1, initial.day, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = {
                val ms = pickerState.selectedDateMillis
                if (ms != null) {
                    val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = ms }
                    onConfirm(
                        StudyDate(
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH) + 1,
                            cal.get(Calendar.DAY_OF_MONTH),
                        )
                    )
                } else {
                    onDismiss()
                }
            }) { Text("Select") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    ) {
        DatePicker(state = pickerState)
    }
}

@Composable
fun NewSubjectDialog(
    initialName: String = "",
    initialColor: SubjectColorTag = SubjectColorTag.BLUE,
    title: String = "Create Subject",
    onCreate: (String, SubjectColorTag) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var colorTag by remember { mutableStateOf(initialColor) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject Name") },
                    placeholder = { Text("e.g., Biology") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Color Tag", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubjectColorTag.entries.forEach { tag ->
                        FilterChip(
                            selected = colorTag == tag,
                            onClick = { colorTag = tag },
                            label = { Text(tag.label) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onCreate(name.trim(), colorTag) },
                enabled = name.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
