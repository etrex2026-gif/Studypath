package com.example.data.repository

import com.example.data.validation.PackageCodec
import com.example.domain.model.ContentPackage
import com.example.util.AtomicFileStore
import com.example.util.StudyJson
import java.io.File
import java.util.UUID

class ContentRepository(private val store: AtomicFileStore) {

    fun listPackages(profileId: String): List<ContentPackage> {
        val dir = store.packagesDir(profileId)
        val files = dir.listFiles { f -> f.isFile && f.extension.equals("json", ignoreCase = true) }
            ?: return emptyList()
        return files.mapNotNull { file ->
            try {
                val text = file.readText(Charsets.UTF_8)
                PackageCodec.parseAndValidate(text).contentPackage
            } catch (_: Exception) {
                null
            }
        }.sortedBy { it.title.lowercase() }
    }

    fun getPackage(profileId: String, packageId: String): ContentPackage? {
        return try {
            val file = store.packageFile(profileId, packageId)
            if (!file.exists()) return null
            PackageCodec.parseAndValidate(file.readText(Charsets.UTF_8)).contentPackage
        } catch (_: Exception) {
            null
        }
    }

    fun packageExists(profileId: String, packageId: String): Boolean {
        return try {
            store.packageFile(profileId, packageId).exists()
        } catch (_: Exception) {
            false
        }
    }

    fun savePackage(profileId: String, pkg: ContentPackage): ContentPackage {
        store.ensureProfileStructure(profileId)
        val file = store.packageFile(profileId, pkg.packageId)
        store.writeJsonAtomically(file, PackageCodec.toJson(pkg))
        return pkg
    }

    fun saveAsNewPackage(profileId: String, pkg: ContentPackage): ContentPackage {
        val suffix = UUID.randomUUID().toString().replace("-", "").take(6)
        var newId = "${pkg.packageId}-$suffix"
        while (packageExists(profileId, newId)) {
            newId = "${pkg.packageId}-${UUID.randomUUID().toString().replace("-", "").take(6)}"
        }
        val copy = pkg.copy(packageId = newId)
        return savePackage(profileId, copy)
    }

    /**
     * Replaces an existing package safely: keeps a timestamped copy in backups if needed,
     * validates the new JSON atomically before replacing.
     */
    fun replacePackage(profileId: String, pkg: ContentPackage): ContentPackage {
        store.ensureProfileStructure(profileId)
        val existingFile = store.packageFile(profileId, pkg.packageId)
        if (existingFile.exists()) {
            val backupDir = File(store.backupsDir(), "replaced_packages")
            backupDir.mkdirs()
            val snapshot = File(backupDir, "${pkg.packageId}_${System.currentTimeMillis()}.json")
            existingFile.copyTo(snapshot, overwrite = true)
        }
        return savePackage(profileId, pkg)
    }

    fun exportPackageJson(pkg: ContentPackage): String {
        return StudyJson.stringify(PackageCodec.toJson(pkg), pretty = true)
    }

    fun deletePackage(profileId: String, packageId: String): Boolean {
        return try {
            val file = store.packageFile(profileId, packageId)
            !file.exists() || file.delete()
        } catch (_: Exception) {
            false
        }
    }
}
