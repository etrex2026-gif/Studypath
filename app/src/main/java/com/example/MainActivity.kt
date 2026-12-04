package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.domain.model.ContentPackage
import com.example.domain.model.ScheduledOccurrence
import com.example.domain.model.StudySchedule
import com.example.notifications.ReminderScheduler
import com.example.ui.AuthPhase
import com.example.ui.StudyPathUiState
import com.example.ui.StudyPathViewModel
import com.example.ui.screens.*
import com.example.ui.theme.StudyPathTheme
import com.example.util.StudyClock
import com.example.util.StudyDate

private object Routes {
    const val HOME = "home"
    const val SCHEDULE = "schedule"
    const val SUBJECTS = "subjects"
    const val PROGRESS = "progress"
    const val SETTINGS = "settings"
    const val EDIT_SECTION = "edit_section?scheduleId={scheduleId}"
    const val LESSON = "lesson/{scheduleId}/{date}"

    fun editSection(scheduleId: String? = null): String =
        if (scheduleId == null) "edit_section" else "edit_section?scheduleId=$scheduleId"

    fun lesson(scheduleId: String, dateIso: String): String = "lesson/$scheduleId/$dateIso"
}

private enum class MainDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    HOME(Routes.HOME, R.string.nav_home, Icons.Default.Home),
    SCHEDULE(Routes.SCHEDULE, R.string.nav_schedule, Icons.Default.CalendarMonth),
    SUBJECTS(Routes.SUBJECTS, R.string.nav_subjects, Icons.Default.MenuBook),
    PROGRESS(Routes.PROGRESS, R.string.nav_progress, Icons.Default.BarChart),
    SETTINGS(Routes.SETTINGS, R.string.nav_settings, Icons.Default.Settings),
}

class MainActivity : ComponentActivity() {

    private val viewModel: StudyPathViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLinkIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            StudyPathTheme(themePreference = state.settings.theme) {
                StudyPathAppRoot(viewModel = viewModel, state = state)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val pid = intent?.getStringExtra(ReminderScheduler.EXTRA_PROFILE_ID)
        val sid = intent?.getStringExtra(ReminderScheduler.EXTRA_SCHEDULE_ID)
        val date = intent?.getStringExtra(ReminderScheduler.EXTRA_OCCURRENCE_DATE)
        if (!pid.isNullOrBlank() && !sid.isNullOrBlank()) {
            viewModel.handleNotificationDeepLink(pid, sid, date)
        }
    }
}

