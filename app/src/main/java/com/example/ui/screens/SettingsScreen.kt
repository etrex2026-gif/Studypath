package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppSettings
import com.example.media.OfflineTtsController
import com.example.notifications.ReminderScheduleStatus
import com.example.ui.StudyPathUiState
import com.example.ui.components.ProfileAvatar
import com.example.ui.theme.ThemePreference
import java.io.File

@Composable
fun SettingsScreen(
    state: StudyPathUiState,
    profilePhotoFile: File?,
    ttsController: OfflineTtsController,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onUpdatePhoto: (android.net.Uri) -> Unit,
    onRenameProfile: (String) -> Unit,
    onChangePassword: (current: String, newPw: String, confirm: String, onDone: (String?) -> Unit) -> Unit,
    onSwitchProfile: () -> Unit,
    onDeleteProfile: (String) -> Unit,
    onExportBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
) {
    val context = LocalContext.current
    val profile = state.activeProfile ?: return
    val ttsState by ttsController.state.collectAsState()

    var showRenameDialog by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showVoiceDialog by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onUpdatePhoto(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )

        // Profile Management Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Student Profile (Local Lock)", style = MaterialTheme.typography.titleMedium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ProfileAvatar(name = profile.name, photoFile = profilePhotoFile, size = 54.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(profile.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Offline profile • Stored in app-private storage",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Photo") }
                    OutlinedButton(
                        onClick = { showRenameDialog = true },
                        modifier = Modifier.weight(1f),
                    ) { Text("Rename") }
                    OutlinedButton(
                        onClick = { showChangePasswordDialog = true },
                        modifier = Modifier.weight(1f),
                    ) { Text("Password") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = onSwitchProfile,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_switch_profile_button"),
                    ) {
                        Icon(Icons.Default.SwitchAccount, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Lock & Switch")
                    }
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Delete Profile")
                    }
                }
            }
        }

        // Theme & Language Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Appearance & Language", style = MaterialTheme.typography.titleMedium)
                Text("Theme", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreference.entries.forEach { pref ->
                        FilterChip(
                            selected = state.settings.theme == pref,
                            onClick = { onUpdateSettings { it.copy(theme = pref) } },
                            label = { Text(pref.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                Text("Interface Language", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = state.settings.language == lang,
                            onClick = { onUpdateSettings { it.copy(language = lang) } },
                            label = { Text(lang.displayName) },
                        )
                    }
                }
                Text(
                    "UI strings are structured for future Amharic localization. Amharic / Ethiopic lesson content renders directly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Local Reminders Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                    Text("Offline Study Reminders", style = MaterialTheme.typography.titleMedium)
                    Switch(
                        checked = state.settings.notificationsEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(notificationsEnabled = enabled) }
                        },
                    )
                }

                val statusText = when (val st = state.reminderStatus) {
                    is ReminderScheduleStatus.Scheduled ->
                        "Active: ${st.upcomingCount} upcoming reminder(s) scheduled offline."
                    ReminderScheduleStatus.DisabledInAppSettings ->
                        "Reminders are turned off in StudyPath settings."
                    ReminderScheduleStatus.PermissionDenied ->
                        "Notification permission has not been granted yet."
                    ReminderScheduleStatus.OsNotificationsBlocked ->
                        "Notifications are disabled in Android System Settings."
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.reminderStatus is ReminderScheduleStatus.Scheduled) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )

                if (state.reminderStatus is ReminderScheduleStatus.PermissionDenied) {
                    Button(onClick = onRequestNotificationPermission) {
                        Text("Allow Notification Permission")
                    }
                } else if (state.reminderStatus is ReminderScheduleStatus.OsNotificationsBlocked) {
                    OutlinedButton(onClick = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        context.startActivity(intent)
                    }) {
                        Text("Open Android Notification Settings")
                    }
                }

                Text("Default Reminder Lead Time", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 5, 10, 15, 30).forEach { mins ->
                        FilterChip(
                            selected = state.settings.defaultReminderMinutes == mins,
                            onClick = { onUpdateSettings { it.copy(defaultReminderMinutes = mins) } },
                            label = { Text(if (mins == 0) "At start" else "${mins}m") },
                        )
                    }
                }
            }
        }

        // Offline Text-to-Speech Defaults Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Offline Speech (Text-to-Speech)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Speed: ${String.format("%.2fx", state.settings.speechRate)}",
                    style = MaterialTheme.typography.labelSmall,
                )
                Slider(
                    value = state.settings.speechRate,
                    onValueChange = { v -> onUpdateSettings { it.copy(speechRate = v) } },
                    valueRange = 0.5f..2.0f,
                )
                Text(
                    "Pitch: ${String.format("%.2f", state.settings.speechPitch)}",
                    style = MaterialTheme.typography.labelSmall,
                )
                Slider(
                    value = state.settings.speechPitch,
                    onValueChange = { v -> onUpdateSettings { it.copy(speechPitch = v) } },
                    valueRange = 0.5f..2.0f,
                )
                Text(
                    "Utterance Volume: ${(state.settings.speechVolume * 100).toInt()}% (device media volume also applies)",
                    style = MaterialTheme.typography.labelSmall,
                )
                Slider(
                    value = state.settings.speechVolume,
                    onValueChange = { v -> onUpdateSettings { it.copy(speechVolume = v) } },
                    valueRange = 0.0f..1.0f,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showVoiceDialog = true }) { Text("Select Voice") }
                    OutlinedButton(onClick = { ttsController.speakWord("StudyPath offline voice ready") }) {
                        Text("Test Voice")
                    }
                    TextButton(onClick = { ttsController.openAndroidTtsSettings() }) {
                        Text("TTS Settings")
                    }
                }
            }
        }

        // Backup & Restore Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Offline Backup & Restore", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Export your complete profile (subjects, schedules, packages, progress, bookmarks, and photo) as a portable JSON file to move manually to another device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onExportBackupClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_backup_button"),
                    ) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Backup")
                    }
                    OutlinedButton(
                        onClick = onRestoreBackupClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("restore_backup_button"),
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restore")
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(profile.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Student Profile") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Student Name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameProfile(newName)
                        showRenameDialog = false
                    },
                    enabled = newName.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } },
        )
    }

    if (showChangePasswordDialog) {
        var cur by remember { mutableStateOf("") }
        var nw by remember { mutableStateOf("") }
        var conf by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showChangePasswordDialog = false },
            title = { Text("Change Local Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cur,
                        onValueChange = { cur = it },
                        label = { Text("Current Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = nw,
                        onValueChange = { nw = it },
                        label = { Text("New Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = conf,
                        onValueChange = { conf = it },
                        label = { Text("Confirm New Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                    )
                    if (err != null) {
                        Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onChangePassword(cur, nw, conf) { errorMsg ->
                        if (errorMsg == null) showChangePasswordDialog = false else err = errorMsg
                    }
                }) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { showChangePasswordDialog = false }) { Text("Cancel") } },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete '${profile.name}'?") },
            text = {
                Text("This permanently deletes this student's local subjects, schedules, packages, bookmarks, and progress from this device.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteProfile(profile.profileId)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete Permanently") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } },
        )
    }

    if (showVoiceDialog) {
        AlertDialog(
            onDismissRequest = { showVoiceDialog = false },
            title = { Text("Select Offline Voice") },
            text = {
                if (ttsState.availableOfflineVoices.isEmpty()) {
                    Text("No offline voices installed yet. Open Android Speech Settings to install an offline voice.")
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        ttsState.availableOfflineVoices.forEach { v ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = state.settings.selectedVoiceName == v.name,
                                    onClick = {
                                        onUpdateSettings { it.copy(selectedVoiceName = v.name) }
                                        showVoiceDialog = false
                                    },
                                )
                                Text(v.displayLabel, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showVoiceDialog = false }) { Text("Close") } },
        )
    }
}
