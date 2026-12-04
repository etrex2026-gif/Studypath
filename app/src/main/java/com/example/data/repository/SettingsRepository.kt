package com.example.data.repository

import com.example.domain.model.AppLanguage
import com.example.domain.model.AppSettings
import com.example.ui.theme.ThemePreference
import com.example.util.AtomicFileStore
import com.example.util.JsonValue
import com.example.util.StudyJson

class SettingsRepository(private val store: AtomicFileStore) {

    fun loadSettings(): AppSettings {
        val obj = store.readJsonObjectOrNull(store.appSettingsFile()) ?: return AppSettings()
        val version = obj.intOrNull("formatVersion") ?: 1
        // Future migrations can branch on version here
        return AppSettings(
            formatVersion = if (version <= AppSettings.CURRENT_FORMAT_VERSION) version else AppSettings.CURRENT_FORMAT_VERSION,
            theme = ThemePreference.fromString(obj.stringOrNull("theme")),
            language = AppLanguage.fromString(obj.stringOrNull("language")),
            defaultReminderMinutes = (obj.intOrNull("defaultReminderMinutes") ?: 10).coerceIn(0, 120),
            notificationsEnabled = obj.boolOrNull("notificationsEnabled") ?: true,
            speechRate = (obj.doubleOrNull("speechRate")?.toFloat() ?: 1.0f).coerceIn(0.5f, 2.0f),
            speechPitch = (obj.doubleOrNull("speechPitch")?.toFloat() ?: 1.0f).coerceIn(0.5f, 2.0f),
            speechVolume = (obj.doubleOrNull("speechVolume")?.toFloat() ?: 1.0f).coerceIn(0.0f, 1.0f),
            selectedVoiceName = obj.stringOrNull("selectedVoiceName"),
            lastSelectedProfileId = obj.stringOrNull("lastSelectedProfileId"),
        )
    }

    fun saveSettings(settings: AppSettings) {
        val json: JsonValue.Obj = StudyJson.objOf(
            "formatVersion" to StudyJson.num(AppSettings.CURRENT_FORMAT_VERSION),
            "theme" to StudyJson.str(settings.theme.name),
            "language" to StudyJson.str(settings.language.name),
            "defaultReminderMinutes" to StudyJson.num(settings.defaultReminderMinutes),
            "notificationsEnabled" to StudyJson.bool(settings.notificationsEnabled),
            "speechRate" to StudyJson.num(settings.speechRate.toDouble()),
            "speechPitch" to StudyJson.num(settings.speechPitch.toDouble()),
            "speechVolume" to StudyJson.num(settings.speechVolume.toDouble()),
            "selectedVoiceName" to StudyJson.str(settings.selectedVoiceName),
            "lastSelectedProfileId" to StudyJson.str(settings.lastSelectedProfileId),
        )
        store.writeJsonAtomically(store.appSettingsFile(), json)
    }
}
