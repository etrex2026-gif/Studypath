package com.example.domain.model

import com.example.ui.theme.ThemePreference
import com.example.util.DerivedPasswordHash

enum class AppLanguage(val displayName: String, val bcp47: String) {
    ENGLISH("English", "en");

    companion object {
        fun fromString(value: String?): AppLanguage =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: ENGLISH
    }
}

data class AppSettings(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val defaultReminderMinutes: Int = 10,
    val notificationsEnabled: Boolean = true,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val speechVolume: Float = 1.0f,
    val selectedVoiceName: String? = null,
    val lastSelectedProfileId: String? = null,
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}

data class StudentProfile(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val profileId: String,
    val name: String,
    val photoPath: String? = null,
    val password: DerivedPasswordHash,
    val createdAt: String,
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}

enum class LearningMode(val label: String, val shortLabel: String) {
    NOTES_QUIZ("Notes & Questions", "Notes"),
    READING("Reading Training", "Reading"),
    SPELLING("Spelling Training", "Spelling"),
    VIDEO("Video Learning", "Video");

    companion object {
        fun fromString(value: String?): LearningMode? =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
    }
}

enum class SubjectColorTag(val label: String, val hex: Long) {
    BLUE("Ocean Blue", 0xFF2563EB),
    INDIGO("Deep Indigo", 0xFF4F46E5),
    TEAL("Coastal Teal", 0xFF0D9488),
    EMERALD("Forest Green", 0xFF059669),
    AMBER("Warm Amber", 0xFFD97706),
    ROSE("Crimson Rose", 0xFFE11D48),
    PURPLE("Royal Violet", 0xFF7C3AED),
    SLATE("Slate Navy", 0xFF475569);

    companion object {
        fun fromString(value: String?): SubjectColorTag =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: BLUE
    }
}

data class Subject(
    val subjectId: String,
    val name: String,
    val colorTag: SubjectColorTag = SubjectColorTag.BLUE,
    val archived: Boolean = false,
)

data class SubjectsFile(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val subjects: List<Subject> = emptyList(),
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}
