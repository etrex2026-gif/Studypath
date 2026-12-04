package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.*
import com.example.data.validation.PackageCodec
import com.example.data.validation.PackageValidationResult
import com.example.domain.engine.ScheduleRecurrenceEngine
import com.example.domain.model.*
import com.example.media.OfflineTtsController
import com.example.notifications.ReminderScheduleStatus
import com.example.notifications.ReminderScheduler
import com.example.ui.theme.ThemePreference
import com.example.util.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class AuthPhase {
    FIRST_LAUNCH_CREATE,
    PROFILE_PICKER,
    UNLOCK_PROFILE,
    AUTHENTICATED,
}

data class PendingDeepLink(
    val profileId: String,
    val scheduleId: String,
    val occurrenceDate: String,
)

data class PackageImportSession(
    val validation: PackageValidationResult,
    val rawJson: String,
    val isDuplicateId: Boolean,
    val linkedCompletedSessionsCount: Int,
    val matchingSubject: Subject?,
    val importedPackage: ContentPackage? = null,
)

data class StudyPathUiState(
    val isLoading: Boolean = true,
    val authPhase: AuthPhase = AuthPhase.FIRST_LAUNCH_CREATE,
    val settings: AppSettings = AppSettings(),
    val profiles: List<StudentProfile> = emptyList(),
    val selectedProfileForUnlock: StudentProfile? = null,
    val activeProfile: StudentProfile? = null,
    val authError: String? = null,

    val subjects: List<Subject> = emptyList(),
    val schedules: List<StudySchedule> = emptyList(),
    val packages: List<ContentPackage> = emptyList(),
    val progress: ProgressFile = ProgressFile(),
    val bookmarks: List<BookmarkItem> = emptyList(),

    val todayDate: StudyDate = StudyDate.today(),
    val todayOccurrences: List<ScheduledOccurrence> = emptyList(),
    val progressSummary: ProgressSummary = ProgressSummary(0, 0, null, 0, 0, null, null, false),

    val reminderStatus: ReminderScheduleStatus = ReminderScheduleStatus.Scheduled(0),
    val pendingDeepLink: PendingDeepLink? = null,

    val importSession: PackageImportSession? = null,
    val importError: String? = null,
    val backupPreview: BackupPreview? = null,
    val backupStatusMessage: String? = null,
    val statusBannerMessage: String? = null,
)

class StudyPathViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val fileStore = AtomicFileStore(appContext)
    val settingsRepo = SettingsRepository(fileStore)
    val profileRepo = ProfileRepository(fileStore)
    val subjectRepo = SubjectRepository(fileStore)
    val scheduleRepo = ScheduleRepository(fileStore)
    val contentRepo = ContentRepository(fileStore)
    val progressRepo = ProgressRepository(fileStore)
    val backupRepo = BackupRepository(
        store = fileStore,
        profileRepository = profileRepo,
        subjectRepository = subjectRepo,
        scheduleRepository = scheduleRepo,
        contentRepository = contentRepo,
        progressRepository = progressRepo,
    )
    val reminderScheduler = ReminderScheduler(appContext)
    val ttsController = OfflineTtsController(appContext)

    private val _uiState = MutableStateFlow(StudyPathUiState())
    val uiState: StateFlow<StudyPathUiState> = _uiState.asStateFlow()

    init {
        loadInitialState()
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            val (settings, profiles, remStatus) = withContext(Dispatchers.IO) {
                val s = settingsRepo.loadSettings()
                val p = profileRepo.listProfiles()
                val r = reminderScheduler.checkNotificationAvailability()
                Triple(s, p, r)
            }
            ttsController.initialize(
                initialRate = settings.speechRate,
                initialPitch = settings.speechPitch,
                initialVolume = settings.speechVolume,
                preferredVoiceName = settings.selectedVoiceName,
            )

            val initialPhase = when {
                profiles.isEmpty() -> AuthPhase.FIRST_LAUNCH_CREATE
                else -> AuthPhase.PROFILE_PICKER
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    settings = settings,
                    profiles = profiles,
                    authPhase = initialPhase,
                    reminderStatus = remStatus,
                )
            }
        }
    }

    fun handleNotificationDeepLink(profileId: String?, scheduleId: String?, occurrenceDate: String?) {
        if (profileId.isNullOrBlank() || scheduleId.isNullOrBlank()) return
        val link = PendingDeepLink(
            profileId = profileId,
            scheduleId = scheduleId,
            occurrenceDate = occurrenceDate ?: StudyDate.today().toIsoString(),
        )
        val state = _uiState.value
        val active = state.activeProfile
        if (active != null && active.profileId == link.profileId) {
            _uiState.update { it.copy(pendingDeepLink = link) }
        } else {
            val targetProfile = state.profiles.firstOrNull { it.profileId == link.profileId }
                ?: profileRepo.getProfile(link.profileId)
            if (targetProfile != null) {
                // Lock current profile before switching
                _uiState.update {
                    it.copy(
                        activeProfile = null,
                        selectedProfileForUnlock = targetProfile,
                        authPhase = AuthPhase.UNLOCK_PROFILE,
                        pendingDeepLink = link,
                        authError = null,
                    )
                }
            }
        }
    }

    fun consumePendingDeepLink() {
        _uiState.update { it.copy(pendingDeepLink = null) }
    }

    fun resolvePhotoFile(profile: StudentProfile): File? = profileRepo.resolvePhotoFile(profile)

    // --- Authentication & Profiles ---

    fun selectProfileForUnlock(profile: StudentProfile) {
        _uiState.update {
            it.copy(
                selectedProfileForUnlock = profile,
                authPhase = AuthPhase.UNLOCK_PROFILE,
                authError = null,
            )
        }
    }

    fun goToProfilePicker() {
        val profiles = profileRepo.listProfiles()
        _uiState.update {
            it.copy(
                profiles = profiles,
                selectedProfileForUnlock = null,
                authPhase = if (profiles.isEmpty()) AuthPhase.FIRST_LAUNCH_CREATE else AuthPhase.PROFILE_PICKER,
                authError = null,
            )
        }
    }

    fun goToCreateProfile() {
        _uiState.update {
            it.copy(
                authPhase = AuthPhase.FIRST_LAUNCH_CREATE,
                authError = null,
            )
        }
    }

    fun createProfile(
        context: Context,
        name: String,
        password: String,
        confirmPassword: String,
        photoUri: Uri?,
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            _uiState.update { it.copy(authError = "Please enter the student's name.") }
            return
        }
        if (password.isEmpty()) {
            _uiState.update { it.copy(authError = "Please enter a password.") }
            return
        }
        if (password != confirmPassword) {
            _uiState.update { it.copy(authError = "Passwords do not match.") }
            return
        }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                profileRepo.createProfile(context, cleanName, password.toCharArray(), photoUri)
            }
            result.onSuccess { created ->
                val updatedSettings = _uiState.value.settings.copy(lastSelectedProfileId = created.profileId)
                withContext(Dispatchers.IO) { settingsRepo.saveSettings(updatedSettings) }
                unlockAndLoadProfile(created, updatedSettings)
            }.onFailure { err ->
                _uiState.update { it.copy(authError = err.message ?: "Failed to create profile.") }
            }
        }
    }

    fun unlockProfile(password: String) {
        val target = _uiState.value.selectedProfileForUnlock ?: return
        if (password.isEmpty()) {
            _uiState.update { it.copy(authError = "Please enter your password.") }
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                profileRepo.verifyPassword(target.profileId, password.toCharArray())
            }
            if (ok) {
                val updatedSettings = _uiState.value.settings.copy(lastSelectedProfileId = target.profileId)
                withContext(Dispatchers.IO) { settingsRepo.saveSettings(updatedSettings) }
                unlockAndLoadProfile(target, updatedSettings)
            } else {
                _uiState.update { it.copy(authError = "Incorrect password. Please try again.") }
            }
        }
    }

    fun lockAndSwitchProfile() {
        ttsController.stop()
        val profiles = profileRepo.listProfiles()
        _uiState.update {
            it.copy(
                activeProfile = null,
                selectedProfileForUnlock = null,
                profiles = profiles,
                subjects = emptyList(),
                schedules = emptyList(),
                packages = emptyList(),
                progress = ProgressFile(),
                bookmarks = emptyList(),
                todayOccurrences = emptyList(),
                authPhase = if (profiles.isEmpty()) AuthPhase.FIRST_LAUNCH_CREATE else AuthPhase.PROFILE_PICKER,
                authError = null,
                importSession = null,
            )
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                profileRepo.deleteProfile(profileId)
                reminderScheduler.rescheduleAllProfiles()
            }
            val profiles = withContext(Dispatchers.IO) { profileRepo.listProfiles() }
            val activeWasDeleted = _uiState.value.activeProfile?.profileId == profileId
            if (activeWasDeleted) {
                lockAndSwitchProfile()
            } else {
                _uiState.update {
                    it.copy(
                        profiles = profiles,
                        selectedProfileForUnlock = null,
                        authPhase = if (profiles.isEmpty()) AuthPhase.FIRST_LAUNCH_CREATE else AuthPhase.PROFILE_PICKER,
                    )
                }
            }
        }
    }

    fun updateActiveProfilePhoto(context: Context, uri: Uri) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                profileRepo.updateProfilePhoto(context, profile.profileId, uri)
            }
            res.onSuccess { updated ->
                val list = withContext(Dispatchers.IO) { profileRepo.listProfiles() }
                _uiState.update {
                    it.copy(
                        activeProfile = updated,
                        profiles = list,
                        statusBannerMessage = "Profile photo updated.",
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusBannerMessage = err.message) }
            }
        }
    }

    fun updateActiveProfileName(newName: String) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                profileRepo.updateProfileName(profile.profileId, newName)
            }
            res.onSuccess { updated ->
                val list = withContext(Dispatchers.IO) { profileRepo.listProfiles() }
                _uiState.update {
                    it.copy(
                        activeProfile = updated,
                        profiles = list,
                        statusBannerMessage = "Profile name updated.",
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusBannerMessage = err.message) }
            }
        }
    }

    fun changeActivePassword(currentPw: String, newPw: String, confirmNewPw: String, onResult: (String?) -> Unit) {
        val profile = _uiState.value.activeProfile ?: return
        if (newPw.isEmpty()) {
            onResult("New password cannot be blank.")
            return
        }
        if (newPw != confirmNewPw) {
            onResult("New passwords do not match.")
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                profileRepo.changePassword(profile.profileId, currentPw.toCharArray(), newPw.toCharArray())
            }
            res.onSuccess { updated ->
                _uiState.update { it.copy(activeProfile = updated) }
                onResult(null)
            }.onFailure { err ->
                onResult(err.message ?: "Failed to update password.")
            }
        }
    }

    private suspend fun unlockAndLoadProfile(profile: StudentProfile, settings: AppSettings) {
        val loaded = withContext(Dispatchers.IO) {
            val pid = profile.profileId
            val subjects = subjectRepo.loadSubjects(pid)
            val schedules = scheduleRepo.loadSchedules(pid)
            val packages = contentRepo.listPackages(pid)
            val progress = progressRepo.loadProgress(pid)
            val bookmarks = progressRepo.loadBookmarks(pid)
            val profiles = profileRepo.listProfiles()
            val remStatus = reminderScheduler.rescheduleAllProfiles()
            LoadedProfileBundle(profiles, subjects, schedules, packages, progress, bookmarks, remStatus)
        }
        val today = StudyDate.today()
        val occurrences = computeOccurrences(today, loaded.schedules, loaded.subjects, loaded.packages, loaded.progress)
        val summary = progressRepo.computeSummary(today, loaded.schedules, loaded.progress)

        _uiState.update {
            it.copy(
                authPhase = AuthPhase.AUTHENTICATED,
                settings = settings,
                profiles = loaded.profiles,
                activeProfile = profile,
                selectedProfileForUnlock = null,
                authError = null,
                subjects = loaded.subjects,
                schedules = loaded.schedules,
                packages = loaded.packages,
                progress = loaded.progress,
                bookmarks = loaded.bookmarks,
                todayDate = today,
                todayOccurrences = occurrences,
                progressSummary = summary,
                reminderStatus = loaded.remStatus,
            )
        }
    }

    fun refreshActiveProfileData() {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            unlockAndLoadProfile(profile, _uiState.value.settings)
        }
    }

    // --- Subjects CRUD ---

    fun createSubject(name: String, colorTag: SubjectColorTag, onResult: (Subject?, String?) -> Unit = { _, _ -> }) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { subjectRepo.createSubject(pid, name, colorTag) }
            res.onSuccess { created ->
                reloadProfileDerivedState(pid)
                onResult(created, null)
            }.onFailure { err ->
                onResult(null, err.message)
            }
        }
    }

    fun updateSubject(subjectId: String, name: String, colorTag: SubjectColorTag, onResult: (String?) -> Unit = {}) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { subjectRepo.updateSubject(pid, subjectId, name, colorTag) }
            res.onSuccess {
                reloadProfileDerivedState(pid)
                onResult(null)
            }.onFailure { err ->
                onResult(err.message)
            }
        }
    }

    fun setSubjectArchived(subjectId: String, archived: Boolean) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { subjectRepo.setArchived(pid, subjectId, archived) }
            reloadProfileDerivedState(pid)
        }
    }

    fun deleteSubjectPermanently(subjectId: String) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                subjectRepo.deleteSubject(pid, subjectId)
                scheduleRepo.deleteSchedulesForSubject(pid, subjectId)
                progressRepo.deleteSubjectProgress(pid, subjectId)
                reminderScheduler.rescheduleAllProfiles()
            }
            reloadProfileDerivedState(pid)
        }
    }

    // --- Schedules CRUD ---

    fun detectScheduleConflicts(candidate: StudySchedule): List<ScheduleConflict> {
        return ScheduleRecurrenceEngine.detectConflicts(candidate, _uiState.value.schedules)
    }

    fun saveSchedule(schedule: StudySchedule) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            val remStatus = withContext(Dispatchers.IO) {
                scheduleRepo.upsertSchedule(pid, schedule)
                reminderScheduler.rescheduleAllProfiles()
            }
            reloadProfileDerivedState(pid, remStatus)
        }
    }

    fun toggleScheduleEnabled(scheduleId: String) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            val remStatus = withContext(Dispatchers.IO) {
                scheduleRepo.toggleEnabled(pid, scheduleId)
                reminderScheduler.rescheduleAllProfiles()
            }
            reloadProfileDerivedState(pid, remStatus)
        }
    }

    fun duplicateSchedule(scheduleId: String) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            val remStatus = withContext(Dispatchers.IO) {
                scheduleRepo.duplicateSchedule(pid, scheduleId)
                reminderScheduler.rescheduleAllProfiles()
            }
            reloadProfileDerivedState(pid, remStatus)
        }
    }

    fun deleteSchedule(scheduleId: String) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            val remStatus = withContext(Dispatchers.IO) {
                scheduleRepo.deleteSchedule(pid, scheduleId)
                reminderScheduler.rescheduleAllProfiles()
            }
            reloadProfileDerivedState(pid, remStatus)
        }
    }

    fun assignPackageToSchedule(scheduleId: String, packageId: String?) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { scheduleRepo.assignPackage(pid, scheduleId, packageId) }
            reloadProfileDerivedState(pid)
        }
    }

    fun occurrencesForDate(date: StudyDate): List<ScheduledOccurrence> {
        val s = _uiState.value
        return computeOccurrences(date, s.schedules, s.subjects, s.packages, s.progress, includeDisabled = true)
    }

    // --- JSON Package Importer & Exporter ---

    fun startPackageImportFromUri(context: Context, uri: Uri) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            val sessionResult = withContext(Dispatchers.IO) {
                val readRes = fileStore.readBoundedUtf8FromUri(context, uri, AtomicFileStore.MAX_IMPORT_BYTES)
                if (readRes.isFailure) {
                    return@withContext Result.failure<PackageImportSession>(
                        readRes.exceptionOrNull() ?: IllegalStateException("Failed to read file.")
                    )
                }
                val raw = readRes.getOrThrow()
                val validation = PackageCodec.parseAndValidate(raw)
                val pkg = validation.contentPackage
                val isDuplicate = pkg != null && contentRepo.packageExists(pid, pkg.packageId)
                val linkedCount = if (pkg != null) {
                    progressRepo.loadProgress(pid).attempts.count { it.packageId == pkg.packageId && it.completed }
                } else 0
                val matchingSubject = if (pkg != null) {
                    subjectRepo.loadSubjects(pid).firstOrNull {
                        it.name.equals(pkg.subjectName, ignoreCase = true) && !it.archived
                    }
                } else null

                Result.success(
                    PackageImportSession(
                        validation = validation,
                        rawJson = raw,
                        isDuplicateId = isDuplicate,
                        linkedCompletedSessionsCount = linkedCount,
                        matchingSubject = matchingSubject,
                    )
                )
            }

            sessionResult.onSuccess { session ->
                _uiState.update { it.copy(importSession = session, importError = null) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        importSession = PackageImportSession(
                            validation = PackageValidationResult(
                                contentPackage = null,
                                errors = listOf(err.message ?: "Unable to read the selected JSON file."),
                                warnings = emptyList(),
                            ),
                            rawJson = "",
                            isDuplicateId = false,
                            linkedCompletedSessionsCount = 0,
                            matchingSubject = null,
                        ),
                        importError = err.message,
                    )
                }
            }
        }
    }

    enum class ImportDuplicateAction { SAVE_NEW_OR_NORMAL, IMPORT_AS_NEW_ID, REPLACE_EXISTING }

    fun confirmPackageImport(
        duplicateAction: ImportDuplicateAction,
        selectedSubjectId: String?,
        createSubjectName: String?,
        assignScheduleId: String? = null,
    ) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        val session = _uiState.value.importSession ?: return
        val pkg = session.validation.contentPackage ?: return

        viewModelScope.launch {
            val savedPkg = withContext(Dispatchers.IO) {
                var targetSubjectId = selectedSubjectId
                if (targetSubjectId == null && !createSubjectName.isNullOrBlank()) {
                    val created = subjectRepo.createSubject(pid, createSubjectName, SubjectColorTag.INDIGO).getOrNull()
                    targetSubjectId = created?.subjectId
                }

                val stored = when (duplicateAction) {
                    ImportDuplicateAction.SAVE_NEW_OR_NORMAL -> contentRepo.savePackage(pid, pkg)
                    ImportDuplicateAction.IMPORT_AS_NEW_ID -> contentRepo.saveAsNewPackage(pid, pkg)
                    ImportDuplicateAction.REPLACE_EXISTING -> contentRepo.replacePackage(pid, pkg)
                }

                if (assignScheduleId != null) {
                    val targetSched = scheduleRepo.loadSchedules(pid).firstOrNull { it.scheduleId == assignScheduleId }
                    if (targetSched != null && targetSched.learningMode == stored.learningMode) {
                        scheduleRepo.assignPackage(pid, assignScheduleId, stored.packageId)
                    }
                }
                stored
            }
            reloadProfileDerivedState(pid)
            _uiState.update {
                it.copy(
                    importSession = session.copy(importedPackage = savedPkg),
                    statusBannerMessage = "Imported '${savedPkg.title}'",
                )
            }
        }
    }

    fun clearImportSession() {
        _uiState.update { it.copy(importSession = null, importError = null) }
    }

    fun exportPackageToUri(context: Context, packageId: String, destUri: Uri, onDone: (String?) -> Unit) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) {
                try {
                    val pkg = contentRepo.getPackage(pid, packageId)
                        ?: return@withContext "Package not found."
                    val jsonText = contentRepo.exportPackageJson(pkg)
                    context.contentResolver.openOutputStream(destUri)?.use { out ->
                        out.write(jsonText.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: return@withContext "Unable to write to destination file."
                    null
                } catch (e: Exception) {
                    e.message ?: "Export failed."
                }
            }
            onDone(err)
        }
    }

    fun deletePackage(packageId: String) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                contentRepo.deletePackage(pid, packageId)
                // Unlink schedules pointing to deleted package without erasing progress history
                scheduleRepo.loadSchedules(pid)
                    .filter { it.packageId == packageId }
                    .forEach { scheduleRepo.assignPackage(pid, it.scheduleId, null) }
            }
            reloadProfileDerivedState(pid)
        }
    }

    // --- Learning Session & Progress ---

    fun markSessionOpened(occurrence: ScheduledOccurrence) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        val lesson = (occurrence.contentState as? OccurrenceContentState.LessonReady) ?: return
        val snapshot = ActiveSessionSnapshot(
            scheduleId = occurrence.schedule.scheduleId,
            occurrenceId = occurrence.occurrenceId,
            occurrenceDate = occurrence.date.toIsoString(),
            sectionName = occurrence.schedule.sectionName,
            subjectName = occurrence.subject?.name ?: lesson.contentPackage.subjectName,
            learningMode = occurrence.schedule.learningMode,
            packageId = lesson.contentPackage.packageId,
            dayId = lesson.day.dayId,
            topic = lesson.day.topic,
            openedAt = StudyClock.nowIsoUtc(),
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) { progressRepo.setActiveSession(pid, snapshot) }
            reloadProfileDerivedState(pid)
        }
    }

    fun recordSessionCompleted(
        occurrence: ScheduledOccurrence,
        contentPackage: ContentPackage,
        day: PackageDay,
        startedAtIso: String,
        durationSeconds: Long,
        answers: List<QuestionAnswerSnapshot>,
        spellingAttempts: Int = 0,
        spellingCorrect: Int = 0,
    ) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        val attempt = SessionAttempt(
            attemptId = "att_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            scheduleId = occurrence.schedule.scheduleId,
            occurrenceId = occurrence.occurrenceId,
            occurrenceDate = occurrence.date.toIsoString(),
            sectionNameSnapshot = occurrence.schedule.sectionName,
            subjectId = occurrence.schedule.subjectId,
            subjectNameSnapshot = occurrence.subject?.name ?: contentPackage.subjectName,
            learningMode = occurrence.schedule.learningMode,
            packageId = contentPackage.packageId,
            packageTitleSnapshot = contentPackage.title,
            dayId = day.dayId,
            dayTopicSnapshot = day.topic,
            startedAt = startedAtIso,
            finishedAt = StudyClock.nowIsoUtc(),
            durationSeconds = durationSeconds,
            completed = true,
            questionsAttempted = answers.size,
            correctAnswers = answers.count { it.isCorrect == true },
            totalPoints = answers.sumOf { it.pointsPossible },
            earnedPoints = answers.sumOf { it.pointsEarned },
            needsReviewCount = answers.count { it.needsReview },
            spellingAttempts = spellingAttempts,
            spellingCorrect = spellingCorrect,
            answers = answers,
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) { progressRepo.recordAttempt(pid, attempt) }
            reloadProfileDerivedState(pid)
        }
    }

    fun toggleDifficultWord(
        subjectId: String,
        subjectName: String,
        packageId: String,
        dayId: String,
        word: SpellingWord,
        attempts: Int,
        correctCount: Int,
    ) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                progressRepo.toggleDifficultWord(
                    profileId = pid,
                    subjectId = subjectId,
                    subjectName = subjectName,
                    packageId = packageId,
                    dayId = dayId,
                    word = word,
                    attempts = attempts,
                    correctCount = correctCount,
                )
            }
            reloadProfileDerivedState(pid)
        }
    }

    fun removeDifficultWord(recordId: String) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { progressRepo.removeDifficultWord(pid, recordId) }
            reloadProfileDerivedState(pid)
        }
    }

    fun markIncorrectQuestionResolved(recordId: String) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { progressRepo.markIncorrectResolved(pid, recordId) }
            reloadProfileDerivedState(pid)
        }
    }

    fun toggleBookmark(
        subjectId: String,
        subjectName: String,
        learningMode: LearningMode,
        contentPackage: ContentPackage,
        day: PackageDay,
        ref: String,
        title: String,
        excerpt: String,
    ) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        val candidate = BookmarkItem(
            bookmarkId = "bm_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            subjectId = subjectId,
            subjectNameSnapshot = subjectName,
            learningMode = learningMode,
            packageId = contentPackage.packageId,
            packageTitleSnapshot = contentPackage.title,
            dayId = day.dayId,
            topicSnapshot = day.topic,
            blockOrPassageRef = ref,
            title = title,
            excerpt = excerpt.take(240),
            createdAt = StudyClock.nowIsoUtc(),
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) { progressRepo.toggleBookmark(pid, candidate) }
            reloadProfileDerivedState(pid)
        }
    }

    fun removeBookmark(bookmarkId: String) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { progressRepo.removeBookmark(pid, bookmarkId) }
            reloadProfileDerivedState(pid)
        }
    }

    // --- Settings & Reminders ---

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_uiState.value.settings)
        viewModelScope.launch {
            val remStatus = withContext(Dispatchers.IO) {
                settingsRepo.saveSettings(updated)
                reminderScheduler.rescheduleAllProfiles()
            }
            ttsController.setSpeechRate(updated.speechRate)
            ttsController.setSpeechPitch(updated.speechPitch)
            ttsController.setSpeechVolume(updated.speechVolume)
            updated.selectedVoiceName?.let { ttsController.selectVoice(it) }
            _uiState.update { it.copy(settings = updated, reminderStatus = remStatus) }
        }
    }

    fun refreshReminders() {
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) { reminderScheduler.rescheduleAllProfiles() }
            _uiState.update { it.copy(reminderStatus = status) }
        }
    }

    // --- Backup & Restore ---

    fun exportActiveProfileBackup(context: Context, destUri: Uri, onResult: (String?) -> Unit) {
        val pid = _uiState.value.activeProfile?.profileId ?: return
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) {
                val jsonRes = backupRepo.buildProfileBackupJson(pid)
                if (jsonRes.isFailure) return@withContext jsonRes.exceptionOrNull()?.message ?: "Backup failed."
                try {
                    context.contentResolver.openOutputStream(destUri)?.use { out ->
                        out.write(jsonRes.getOrThrow().toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: return@withContext "Unable to open output destination."
                    null
                } catch (e: Exception) {
                    e.message ?: "Failed to write backup file."
                }
            }
            _uiState.update {
                it.copy(backupStatusMessage = err ?: "Complete profile backup exported.")
            }
            onResult(err)
        }
    }

    fun prepareBackupRestore(context: Context, uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                val readRes = fileStore.readBoundedUtf8FromUri(context, uri, AtomicFileStore.MAX_BACKUP_BYTES)
                if (readRes.isFailure) {
                    return@withContext Result.failure<BackupPreview>(
                        readRes.exceptionOrNull() ?: IllegalStateException("Unable to read backup file.")
                    )
                }
                backupRepo.parseAndValidateBackup(readRes.getOrThrow())
            }
            res.onSuccess { preview ->
                _uiState.update { it.copy(backupPreview = preview, backupStatusMessage = null) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        backupPreview = null,
                        backupStatusMessage = err.message ?: "Invalid backup file.",
                    )
                }
            }
        }
    }

    fun confirmBackupRestore(overrideName: String?, newPassword: String?, onRestored: (StudentProfile) -> Unit) {
        val preview = _uiState.value.backupPreview ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                val pwChars = newPassword?.takeIf { it.isNotEmpty() }?.toCharArray()
                val restored = backupRepo.restoreAsNewProfile(preview, overrideName, pwChars)
                if (restored.isSuccess) {
                    reminderScheduler.rescheduleAllProfiles()
                }
                restored
            }
            res.onSuccess { profile ->
                val profiles = withContext(Dispatchers.IO) { profileRepo.listProfiles() }
                _uiState.update {
                    it.copy(
                        profiles = profiles,
                        backupPreview = null,
                        backupStatusMessage = "Restored profile '${profile.name}'.",
                    )
                }
                onRestored(profile)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(backupStatusMessage = err.message ?: "Failed to restore backup.")
                }
            }
        }
    }

    fun clearBackupPreview() {
        _uiState.update { it.copy(backupPreview = null, backupStatusMessage = null) }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    private suspend fun reloadProfileDerivedState(profileId: String, remStatus: ReminderScheduleStatus? = null) {
        val data = withContext(Dispatchers.IO) {
            val subjects = subjectRepo.loadSubjects(profileId)
            val schedules = scheduleRepo.loadSchedules(profileId)
            val packages = contentRepo.listPackages(profileId)
            val progress = progressRepo.loadProgress(profileId)
            val bookmarks = progressRepo.loadBookmarks(profileId)
            val r = remStatus ?: _uiState.value.reminderStatus
            LoadedProfileBundle(_uiState.value.profiles, subjects, schedules, packages, progress, bookmarks, r)
        }
        val today = StudyDate.today()
        val occs = computeOccurrences(today, data.schedules, data.subjects, data.packages, data.progress)
        val summary = progressRepo.computeSummary(today, data.schedules, data.progress)
        _uiState.update {
            it.copy(
                subjects = data.subjects,
                schedules = data.schedules,
                packages = data.packages,
                progress = data.progress,
                bookmarks = data.bookmarks,
                todayDate = today,
                todayOccurrences = occs,
                progressSummary = summary,
                reminderStatus = data.remStatus,
            )
        }
    }

    private fun computeOccurrences(
        date: StudyDate,
        schedules: List<StudySchedule>,
        subjects: List<Subject>,
        packages: List<ContentPackage>,
        progress: ProgressFile,
        includeDisabled: Boolean = false,
    ): List<ScheduledOccurrence> {
        val subjectsById = subjects.associateBy { it.subjectId }
        val packagesById = packages.associateBy { it.packageId }
        val completedIds = progress.attempts.filter { it.completed }.map { it.occurrenceId }.toSet()
        val activeOccId = progress.activeInProgress?.occurrenceId
        return ScheduleRecurrenceEngine.generateOccurrencesForDate(
            date = date,
            schedules = schedules,
            subjectsById = subjectsById,
            packagesById = packagesById,
            completedOccurrenceIds = completedIds,
            activeOccurrenceId = activeOccId,
            includeDisabled = includeDisabled,
        )
    }

    override fun onCleared() {
        super.onCleared()
        ttsController.shutdown()
    }

    private data class LoadedProfileBundle(
        val profiles: List<StudentProfile>,
        val subjects: List<Subject>,
        val schedules: List<StudySchedule>,
        val packages: List<ContentPackage>,
        val progress: ProgressFile,
        val bookmarks: List<BookmarkItem>,
        val remStatus: ReminderScheduleStatus,
    )
}
