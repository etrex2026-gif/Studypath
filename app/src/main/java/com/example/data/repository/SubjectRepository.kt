package com.example.data.repository

import com.example.domain.model.Subject
import com.example.domain.model.SubjectColorTag
import com.example.domain.model.SubjectsFile
import com.example.util.AtomicFileStore
import com.example.util.JsonValue
import com.example.util.StudyJson
import java.util.UUID

class SubjectRepository(private val store: AtomicFileStore) {

    fun loadSubjects(profileId: String): List<Subject> {
        val obj = store.readJsonObjectOrNull(store.subjectsFile(profileId)) ?: return emptyList()
        val arr = obj.arrOrNull("subjects") ?: return emptyList()
        return arr.items.mapNotNull { item ->
            val sObj = item as? JsonValue.Obj ?: return@mapNotNull null
            val id = sObj.stringOrNull("subjectId") ?: return@mapNotNull null
            val name = sObj.stringOrNull("name") ?: return@mapNotNull null
            val color = SubjectColorTag.fromString(sObj.stringOrNull("colorTag"))
            val archived = sObj.boolOrNull("archived") ?: false
            Subject(id, name, color, archived)
        }
    }

    fun saveSubjects(profileId: String, subjects: List<Subject>) {
        store.ensureProfileStructure(profileId)
        val json = toJson(SubjectsFile(SubjectsFile.CURRENT_FORMAT_VERSION, subjects))
        store.writeJsonAtomically(store.subjectsFile(profileId), json)
    }

    fun createSubject(profileId: String, name: String, colorTag: SubjectColorTag): Result<Subject> {
        val clean = name.trim()
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Subject name cannot be blank."))
        val existing = loadSubjects(profileId)
        if (existing.any { it.name.equals(clean, ignoreCase = true) && !it.archived }) {
            return Result.failure(IllegalArgumentException("An active subject named '$clean' already exists."))
        }
        val subject = Subject(
            subjectId = "subject_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            name = clean,
            colorTag = colorTag,
            archived = false,
        )
        saveSubjects(profileId, existing + subject)
        return Result.success(subject)
    }

    fun updateSubject(profileId: String, subjectId: String, newName: String, colorTag: SubjectColorTag): Result<Subject> {
        val clean = newName.trim()
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Subject name cannot be blank."))
        val existing = loadSubjects(profileId)
        val target = existing.firstOrNull { it.subjectId == subjectId }
            ?: return Result.failure(IllegalStateException("Subject not found."))
        val updated = target.copy(name = clean, colorTag = colorTag)
        saveSubjects(profileId, existing.map { if (it.subjectId == subjectId) updated else it })
        return Result.success(updated)
    }

    fun setArchived(profileId: String, subjectId: String, archived: Boolean): List<Subject> {
        val updated = loadSubjects(profileId).map {
            if (it.subjectId == subjectId) it.copy(archived = archived) else it
        }
        saveSubjects(profileId, updated)
        return updated
    }

    fun deleteSubject(profileId: String, subjectId: String): List<Subject> {
        val updated = loadSubjects(profileId).filterNot { it.subjectId == subjectId }
        saveSubjects(profileId, updated)
        return updated
    }

    fun toJson(file: SubjectsFile): JsonValue.Obj = StudyJson.objOf(
        "formatVersion" to StudyJson.num(file.formatVersion),
        "subjects" to StudyJson.arr(file.subjects.map { s ->
            StudyJson.objOf(
                "subjectId" to StudyJson.str(s.subjectId),
                "name" to StudyJson.str(s.name),
                "colorTag" to StudyJson.str(s.colorTag.name),
                "archived" to StudyJson.bool(s.archived),
            )
        }),
    )
}
