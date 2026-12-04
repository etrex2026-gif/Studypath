package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

/**
 * Manages app-private local storage layout under files/app-data/ with atomic writes,
 * size limits, safe path confinement, and offline image copying.
 */
class AtomicFileStore(private val rootDir: File) {

    constructor(context: Context) : this(File(context.filesDir, "app-data"))

    init {
        rootDir.mkdirs()
        profilesDir().mkdirs()
        backupsDir().mkdirs()
    }

    fun appSettingsFile(): File = File(rootDir, "app-settings.json")
    fun profilesDir(): File = File(rootDir, "profiles")
    fun backupsDir(): File = File(rootDir, "backups")

    fun profileDir(profileId: String): File = confinedChild(profilesDir(), sanitizeId(profileId))
    fun profileFile(profileId: String): File = File(profileDir(profileId), "profile.json")
    fun subjectsFile(profileId: String): File = File(profileDir(profileId), "subjects.json")
    fun schedulesFile(profileId: String): File = File(profileDir(profileId), "schedules.json")
    fun progressFile(profileId: String): File = File(profileDir(profileId), "progress.json")
    fun bookmarksFile(profileId: String): File = File(profileDir(profileId), "bookmarks.json")
    fun packagesDir(profileId: String): File = File(profileDir(profileId), "content/packages")
    fun packageFile(profileId: String, packageId: String): File =
        confinedChild(packagesDir(profileId), "${sanitizeId(packageId)}.json")
    fun mediaDir(profileId: String): File = File(profileDir(profileId), "media")

    fun resolveProfileRelativeFile(profileId: String, relativePath: String?): File? {
        if (relativePath.isNullOrBlank()) return null
        val base = profileDir(profileId).canonicalFile
        val target = File(base, relativePath).canonicalFile
        val prefix = base.path + File.separator
        if (!target.path.startsWith(prefix)) return null
        return target
    }

    fun ensureProfileStructure(profileId: String) {
        profileDir(profileId).mkdirs()
        packagesDir(profileId).mkdirs()
        mediaDir(profileId).mkdirs()
    }

    /**
     * Atomic JSON write:
     * 1. Write UTF-8 bytes to a temporary file and fsync.
     * 2. Re-parse the temporary file to verify valid JSON before committing.
     * 3. Back up existing target briefly if present, rename temp -> target, remove backup.
     */
    @Synchronized
    fun writeJsonAtomically(target: File, json: JsonValue) {
        val serialized = StudyJson.stringify(json, pretty = true)
        writeStringAtomically(target, serialized, validateJson = true)
    }

    @Synchronized
    fun writeStringAtomically(target: File, content: String, validateJson: Boolean = false) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp.${UUID.randomUUID()}")
        val bak = File(target.parentFile, "${target.name}.bak")
        try {
            FileOutputStream(tmp).use { fos ->
                fos.write(content.toByteArray(Charsets.UTF_8))
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (_: Exception) {
                    // Some virtual filesystems in unit tests may ignore fd.sync()
                }
            }
            if (validateJson) {
                val readBack = tmp.readText(Charsets.UTF_8)
                StudyJson.parseObject(readBack)
            }
            if (bak.exists()) bak.delete()
            if (target.exists() && !target.renameTo(bak)) {
                target.copyTo(bak, overwrite = true)
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            if (bak.exists()) bak.delete()
        } catch (e: Exception) {
            if (tmp.exists()) tmp.delete()
            if (!target.exists() && bak.exists()) {
                bak.renameTo(target)
            }
            throw e
        }
    }

    fun readJsonObjectOrNull(file: File): JsonValue.Obj? {
        if (!file.exists() || !file.isFile) return null
        return try {
            val text = file.readText(Charsets.UTF_8)
            StudyJson.parseObject(text)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse JSON file ${file.name}: ${e.message}")
            null
        }
    }

    fun readBoundedUtf8FromUri(context: Context, uri: Uri, maxBytes: Long = MAX_IMPORT_BYTES): Result<String> {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                readBoundedUtf8(stream, maxBytes)
            } ?: Result.failure(IllegalStateException("Unable to open the selected file."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun readBoundedUtf8(stream: InputStream, maxBytes: Long = MAX_IMPORT_BYTES): Result<String> {
        return try {
            val buffer = ByteArray(8192)
            val out = ByteArrayOutputStream()
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    return Result.failure(
                        IllegalArgumentException("File exceeds maximum allowed size of ${maxBytes / (1024 * 1024)} MB.")
                    )
                }
                out.write(buffer, 0, read)
            }
            val bytes = out.toByteArray()
            val text = bytes.toString(Charsets.UTF_8)
            if (text.contains('\uFFFD')) {
                return Result.failure(IllegalArgumentException("File is not valid UTF-8 text."))
            }
            Result.success(text)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Copies a picked photo from SAF / Photo Picker URI into app-private profile media/profile-photo.jpg,
     * applying EXIF rotation and downsampling to keep profile avatars crisp and lightweight.
     */
    fun copyProfilePhoto(context: Context, profileId: String, sourceUri: Uri): Result<String> {
        return try {
            ensureProfileStructure(profileId)
            val dest = File(mediaDir(profileId), PROFILE_PHOTO_FILENAME)
            val rawBytes = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val r = input.read(buf)
                    if (r == -1) break
                    total += r
                    if (total > MAX_PHOTO_BYTES) {
                        return Result.failure(IllegalArgumentException("Photo exceeds 15 MB limit."))
                    }
                    out.write(buf, 0, r)
                }
                out.toByteArray()
            } ?: return Result.failure(IllegalStateException("Could not open selected image."))

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return Result.failure(IllegalArgumentException("Selected file is not a valid image."))
            }

            var sample = 1
            while (bounds.outWidth / sample > 768 || bounds.outHeight / sample > 768) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return Result.failure(IllegalArgumentException("Unable to decode selected image."))

            val oriented = applyExifOrientation(rawBytes, decoded)
            val tmp = File(dest.parentFile, "${dest.name}.tmp")
            FileOutputStream(tmp).use { fos ->
                oriented.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                fos.flush()
            }
            if (oriented !== decoded) decoded.recycle()
            oriented.recycle()

            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            Result.success("media/$PROFILE_PHOTO_FILENAME")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteDirectoryRecursively(dir: File): Boolean {
        if (!dir.exists()) return true
        return dir.deleteRecursively()
    }

    private fun applyExifOrientation(rawBytes: ByteArray, bitmap: Bitmap): Bitmap {
        val orientation = try {
            ExifInterface(rawBytes.inputStream()).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun confinedChild(parent: File, safeName: String): File {
        val canonicalParent = parent.canonicalFile
        val target = File(canonicalParent, safeName).canonicalFile
        require(target.path.startsWith(canonicalParent.path + File.separator)) {
            "Unsafe path traversal attempt"
        }
        return target
    }

    fun sanitizeId(id: String): String {
        val clean = id.trim()
        require(clean.isNotEmpty() && !clean.contains("..") && !clean.contains('/') && !clean.contains('\\')) {
            "Invalid identifier: $id"
        }
        return clean
    }

    companion object {
        private const val TAG = "AtomicFileStore"
        const val PROFILE_PHOTO_FILENAME = "profile-photo.jpg"
        const val MAX_IMPORT_BYTES = 10L * 1024 * 1024 // 10 MB
        const val MAX_BACKUP_BYTES = 25L * 1024 * 1024 // 25 MB
        const val MAX_PHOTO_BYTES = 15L * 1024 * 1024 // 15 MB
    }
}
