package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.domain.model.StudentProfile
import com.example.util.*
import java.io.File
import java.util.UUID

class ProfileRepository(private val store: AtomicFileStore) {

    fun listProfiles(): List<StudentProfile> {
        val dirs = store.profilesDir().listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val profileFile = File(dir, "profile.json")
            readProfileFromFile(profileFile)
        }.sortedBy { it.createdAt }
    }

    fun getProfile(profileId: String): StudentProfile? {
        return try {
            readProfileFromFile(store.profileFile(profileId))
        } catch (_: Exception) {
            null
        }
    }

    fun createProfile(
        context: Context?,
        name: String,
        password: CharArray,
        photoUri: Uri? = null,
    ): Result<StudentProfile> {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Student name cannot be blank."))
        }
        if (password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Password cannot be blank."))
        }

        val profileId = "profile_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        store.ensureProfileStructure(profileId)

        var relativePhotoPath: String? = null
        if (context != null && photoUri != null) {
            val photoRes = store.copyProfilePhoto(context, profileId, photoUri)
            if (photoRes.isSuccess) {
                relativePhotoPath = photoRes.getOrNull()
            }
        }

        val derived = PasswordHasher.hashPassword(password)
        val profile = StudentProfile(
            formatVersion = StudentProfile.CURRENT_FORMAT_VERSION,
            profileId = profileId,
            name = cleanName,
            photoPath = relativePhotoPath,
            password = derived,
            createdAt = StudyClock.nowIsoUtc(),
        )
        saveProfile(profile)
        return Result.success(profile)
    }

    fun verifyPassword(profileId: String, password: CharArray): Boolean {
        val profile = getProfile(profileId) ?: return false
        return PasswordHasher.verifyPassword(password, profile.password)
    }

    fun updateProfilePhoto(context: Context, profileId: String, photoUri: Uri): Result<StudentProfile> {
        val current = getProfile(profileId)
            ?: return Result.failure(IllegalStateException("Profile not found."))
        val copyResult = store.copyProfilePhoto(context, profileId, photoUri)
        if (copyResult.isFailure) {
            return Result.failure(copyResult.exceptionOrNull() ?: IllegalStateException("Failed to copy photo."))
        }
        val updated = current.copy(photoPath = copyResult.getOrNull())
        saveProfile(updated)
        return Result.success(updated)
    }

    fun updateProfileName(profileId: String, newName: String): Result<StudentProfile> {
        val clean = newName.trim()
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Name cannot be blank."))
        val current = getProfile(profileId)
            ?: return Result.failure(IllegalStateException("Profile not found."))
        val updated = current.copy(name = clean)
        saveProfile(updated)
        return Result.success(updated)
    }

    fun changePassword(profileId: String, currentPassword: CharArray, newPassword: CharArray): Result<StudentProfile> {
        if (newPassword.isEmpty()) return Result.failure(IllegalArgumentException("New password cannot be blank."))
        val profile = getProfile(profileId)
            ?: return Result.failure(IllegalStateException("Profile not found."))
        if (!PasswordHasher.verifyPassword(currentPassword, profile.password)) {
            return Result.failure(IllegalArgumentException("Current password is incorrect."))
        }
        val updated = profile.copy(password = PasswordHasher.hashPassword(newPassword))
        saveProfile(updated)
        return Result.success(updated)
    }

    fun deleteProfile(profileId: String): Boolean {
        return try {
            val dir = store.profileDir(profileId)
            store.deleteDirectoryRecursively(dir)
        } catch (_: Exception) {
            false
        }
    }

    fun resolvePhotoFile(profile: StudentProfile): File? {
        val file = store.resolveProfileRelativeFile(profile.profileId, profile.photoPath)
        return if (file != null && file.exists() && file.isFile) file else null
    }

    fun saveProfile(profile: StudentProfile) {
        store.ensureProfileStructure(profile.profileId)
        store.writeJsonAtomically(store.profileFile(profile.profileId), toJson(profile))
    }

    private fun readProfileFromFile(file: File): StudentProfile? {
        val obj = store.readJsonObjectOrNull(file) ?: return null
        val profileId = obj.stringOrNull("profileId") ?: return null
        val name = obj.stringOrNull("name") ?: return null
        val pwObj = obj.objOrNull("password") ?: return null
        val algorithm = pwObj.stringOrNull("algorithm") ?: return null
        val saltBase64 = pwObj.stringOrNull("saltBase64") ?: return null
        val hashBase64 = pwObj.stringOrNull("hashBase64") ?: return null
        val iterations = pwObj.intOrNull("iterations") ?: return null
        val createdAt = obj.stringOrNull("createdAt") ?: ""
        return StudentProfile(
            formatVersion = obj.intOrNull("formatVersion") ?: 1,
            profileId = profileId,
            name = name,
            photoPath = obj.stringOrNull("photoPath"),
            password = DerivedPasswordHash(algorithm, saltBase64, hashBase64, iterations),
            createdAt = createdAt,
        )
    }

    fun toJson(profile: StudentProfile): JsonValue.Obj = StudyJson.objOf(
        "formatVersion" to StudyJson.num(profile.formatVersion),
        "profileId" to StudyJson.str(profile.profileId),
        "name" to StudyJson.str(profile.name),
        "photoPath" to StudyJson.str(profile.photoPath),
        "password" to StudyJson.objOf(
            "algorithm" to StudyJson.str(profile.password.algorithm),
            "saltBase64" to StudyJson.str(profile.password.saltBase64),
            "hashBase64" to StudyJson.str(profile.password.hashBase64),
            "iterations" to StudyJson.num(profile.password.iterations),
        ),
        "createdAt" to StudyJson.str(profile.createdAt),
    )
}
