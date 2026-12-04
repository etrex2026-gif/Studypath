package com.example.data.repository

import com.example.data.validation.PackageCodec
import com.example.domain.model.*
import com.example.util.*
import java.io.File
import java.util.UUID

data class BackupPreview(
    val formatVersion: Int,
    val exportedAt: String,
    val studentName: String,
    val originalProfileId: String,
    val subjectCount: Int,
    val scheduleCount: Int,
    val packageCount: Int,
    val attemptCount: Int,
    val bookmarkCount: Int,
    val hasPhoto: Boolean,
    val rawObj: JsonValue.Obj,
)

class BackupRepository(
    private val store: AtomicFileStore,
    private val profileRepository: ProfileRepository,
    private val subjectRepository: SubjectRepository,
    private val scheduleRepository: ScheduleRepository,
    private val contentRepository: ContentRepository,
    private val progressRepository: ProgressRepository,
) {

    fun buildProfileBackupJson(profileId: String): Result<String> {
        val profile = profileRepository.getProfile(profileId)
            ?: return Result.failure(IllegalStateException("Profile not found."))
        val subjects = subjectRepository.loadSubjects(profileId)
        val schedules = scheduleRepository.loadSchedules(profileId)
        val progress = progressRepository.loadProgress(profileId)
        val bookmarks = progressRepository.loadBookmarks(profileId)
        val packages = contentRepository.listPackages(profileId)

        val photoBase64 = profileRepository.resolvePhotoFile(profile)?.let { file ->
            try {
                Base64Codec.encode(file.readBytes())
            } catch (_: Exception) {
                null
            }
        }

        val timestamp = StudyClock.backupTimestamp()
        val exportedAt = StudyClock.nowIsoUtc()

        val manifest = StudyJson.objOf(
            "formatVersion" to StudyJson.num(BACKUP_FORMAT_VERSION),
            "backupType" to StudyJson.str("STUDYPATH_PROFILE_BACKUP"),
            "exportedAt" to StudyJson.str(exportedAt),
            "profile" to profileRepository.toJson(profile),
            "photoBase64" to StudyJson.str(photoBase64),
            "subjectsFile" to subjectRepository.toJson(SubjectsFile(SubjectsFile.CURRENT_FORMAT_VERSION, subjects)),
            "schedulesFile" to scheduleRepository.toJson(SchedulesFile(SchedulesFile.CURRENT_FORMAT_VERSION, schedules)),
            "progressFile" to progressRepository.toJson(progress),
            "bookmarksFile" to StudyJson.objOf(
                "formatVersion" to StudyJson.num(BookmarksFile.CURRENT_FORMAT_VERSION),
                "bookmarks" to StudyJson.arr(bookmarks.map { b ->
                    StudyJson.objOf(
                        "bookmarkId" to StudyJson.str(b.bookmarkId),
                        "subjectId" to StudyJson.str(b.subjectId),
                        "subjectNameSnapshot" to StudyJson.str(b.subjectNameSnapshot),
                        "learningMode" to StudyJson.str(b.learningMode.name),
                        "packageId" to StudyJson.str(b.packageId),
                        "packageTitleSnapshot" to StudyJson.str(b.packageTitleSnapshot),
                        "dayId" to StudyJson.str(b.dayId),
                        "topicSnapshot" to StudyJson.str(b.topicSnapshot),
                        "blockOrPassageRef" to StudyJson.str(b.blockOrPassageRef),
                        "title" to StudyJson.str(b.title),
                        "excerpt" to StudyJson.str(b.excerpt),
                        "createdAt" to StudyJson.str(b.createdAt),
                    )
                }),
            ),
            "packages" to StudyJson.arr(packages.map { PackageCodec.toJson(it) }),
        )

        // Also store local manifest snapshot under app-data/backups/{backupTimestamp}/manifest.json
        val localBackupDir = File(store.backupsDir(), timestamp)
        localBackupDir.mkdirs()
        store.writeJsonAtomically(File(localBackupDir, "manifest.json"), manifest)

        return Result.success(StudyJson.stringify(manifest, pretty = true))
    }

    fun parseAndValidateBackup(rawJson: String): Result<BackupPreview> {
        val obj = try {
            StudyJson.parseObject(rawJson)
        } catch (e: JsonSyntaxException) {
            return Result.failure(IllegalArgumentException("Malformed backup JSON: ${e.message}"))
        }

        val backupType = obj.stringOrNull("backupType")
        if (backupType != "STUDYPATH_PROFILE_BACKUP") {
            return Result.failure(IllegalArgumentException("Selected JSON is not a valid StudyPath profile backup."))
        }
        val version = obj.intOrNull("formatVersion")
            ?: return Result.failure(IllegalArgumentException("Backup formatVersion is missing."))
        if (version != BACKUP_FORMAT_VERSION) {
            return Result.failure(
                IllegalArgumentException("Unsupported backup formatVersion ($version). Created for a newer or unsupported app version.")
            )
        }

        val profileObj = obj.objOrNull("profile")
            ?: return Result.failure(IllegalArgumentException("Backup is missing profile metadata."))
        val studentName = profileObj.stringOrNull("name")?.trim().orEmpty()
        val origId = profileObj.stringOrNull("profileId")?.trim().orEmpty()
        if (studentName.isEmpty() || origId.isEmpty()) {
            return Result.failure(IllegalArgumentException("Backup profile name or profileId is missing."))
        }

        val subjectsCount = obj.objOrNull("subjectsFile")?.arrOrNull("subjects")?.items?.size ?: 0
        val schedulesCount = obj.objOrNull("schedulesFile")?.arrOrNull("schedules")?.items?.size ?: 0
        val packagesArr = obj.arrOrNull("packages")?.items ?: emptyList()

        // Validate every embedded content package
        packagesArr.forEachIndexed { idx, pkgVal ->
            val pkgObj = pkgVal as? JsonValue.Obj
                ?: return Result.failure(IllegalArgumentException("Backup packages[$idx] is not an object."))
            val validation = PackageCodec.parseAndValidate(StudyJson.stringify(pkgObj, pretty = false))
            if (!validation.isValid) {
                return Result.failure(
                    IllegalArgumentException("Invalid package at packages[$idx]: ${validation.errors.firstOrNull()}")
                )
            }
        }

        val attemptsCount = obj.objOrNull("progressFile")?.arrOrNull("attempts")?.items?.size ?: 0
        val bookmarksCount = obj.objOrNull("bookmarksFile")?.arrOrNull("bookmarks")?.items?.size ?: 0

        return Result.success(
            BackupPreview(
                formatVersion = version,
                exportedAt = obj.stringOrNull("exportedAt") ?: "",
                studentName = studentName,
                originalProfileId = origId,
                subjectCount = subjectsCount,
                scheduleCount = schedulesCount,
                packageCount = packagesArr.size,
                attemptCount = attemptsCount,
                bookmarkCount = bookmarksCount,
                hasPhoto = !obj.stringOrNull("photoBase64").isNullOrBlank(),
                rawObj = obj,
            )
        )
    }

    /**
     * Restores a validated backup as a fresh isolated local profile on this device,
     * preserving subjects, schedules, packages, progress, bookmarks, and photo.
     */
    fun restoreAsNewProfile(
        preview: BackupPreview,
        overrideName: String? = null,
        newPassword: CharArray? = null,
    ): Result<StudentProfile> {
        val obj = preview.rawObj
        val profileObj = obj.objOrNull("profile")!!
        val pwObj = profileObj.objOrNull("password")

        val passwordHash = if (newPassword != null && newPassword.isNotEmpty()) {
            PasswordHasher.hashPassword(newPassword)
        } else if (pwObj != null) {
            DerivedPasswordHash(
                algorithm = pwObj.stringOrNull("algorithm") ?: PasswordHasher.ALGORITHM,
                saltBase64 = pwObj.stringOrNull("saltBase64") ?: "",
                hashBase64 = pwObj.stringOrNull("hashBase64") ?: "",
                iterations = pwObj.intOrNull("iterations") ?: PasswordHasher.DEFAULT_ITERATIONS,
            )
        } else {
            return Result.failure(IllegalArgumentException("Please enter a password for the restored profile."))
        }

        val existingIds = profileRepository.listProfiles().map { it.profileId }.toSet()
        var targetProfileId = preview.originalProfileId
        if (targetProfileId in existingIds) {
            targetProfileId = "profile_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        }

        store.ensureProfileStructure(targetProfileId)

        var relativePhotoPath: String? = null
        val photoBase64 = obj.stringOrNull("photoBase64")
        if (!photoBase64.isNullOrBlank()) {
            try {
                val bytes = Base64Codec.decode(photoBase64)
                val dest = File(store.mediaDir(targetProfileId), AtomicFileStore.PROFILE_PHOTO_FILENAME)
                dest.writeBytes(bytes)
                relativePhotoPath = "media/${AtomicFileStore.PROFILE_PHOTO_FILENAME}"
            } catch (_: Exception) {
                relativePhotoPath = null
            }
        }

        val restoredProfile = StudentProfile(
            formatVersion = StudentProfile.CURRENT_FORMAT_VERSION,
            profileId = targetProfileId,
            name = overrideName?.trim()?.takeIf { it.isNotEmpty() } ?: preview.studentName,
            photoPath = relativePhotoPath,
            password = passwordHash,
            createdAt = profileObj.stringOrNull("createdAt") ?: StudyClock.nowIsoUtc(),
        )
        profileRepository.saveProfile(restoredProfile)

        obj.objOrNull("subjectsFile")?.let {
            store.writeJsonAtomically(store.subjectsFile(targetProfileId), it)
        }
        obj.objOrNull("schedulesFile")?.let {
            store.writeJsonAtomically(store.schedulesFile(targetProfileId), it)
        }
        obj.objOrNull("progressFile")?.let {
            store.writeJsonAtomically(store.progressFile(targetProfileId), it)
        }
        obj.objOrNull("bookmarksFile")?.let {
            store.writeJsonAtomically(store.bookmarksFile(targetProfileId), it)
        }
        obj.arrOrNull("packages")?.items?.forEach { pkgVal ->
            val pkgObj = pkgVal as? JsonValue.Obj ?: return@forEach
            val parsed = PackageCodec.parseAndValidate(StudyJson.stringify(pkgObj, pretty = false)).contentPackage
            if (parsed != null) {
                contentRepository.savePackage(targetProfileId, parsed)
            }
        }

        return Result.success(restoredProfile)
    }

    companion object {
        const val BACKUP_FORMAT_VERSION = 1
    }
}
