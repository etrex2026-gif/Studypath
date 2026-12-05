package com.example.media

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TtsVoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOffline: Boolean,
)

enum class TtsPlaybackState {
    IDLE,
    SPEAKING,
    PAUSED,
}

data class TtsUiState(
    val isInitialized: Boolean = false,
    val playbackState: TtsPlaybackState = TtsPlaybackState.IDLE,
    val currentChunkIndex: Int = 0,
    val totalChunks: Int = 0,
    val activeHighlightRange: IntRange? = null,
    val availableOfflineVoices: List<TtsVoiceOption> = emptyList(),
    val selectedVoiceName: String? = null,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val speechVolume: Float = 1.0f,
    val supportsIndependentVolume: Boolean = true,
    val missingVoiceMessage: String? = null,
    val errorMessage: String? = null,
)

/**
 * Offline-only Android TextToSpeech controller with chunked Play/Pause/Resume/Stop/Restart,
 * local installed voice selection, speech rate, pitch, and utterance volume control.
 */
class OfflineTtsController(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var chunks: List<String> = emptyList()
    private var chunkOffsets: List<Int> = emptyList()
    private var activeLocale: Locale = Locale.ENGLISH

    private val _state = MutableStateFlow(TtsUiState())
    val state: StateFlow<TtsUiState> = _state.asStateFlow()

    fun initialize(
        initialRate: Float = 1.0f,
        initialPitch: Float = 1.0f,
        initialVolume: Float = 1.0f,
        preferredVoiceName: String? = null,
    ) {
        if (tts != null) return
        _state.value = _state.value.copy(
            speechRate = initialRate.coerceIn(0.5f, 2.0f),
            speechPitch = initialPitch.coerceIn(0.5f, 2.0f),
            speechVolume = initialVolume.coerceIn(0.0f, 1.0f),
            selectedVoiceName = preferredVoiceName,
        )

        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        val idx = utteranceId?.removePrefix("chunk_")?.toIntOrNull()
                        if (idx != null) {
                            _state.value = _state.value.copy(
                                currentChunkIndex = idx,
                                playbackState = TtsPlaybackState.SPEAKING,
                            )
                        }
                    }

                    override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                        val idx = utteranceId?.removePrefix("chunk_")?.toIntOrNull()
                        if (idx != null && start >= 0 && end > start) {
                            val chunkOffset = chunkOffsets.getOrNull(idx) ?: 0
                            val absStart = chunkOffset + start
                            val absEnd = chunkOffset + end
                            _state.value = _state.value.copy(
                                currentChunkIndex = idx,
                                activeHighlightRange = absStart..absEnd,
                                playbackState = TtsPlaybackState.SPEAKING,
                            )
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        val idx = utteranceId?.removePrefix("chunk_")?.toIntOrNull() ?: return
                        if (idx >= chunks.lastIndex && _state.value.playbackState == TtsPlaybackState.SPEAKING) {
                            _state.value = _state.value.copy(
                                playbackState = TtsPlaybackState.IDLE,
                                currentChunkIndex = 0,
                                activeHighlightRange = null,
                            )
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _state.value = _state.value.copy(
                            playbackState = TtsPlaybackState.IDLE,
                            activeHighlightRange = null,
                            errorMessage = "Offline speech playback encountered an error. Check installed speech voices in Android Settings.",
                        )
                    }
                })

                refreshVoicesAndCheckLanguage(activeLocale)
            } else {
                _state.value = _state.value.copy(
                    isInitialized = false,
                    supportsIndependentVolume = false,
                    missingVoiceMessage = "No offline Text-to-Speech engine is ready on this device. Open Android Speech Settings to install an offline voice.",
                )
            }
        }
    }

    fun setLanguageTag(bcp47Tag: String) {
        activeLocale = Locale.forLanguageTag(bcp47Tag.ifBlank { "en" })
        if (tts != null && _state.value.isInitialized) {
            refreshVoicesAndCheckLanguage(activeLocale)
        }
    }

    private fun refreshVoicesAndCheckLanguage(locale: Locale) {
        val engine = tts ?: return
        val allVoices: Set<Voice> = try {
            engine.voices ?: emptySet()
        } catch (_: Exception) {
            emptySet()
        }

        // Filter strictly to installed offline voices so we never invoke cloud/network TTS
        val offlineVoices = allVoices
            .filter { !it.isNetworkConnectionRequired }
            .sortedBy { "${it.locale.displayName} ${it.name}" }
            .map { v ->
                TtsVoiceOption(
                    name = v.name,
                    displayLabel = "${v.locale.displayLanguage} (${v.locale.country.ifBlank { v.locale.language }}) - ${v.name.takeLast(14)}",
                    localeTag = v.locale.toLanguageTag(),
                    isOffline = true,
                )
            }

        val langAvail = try {
            engine.isLanguageAvailable(locale)
        } catch (_: Exception) {
            TextToSpeech.LANG_MISSING_DATA
        }

        val hasOfflineForLocale = offlineVoices.any {
            Locale.forLanguageTag(it.localeTag).language.equals(locale.language, ignoreCase = true)
        }

        val missingMsg = when {
            langAvail == TextToSpeech.LANG_MISSING_DATA || langAvail == TextToSpeech.LANG_NOT_SUPPORTED -> {
                "Offline voice data for '${locale.displayLanguage}' is not installed on this device. Install an offline voice in Android Text-to-Speech settings."
            }
            offlineVoices.isNotEmpty() && !hasOfflineForLocale -> {
                "No offline voice found for '${locale.displayLanguage}'. Please install an offline voice in Android speech settings."
            }
            else -> null
        }

        val preferred = _state.value.selectedVoiceName
        val chosenVoice = allVoices.firstOrNull { !it.isNetworkConnectionRequired && it.name == preferred }
            ?: allVoices.firstOrNull {
                !it.isNetworkConnectionRequired &&
                    it.locale.language.equals(locale.language, ignoreCase = true)
            }

        if (chosenVoice != null) {
            try {
                engine.voice = chosenVoice
            } catch (_: Exception) {
            }
        } else {
            try {
                engine.language = locale
            } catch (_: Exception) {
            }
        }

        _state.value = _state.value.copy(
            isInitialized = true,
            availableOfflineVoices = offlineVoices,
            selectedVoiceName = chosenVoice?.name ?: _state.value.selectedVoiceName,
            missingVoiceMessage = missingMsg,
            supportsIndependentVolume = true,
        )
    }

    fun selectVoice(voiceName: String) {
        val engine = tts ?: return
        val voice = try {
            engine.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.name == voiceName }
        } catch (_: Exception) {
            null
        }
        if (voice != null) {
            engine.voice = voice
            _state.value = _state.value.copy(
                selectedVoiceName = voice.name,
                missingVoiceMessage = null,
            )
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        _state.value = _state.value.copy(speechRate = clamped)
        tts?.setSpeechRate(clamped)
        if (_state.value.playbackState == TtsPlaybackState.SPEAKING) {
            resume()
        }
    }

    fun setSpeechPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 2.0f)
        _state.value = _state.value.copy(speechPitch = clamped)
        tts?.setPitch(clamped)
        if (_state.value.playbackState == TtsPlaybackState.SPEAKING) {
            resume()
        }
    }

    fun setSpeechVolume(volume: Float) {
        val clamped = volume.coerceIn(0.0f, 1.0f)
        _state.value = _state.value.copy(speechVolume = clamped)
        if (_state.value.playbackState == TtsPlaybackState.SPEAKING) {
            resume()
        }
    }

    fun speakPassage(text: String) {
        chunks = splitIntoSentences(text)
        val offsets = mutableListOf<Int>()
        var currentOffset = 0
        for (chunk in chunks) {
            offsets.add(currentOffset)
            currentOffset += chunk.length + 1
        }
        chunkOffsets = offsets
        _state.value = _state.value.copy(
            currentChunkIndex = 0,
            totalChunks = chunks.size,
            activeHighlightRange = null,
            errorMessage = null,
        )
        speakFromIndex(0)
    }

    fun speakWord(word: String) {
        chunks = listOf(word.trim())
        chunkOffsets = listOf(0)
        _state.value = _state.value.copy(
            currentChunkIndex = 0,
            totalChunks = 1,
            activeHighlightRange = null,
            errorMessage = null,
        )
        speakFromIndex(0)
    }

    fun pause() {
        if (_state.value.playbackState == TtsPlaybackState.SPEAKING) {
            tts?.stop()
            _state.value = _state.value.copy(playbackState = TtsPlaybackState.PAUSED, activeHighlightRange = null)
        }
    }

    fun resume() {
        if (chunks.isEmpty()) return
        val idx = _state.value.currentChunkIndex.coerceIn(0, chunks.lastIndex)
        speakFromIndex(idx)
    }

    fun restart() {
        if (chunks.isEmpty()) return
        speakFromIndex(0)
    }

    fun stop() {
        tts?.stop()
        _state.value = _state.value.copy(
            playbackState = TtsPlaybackState.IDLE,
            currentChunkIndex = 0,
            activeHighlightRange = null,
        )
    }

    fun openAndroidTtsSettings() {
        try {
            val intent = Intent("com.android.settings.TTS_SETTINGS").apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            _state.value = _state.value.copy(
                errorMessage = "Please open Android Settings > Accessibility > Text-to-speech output to install offline voices."
            )
        }
    }

    private fun speakFromIndex(startIndex: Int) {
        val engine = tts
        if (engine == null || !_state.value.isInitialized) {
            _state.value = _state.value.copy(
                errorMessage = "Offline speech engine is not ready yet."
            )
            return
        }
        if (_state.value.missingVoiceMessage != null) {
            _state.value = _state.value.copy(
                errorMessage = _state.value.missingVoiceMessage
            )
            return
        }
        if (chunks.isEmpty()) return

        engine.stop()
        engine.setSpeechRate(_state.value.speechRate)
        engine.setPitch(_state.value.speechPitch)

        _state.value = _state.value.copy(
            playbackState = TtsPlaybackState.SPEAKING,
            currentChunkIndex = startIndex,
            errorMessage = null,
        )

        for (i in startIndex until chunks.size) {
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, _state.value.speechVolume)
                // Force offline-only synthesis when engine honors this feature flag
                putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "false")
            }
            val queueMode = if (i == startIndex) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(chunks[i], queueMode, params, "chunk_$i")
        }
    }

    private fun splitIntoSentences(text: String): List<String> {
        val raw = text.trim()
        if (raw.isEmpty()) return emptyList()
        val parts = raw.split(Regex("(?<=[.!?\\n])\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return parts.ifEmpty { listOf(raw) }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