@Composable
private fun StudyPathAppRoot(
    viewModel: StudyPathViewModel,
    state: StudyPathUiState,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showBackupRestoreDialog by remember { mutableStateOf(false) }

    val restoreBackupPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.prepareBackupRestore(context, uri)
            showBackupRestoreDialog = true
        }
    }

    LaunchedEffect(state.statusBannerMessage) {
        val msg = state.statusBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    if (state.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    when (state.authPhase) {
        AuthPhase.FIRST_LAUNCH_CREATE -> {
            CreateProfileScreen(
                hasExistingProfiles = state.profiles.isNotEmpty(),
                errorMessage = state.authError,
                onCreateProfile = { name, pw, conf, photoUri ->
                    viewModel.createProfile(context, name, pw, conf, photoUri)
                },
                onCancelToPicker = { viewModel.goToProfilePicker() },
                onOpenBackupRestore = {
                    viewModel.clearBackupPreview()
                    showBackupRestoreDialog = true
                },
            )
        }
        AuthPhase.PROFILE_PICKER -> {
            ProfilePickerScreen(
                profiles = state.profiles,
                resolvePhoto = { viewModel.resolvePhotoFile(it) },
                onSelectProfile = { viewModel.selectProfileForUnlock(it) },
                onAddProfile = { viewModel.goToCreateProfile() },
                onOpenBackupRestore = {
                    viewModel.clearBackupPreview()
                    showBackupRestoreDialog = true
                },
            )
        }
        AuthPhase.UNLOCK_PROFILE -> {
            val target = state.selectedProfileForUnlock
            if (target != null) {
                UnlockProfileScreen(
                    profile = target,
                    photoFile = viewModel.resolvePhotoFile(target),
                    errorMessage = state.authError,
                    onUnlock = { pw -> viewModel.unlockProfile(pw) },
                    onSwitchProfile = { viewModel.goToProfilePicker() },
                    onDeleteProfile = { pid -> viewModel.deleteProfile(pid) },
                )
            } else {
                viewModel.goToProfilePicker()
            }
        }
        AuthPhase.AUTHENTICATED -> {
            AuthenticatedShell(
                viewModel = viewModel,
                state = state,
                snackbarHostState = snackbarHostState,
                onOpenRestoreDialog = {
                    viewModel.clearBackupPreview()
                    showBackupRestoreDialog = true
                },
            )
        }
    }

    if (showBackupRestoreDialog) {
        BackupRestoreDialog(
            preview = state.backupPreview,
            statusMessage = state.backupStatusMessage,
            onPickBackupFile = {
                restoreBackupPicker.launch(arrayOf("application/json", "*/*"))
            },
            onConfirmRestore = { overrideName, newPw ->
                viewModel.confirmBackupRestore(overrideName, newPw) { restoredProfile ->
                    showBackupRestoreDialog = false
                    viewModel.selectProfileForUnlock(restoredProfile)
                }
            },
            onDismiss = {
                showBackupRestoreDialog = false
                viewModel.clearBackupPreview()
            },
        )
    }
}

@Composable
private fun AuthenticatedShell(
    viewModel: StudyPathViewModel,
    state: StudyPathUiState,
    snackbarHostState: SnackbarHostState,
    onOpenRestoreDialog: () -> Unit,
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    var assignDialogSchedule by remember { mutableStateOf<StudySchedule?>(null) }
    var packagePendingExport by remember { mutableStateOf<ContentPackage?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshReminders()
    }

    val packageImportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.startPackageImportFromUri(context, uri)
        }
    }

    val packageExportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val pkg = packagePendingExport
        packagePendingExport = null
        if (uri != null && pkg != null) {
            viewModel.exportPackageToUri(context, pkg.packageId, uri) { err ->
                if (err != null) {
                    // Errors surfaced cleanly
                }
            }
        }
    }

    val backupExportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportActiveProfileBackup(context, uri) {}
        }
    }

    // Handle deep link from reminder tap once profile is unlocked
    LaunchedEffect(state.pendingDeepLink, state.activeProfile?.profileId) {
        val link = state.pendingDeepLink ?: return@LaunchedEffect
        val active = state.activeProfile ?: return@LaunchedEffect
        if (link.profileId == active.profileId) {
            viewModel.consumePendingDeepLink()
            navController.navigate(Routes.lesson(link.scheduleId, link.occurrenceDate))
        }
    }

    // JSON Import Preview Modal Flow
    if (state.importSession != null) {
        JsonImportPreviewScreen(
            session = state.importSession,
            subjects = state.subjects,
            schedules = state.schedules,
            onConfirmImport = { action, subId, createName ->
                viewModel.confirmPackageImport(action, subId, createName)
            },
            onAssignToSchedule = { schedId, pkgId ->
                viewModel.assignPackageToSchedule(schedId, pkgId)
            },
            onClose = { viewModel.clearImportSession() },
        )
        return
    }

    val isMainDestination = MainDestination.entries.any { it.route == currentRoute }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (isMainDestination && !useNavigationRail) {
                    NavigationBar {
                        MainDestination.entries.forEach { dest ->
                            NavigationBarItem(
                                selected = currentRoute == dest.route,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                                label = { Text(stringResource(dest.labelRes)) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (isMainDestination && useNavigationRail) {
                    NavigationRail {
                        Spacer(Modifier.height(12.dp))
                        MainDestination.entries.forEach { dest ->
                            NavigationRailItem(
                                selected = currentRoute == dest.route,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                                label = { Text(stringResource(dest.labelRes)) },
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier.weight(1f),
                ) {
                    composable(Routes.HOME) {
                        DashboardScreen(
                            state = state,
                            profilePhotoFile = state.activeProfile?.let { viewModel.resolvePhotoFile(it) },
                            onSwitchProfile = { viewModel.lockAndSwitchProfile() },
                            onStartOccurrence = { occ ->
                                navController.navigate(Routes.lesson(occ.schedule.scheduleId, occ.date.toIsoString()))
                            },
                            onContinueActiveSession = { active ->
                                navController.navigate(Routes.lesson(active.scheduleId, active.occurrenceDate))
                            },
                            onAssignContentToSchedule = { sched -> assignDialogSchedule = sched },
                            onCreateSchedule = { navController.navigate(Routes.editSection()) },
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onOpenSettings = {
                                navController.navigate(Routes.SETTINGS)
                            },
                        )
                    }

                    composable(Routes.SCHEDULE) {
                        ScheduleWeekScreen(
                            state = state,
                            occurrencesForDate = { d -> viewModel.occurrencesForDate(d) },
                            onCreateSection = { navController.navigate(Routes.editSection()) },
                            onEditSection = { sched -> navController.navigate(Routes.editSection(sched.scheduleId)) },
                            onStartOccurrence = { occ ->
                                navController.navigate(Routes.lesson(occ.schedule.scheduleId, occ.date.toIsoString()))
                            },
                            onToggleEnabled = { id -> viewModel.toggleScheduleEnabled(id) },
                            onDuplicateSection = { id -> viewModel.duplicateSchedule(id) },
                            onDeleteSection = { id -> viewModel.deleteSchedule(id) },
                            onAssignPackage = { sched -> assignDialogSchedule = sched },
                        )
                    }

                    composable(Routes.SUBJECTS) {
                        SubjectsScreen(
                            state = state,
                            onCreateSubject = { name, color -> viewModel.createSubject(name, color) },
                            onUpdateSubject = { id, name, color -> viewModel.updateSubject(id, name, color) },
                            onSetSubjectArchived = { id, arch -> viewModel.setSubjectArchived(id, arch) },
                            onDeleteSubjectPermanently = { id -> viewModel.deleteSubjectPermanently(id) },
                            onImportJsonClick = { packageImportPicker.launch(arrayOf("application/json", "*/*")) },
                            onExportPackageClick = { pkg ->
                                packagePendingExport = pkg
                                packageExportPicker.launch("${pkg.packageId}.json")
                            },
                            onDeletePackage = { pkgId -> viewModel.deletePackage(pkgId) },
                            onAssignPackageToSchedule = { schedId, pkgId ->
                                viewModel.assignPackageToSchedule(schedId, pkgId)
                            },
                            onCreateSectionForSubject = { navController.navigate(Routes.editSection()) },
                        )
                    }

                    composable(Routes.PROGRESS) {
                        ProgressScreen(
                            state = state,
                            ttsController = viewModel.ttsController,
                            onMarkIncorrectResolved = { id -> viewModel.markIncorrectQuestionResolved(id) },
                            onRemoveDifficultWord = { id -> viewModel.removeDifficultWord(id) },
                            onRemoveBookmark = { id -> viewModel.removeBookmark(id) },
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            state = state,
                            profilePhotoFile = state.activeProfile?.let { viewModel.resolvePhotoFile(it) },
                            ttsController = viewModel.ttsController,
                            onUpdateSettings = { viewModel.updateSettings(it) },
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onUpdatePhoto = { uri -> viewModel.updateActiveProfilePhoto(context, uri) },
                            onRenameProfile = { name -> viewModel.updateActiveProfileName(name) },
                            onChangePassword = { cur, nw, conf, cb ->
                                viewModel.changeActivePassword(cur, nw, conf, cb)
                            },
                            onSwitchProfile = { viewModel.lockAndSwitchProfile() },
                            onDeleteProfile = { pid -> viewModel.deleteProfile(pid) },
                            onExportBackupClick = {
                                val safeName = (state.activeProfile?.name ?: "studypath")
                                    .lowercase()
                                    .replace(Regex("[^a-z0-9]+"), "_")
                                backupExportPicker.launch("${safeName}_backup_${StudyClock.backupTimestamp()}.json")
                            },
                            onRestoreBackupClick = onOpenRestoreDialog,
                        )
                    }

                    composable(
                        route = Routes.EDIT_SECTION,
                        arguments = listOf(navArgument("scheduleId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }),
                    ) { backStackEntry ->
                        val schedId = backStackEntry.arguments?.getString("scheduleId")
                        val existing = state.schedules.firstOrNull { it.scheduleId == schedId }
                        CreateEditSectionScreen(
                            existingSchedule = existing,
                            subjects = state.subjects,
                            packages = state.packages,
                            defaultReminderMinutes = state.settings.defaultReminderMinutes,
                            newScheduleId = { viewModel.scheduleRepo.newScheduleId() },
                            detectConflicts = { viewModel.detectScheduleConflicts(it) },
                            onCreateInlineSubject = { name, color, onCreated ->
                                viewModel.createSubject(name, color) { created, _ ->
                                    if (created != null) onCreated(created)
                                }
                            },
                            onImportPackageClick = {
                                packageImportPicker.launch(arrayOf("application/json", "*/*"))
                            },
                            onSave = { sched ->
                                viewModel.saveSchedule(sched)
                                navController.popBackStack()
                            },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = Routes.LESSON,
                        arguments = listOf(
                            navArgument("scheduleId") { type = NavType.StringType },
                            navArgument("date") { type = NavType.StringType },
                        ),
                    ) { backStackEntry ->
                        val schedId = backStackEntry.arguments?.getString("scheduleId").orEmpty()
                        val dateIso = backStackEntry.arguments?.getString("date").orEmpty()
                        val date = StudyDate.parseOrNull(dateIso) ?: state.todayDate
                        val occurrences = viewModel.occurrencesForDate(date)
                        val occ = occurrences.firstOrNull { it.schedule.scheduleId == schedId }

                        if (occ == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text("Scheduled session not found.", style = MaterialTheme.typography.titleMedium)
                                    Button(onClick = { navController.popBackStack() }) {
                                        Text("Back")
                                    }
                                }
                            }
                        } else {
                            val difficultWordIds = remember(state.progress.difficultWords) {
                                state.progress.difficultWords.map { it.wordId }.toSet()
                            }
                            LessonRunnerScreen(
                                occurrence = occ,
                                bookmarks = state.bookmarks,
                                difficultWordIds = difficultWordIds,
                                ttsController = viewModel.ttsController,
                                onMarkOpened = { viewModel.markSessionOpened(occ) },
                                onCompleteSession = { pkg, day, startedAtIso, durationSec, answers, spAtt, spCor ->
                                    viewModel.recordSessionCompleted(
                                        occurrence = occ,
                                        contentPackage = pkg,
                                        day = day,
                                        startedAtIso = startedAtIso,
                                        durationSeconds = durationSec,
                                        answers = answers,
                                        spellingAttempts = spAtt,
                                        spellingCorrect = spCor,
                                    )
                                },
                                onToggleBookmark = { pkg, day, ref, title, excerpt ->
                                    viewModel.toggleBookmark(
                                        subjectId = occ.schedule.subjectId,
                                        subjectName = occ.subject?.name ?: pkg.subjectName,
                                        learningMode = occ.schedule.learningMode,
                                        contentPackage = pkg,
                                        day = day,
                                        ref = ref,
                                        title = title,
                                        excerpt = excerpt,
                                    )
                                },
                                onToggleDifficultWord = { pkg, day, word, att, cor ->
                                    viewModel.toggleDifficultWord(
                                        subjectId = occ.schedule.subjectId,
                                        subjectName = occ.subject?.name ?: pkg.subjectName,
                                        packageId = pkg.packageId,
                                        dayId = day.dayId,
                                        word = word,
                                        attempts = att,
                                        correctCount = cor,
                                    )
                                },
                                onAssignContent = { assignDialogSchedule = occ.schedule },
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }

    // Quick Assign Package Dialog
    assignDialogSchedule?.let { sched ->
        val matching = state.packages.filter { it.learningMode == sched.learningMode }
        AlertDialog(
            onDismissRequest = { assignDialogSchedule = null },
            title = { Text("Assign ${sched.learningMode.label} Package") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Section: ${sched.sectionName}", style = MaterialTheme.typography.labelLarge)
                    if (matching.isEmpty()) {
                        Text(
                            "No imported ${sched.learningMode.label} packages yet. Import a JSON package first.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        matching.forEach { pkg ->
                            OutlinedButton(
                                onClick = {
                                    viewModel.assignPackageToSchedule(sched.scheduleId, pkg.packageId)
                                    assignDialogSchedule = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(pkg.title)
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = {
                            assignDialogSchedule = null
                            packageImportPicker.launch(arrayOf("application/json", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import New .json Package")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { assignDialogSchedule = null }) { Text("Close") }
            },
        )
    }
}
