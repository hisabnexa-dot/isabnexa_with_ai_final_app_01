package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.core.ai.GeminiCloudTtsHelper
import com.example.core.ai.PcmVoiceRecorder
import com.example.core.ai.VoiceGender
import com.example.core.ai.VoicePendingDraft
import com.example.core.ai.VoiceSpeechUtils
import com.example.core.config.SavedVoiceQuestion
import com.example.core.util.CurrencyFormatter
import com.example.ui.theme.*
import com.example.ui.viewmodel.VoiceAssistantState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun VoiceAssistantSideButton(
    languageCode: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = if (languageCode == "bn") "ভয়েস অ্যাসিস্ট্যান্ট" else "Voice Assistant"
    Surface(
        onClick = onClick,
        shape = CircleShape,
        shadowElevation = 8.dp,
        border = BorderStroke(1.6.dp, SkyBlue.copy(alpha = 0.9f)),
        color = DeepNavy,
        modifier = modifier
            .size(56.dp)
            .testTag("voice_assistant_fab")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(DeepNavy, PrimaryBlue))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = label,
                tint = SkyBlue,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
fun VoiceAssistantBottomPopup(
    visible: Boolean,
    voiceState: VoiceAssistantState,
    languageCode: String,
    voiceGender: String = "female",
    isGreatSalesMood: Boolean = false,
    savedQuestions: List<SavedVoiceQuestion> = emptyList(),
    onSelectVoiceGender: (String) -> Unit = {},
    onSendText: (text: String, speakFn: (String, () -> Unit) -> Unit, prefetchFn: (String) -> Unit) -> Unit,
    onTranscribeLiveSnippet: suspend (ByteArray) -> String = { "" },
    onSendAudio: (bytes: ByteArray, mimeType: String, initialTranscript: String, speakFn: (String, () -> Unit) -> Unit, prefetchFn: (String) -> Unit) -> Unit,
    onClearChat: () -> Unit,
    onDismissError: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val isBn = languageCode == "bn"
    val activeVoiceGender = VoiceGender.fromKey(voiceGender)

    var isRecording by remember { mutableStateOf(false) }
    var isDisposed by remember { mutableStateOf(false) }
    var micAmplitude by remember { mutableFloatStateOf(0f) }
    var recordElapsedSec by remember { mutableIntStateOf(0) }
    var liveUserTranscript by remember { mutableStateOf("") }
    var pendingSendingTranscript by remember { mutableStateOf("") }
    var accumulatedSpeechText by remember { mutableStateOf("") }
    var currentSegmentPartial by remember { mutableStateOf("") }
    var speechTurnFinalized by remember { mutableStateOf(true) }
    var speechUnavailableForSession by remember { mutableStateOf(false) }
    var usingPcmFallbackThisTurn by remember { mutableStateOf(false) }
    var activeSpeechLocaleTag by remember(languageCode) {
        mutableStateOf(if (languageCode == "bn") "bn-BD" else "en-US")
    }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var pendingSpeechTimeoutJob by remember { mutableStateOf<Job?>(null) }
    var ttsMuted by remember { mutableStateOf(false) }
    var showVoiceSettings by remember { mutableStateOf(false) }
    var micNotice by remember { mutableStateOf<String?>(null) }

    val pcmRecorder = remember { PcmVoiceRecorder() }
    val cloudTts = remember { GeminiCloudTtsHelper() }

    // Text-to-Speech lifecycle: tracks whether device natively supports Bengali TTS + male/female tuning
    var ttsReady by remember { mutableStateOf(false) }

    val currentIsBn by rememberUpdatedState(isBn)
    val currentTtsReady by rememberUpdatedState(ttsReady)
    val currentTtsMuted by rememberUpdatedState(ttsMuted)
    val currentVoiceGender by rememberUpdatedState(activeVoiceGender)
    val currentSalesMood by rememberUpdatedState(isGreatSalesMood)

    var speechRequestEpoch by remember { mutableIntStateOf(0) }
    var activeSpeakJob by remember { mutableStateOf<Job?>(null) }
    var isPreparingAudio by remember { mutableStateOf(false) }
    var isAssistantSpeaking by remember { mutableStateOf(false) }

    fun applyDeviceTtsVoice(ttsInstance: TextToSpeech?, langIsBn: Boolean, gender: VoiceGender): Boolean {
        if (ttsInstance == null) return false
        return runCatching {
            val targetLocale = if (langIsBn) {
                listOf(
                    Locale.forLanguageTag("bn-BD"),
                    Locale.forLanguageTag("bn-IN"),
                    Locale.forLanguageTag("bn")
                ).firstOrNull {
                    ttsInstance.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE
                } ?: Locale.forLanguageTag("bn-BD")
            } else {
                Locale.US
            }
            val langStatus = ttsInstance.setLanguage(targetLocale)
            val langPrefix = if (langIsBn) "bn" else "en"
            val allLangVoices = ttsInstance.voices.orEmpty().filter { v ->
                v.locale.language.equals(langPrefix, ignoreCase = true)
            }
            val chosenName = GeminiCloudTtsHelper.selectDeviceTtsVoiceName(
                voices = allLangVoices.map { it.name to it.isNetworkConnectionRequired },
                gender = gender
            )
            val matchedVoice = chosenName?.let { target ->
                allLangVoices.firstOrNull { it.name == target }
            }
            if (matchedVoice != null) {
                ttsInstance.voice = matchedVoice
                ttsInstance.setPitch(if (gender == VoiceGender.MALE) 0.86f else 1.10f)
                ttsInstance.setSpeechRate(if (gender == VoiceGender.MALE) 1.02f else 1.03f)
                true
            } else if (
                langStatus >= TextToSpeech.LANG_AVAILABLE ||
                allLangVoices.isNotEmpty() ||
                (!langIsBn && ttsInstance.isLanguageAvailable(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE)
            ) {
                ttsInstance.setPitch(if (gender == VoiceGender.MALE) 0.84f else 1.12f)
                ttsInstance.setSpeechRate(1.02f)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    SideEffect {
        cloudTts.setActiveGender(activeVoiceGender)
    }

    LaunchedEffect(visible, activeVoiceGender) {
        if (visible) {
            cloudTts.setActiveGender(activeVoiceGender)
            withContext(Dispatchers.IO) {
                runCatching { cloudTts.prewarm(activeVoiceGender) }
            }
        }
    }

    val tts = remember(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                runCatching {
                    instance?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    instance?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mainHandler.post { if (!isDisposed) isAssistantSpeaking = true }
                        }
                        override fun onDone(utteranceId: String?) {
                            mainHandler.post { if (!isDisposed) isAssistantSpeaking = false }
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post { if (!isDisposed) isAssistantSpeaking = false }
                        }
                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.post { if (!isDisposed) isAssistantSpeaking = false }
                        }
                    })
                }
                applyDeviceTtsVoice(instance, currentIsBn, currentVoiceGender)
                ttsReady = true
            }
        }
        instance
    }

    LaunchedEffect(languageCode, voiceGender, ttsReady) {
        if (ttsReady) {
            applyDeviceTtsVoice(tts, isBn, activeVoiceGender)
        }
    }

    val prefetchSpeech: (String) -> Unit = remember {
        { text ->
            if (!currentTtsMuted && text.isNotBlank() && !isDisposed) {
                val genderSnap = currentVoiceGender
                val moodSnap = currentSalesMood
                scope.launch(Dispatchers.IO) {
                    runCatching { cloudTts.prefetchAudio(text, genderSnap, moodSnap) }
                }
            }
        }
    }

    val speakOutWithSync: (String, () -> Unit) -> Unit = remember {
        { text, onReadyToReveal ->
            if (currentTtsMuted || text.isBlank() || isDisposed) {
                isAssistantSpeaking = false
                onReadyToReveal()
            } else {
                val clean = GeminiCloudTtsHelper.normalizeTextForSpeech(text)
                if (clean.isBlank()) {
                    isAssistantSpeaking = false
                    onReadyToReveal()
                } else {
                    val genderSnap = currentVoiceGender
                    val moodSnap = currentSalesMood
                    val reqEpoch = ++speechRequestEpoch
                    activeSpeakJob?.cancel()
                    micNotice = null
                    activeSpeakJob = scope.launch {
                        var notified = false
                        fun notifyOnce() {
                            if (!notified) {
                                notified = true
                                onReadyToReveal()
                            }
                        }
                        val revealWatchdog = launch {
                            delay(1_400L)
                            notifyOnce()
                        }
                        try {
                            runCatching { tts.stop() }
                            val cloudPlayed = cloudTts.speakText(
                                context = context,
                                text = clean,
                                voiceGender = genderSnap,
                                isGreatSalesMood = moodSnap,
                                onAudioStarted = {
                                    mainHandler.post {
                                        if (!isDisposed && reqEpoch == speechRequestEpoch) {
                                            isAssistantSpeaking = true
                                        }
                                        notifyOnce()
                                    }
                                },
                                onCompleted = {
                                    mainHandler.post {
                                        if (!isDisposed && reqEpoch == speechRequestEpoch) {
                                            isAssistantSpeaking = false
                                        }
                                    }
                                }
                            )
                            val stillCurrent = reqEpoch == speechRequestEpoch &&
                                !isDisposed &&
                                !currentTtsMuted &&
                                !isRecording &&
                                currentVoiceGender == genderSnap
                            if (cloudPlayed) {
                                notifyOnce()
                                if (stillCurrent) micNotice = null
                            } else if (stillCurrent) {
                                var waitedMs = 0
                                while (!currentTtsReady && waitedMs < 450 && reqEpoch == speechRequestEpoch && !isDisposed) {
                                    delay(50L)
                                    waitedMs += 50
                                }
                                val stillAfterWait = reqEpoch == speechRequestEpoch &&
                                    !isDisposed &&
                                    !currentTtsMuted &&
                                    !isRecording &&
                                    currentVoiceGender == genderSnap
                                if (stillAfterWait) {
                                    val voiceReady = currentTtsReady && applyDeviceTtsVoice(tts, currentIsBn, genderSnap)
                                    val speakStatus = if (voiceReady) {
                                        runCatching {
                                            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "hn_tts_${reqEpoch}_${System.currentTimeMillis()}")
                                        }.getOrDefault(TextToSpeech.ERROR)
                                    } else {
                                        TextToSpeech.ERROR
                                    }
                                    if (speakStatus == TextToSpeech.SUCCESS) {
                                        isAssistantSpeaking = true
                                        micNotice = null
                                    } else {
                                        isAssistantSpeaking = false
                                        micNotice = if (currentIsBn) {
                                            "ডিভাইসে বাংলা ভয়েস প্যাক সক্রিয় নেই। অনলাইন ভয়েস শুনতে স্পিকার আইকনে ট্যাপ করুন।"
                                        } else {
                                            "Device voice unavailable. Tap the speaker icon to retry voice."
                                        }
                                    }
                                } else if (reqEpoch == speechRequestEpoch) {
                                    isAssistantSpeaking = false
                                }
                                notifyOnce()
                            } else {
                                if (reqEpoch == speechRequestEpoch) {
                                    isAssistantSpeaking = false
                                }
                                notifyOnce()
                            }
                        } finally {
                            revealWatchdog.cancel()
                            notifyOnce()
                        }
                    }
                }
            }
        }
    }

    val speakOut: (String) -> Unit = remember {
        { text -> speakOutWithSync(text) {} }
    }

    fun stopAllAudioOutput() {
        speechRequestEpoch++
        isAssistantSpeaking = false
        activeSpeakJob?.cancel()
        activeSpeakJob = null
        runCatching { tts.stop() }
        cloudTts.stopPlayback(context)
    }

    fun destroySpeechRecognizer() {
        val sr = speechRecognizer
        speechRecognizer = null
        if (sr != null) {
            runCatching { sr.cancel() }
            runCatching { sr.destroy() }
        }
    }

    fun buildSpeechIntent(localeTag: String): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 15_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 15_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 30_000L)
        }

    fun finalizeSpeechTurnAndSend(finalTranscript: String) {
        pendingSpeechTimeoutJob?.cancel()
        pendingSpeechTimeoutJob = null
        speechTurnFinalized = true
        isRecording = false
        isPreparingAudio = false
        micAmplitude = 0f
        val clean = finalTranscript.trim()
        liveUserTranscript = ""
        pendingSendingTranscript = ""
        accumulatedSpeechText = ""
        currentSegmentPartial = ""
        if (isDisposed) return
        if (clean.isBlank()) {
            micNotice = if (currentIsBn)
                "কোনো কথা শনাক্ত হয়নি। বাটন চেপে ধরে স্পষ্ট করে বলুন।"
            else
                "No speech detected. Hold the mic button and speak clearly."
            return
        }
        onSendText(clean, speakOutWithSync, prefetchSpeech)
    }

    fun startPcmFallbackWhileHolding(): Boolean {
        destroySpeechRecognizer()
        val ok = pcmRecorder.start()
        if (!ok) {
            isRecording = false
            isPreparingAudio = false
            speechTurnFinalized = true
            micNotice = if (currentIsBn)
                "মাইক্রোফোন চালু করা যায়নি। মাইক্রোফোন সেটিংস দেখুন।"
            else
                "Could not start microphone. Please check microphone permissions."
            return false
        }
        usingPcmFallbackThisTurn = true
        speechTurnFinalized = true
        return true
    }

    fun ensureSpeechRecognizerReady(): SpeechRecognizer? {
        speechRecognizer?.let { return it }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null
        val created = runCatching {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        }.getOrNull() ?: return null

        created.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                if (isRecording && !usingPcmFallbackThisTurn && !isDisposed) {
                    micAmplitude = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                }
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                if (isDisposed || speechTurnFinalized || usingPcmFallbackThisTurn) return
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotBlank()) {
                    currentSegmentPartial = partial
                    val combined = VoiceSpeechUtils.mergeSegments(accumulatedSpeechText, partial)
                    if (isRecording) {
                        liveUserTranscript = combined
                    } else if (isPreparingAudio) {
                        pendingSendingTranscript = combined
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                if (isDisposed || speechTurnFinalized || usingPcmFallbackThisTurn) return
                val best = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                val seg = best.ifBlank { currentSegmentPartial }
                val combined = VoiceSpeechUtils.mergeSegments(accumulatedSpeechText, seg)
                if (isRecording) {
                    accumulatedSpeechText = combined
                    currentSegmentPartial = ""
                    liveUserTranscript = combined
                    runCatching {
                        speechRecognizer?.startListening(buildSpeechIntent(activeSpeechLocaleTag))
                    }
                } else if (isPreparingAudio) {
                    finalizeSpeechTurnAndSend(combined.ifBlank { pendingSendingTranscript })
                }
            }

            override fun onError(error: Int) {
                if (isDisposed || speechTurnFinalized || usingPcmFallbackThisTurn) return
                val recovered = VoiceSpeechUtils
                    .mergeSegments(accumulatedSpeechText, currentSegmentPartial)
                    .ifBlank { pendingSendingTranscript }

                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        if (isRecording) {
                            runCatching {
                                speechRecognizer?.startListening(buildSpeechIntent(activeSpeechLocaleTag))
                            }
                        } else if (isPreparingAudio) {
                            finalizeSpeechTurnAndSend(recovered)
                        }
                    }
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        if (isPreparingAudio && recovered.isNotBlank()) {
                            finalizeSpeechTurnAndSend(recovered)
                        } else if (isRecording) {
                            mainHandler.postDelayed({
                                if (isRecording && !isDisposed && !usingPcmFallbackThisTurn) {
                                    runCatching { speechRecognizer?.cancel() }
                                    runCatching {
                                        speechRecognizer?.startListening(buildSpeechIntent(activeSpeechLocaleTag))
                                    }
                                }
                            }, 90L)
                        } else {
                            pendingSpeechTimeoutJob?.cancel()
                            isPreparingAudio = false
                            speechTurnFinalized = true
                        }
                    }
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                        if (currentIsBn && activeSpeechLocaleTag == "bn-BD") {
                            activeSpeechLocaleTag = "bn-IN"
                            if (isRecording) {
                                runCatching {
                                    speechRecognizer?.startListening(buildSpeechIntent(activeSpeechLocaleTag))
                                }
                                return
                            }
                        }
                        speechUnavailableForSession = true
                        if (isPreparingAudio && recovered.isNotBlank()) {
                            finalizeSpeechTurnAndSend(recovered)
                        } else if (isRecording) {
                            startPcmFallbackWhileHolding()
                        } else {
                            pendingSpeechTimeoutJob?.cancel()
                            isPreparingAudio = false
                            speechTurnFinalized = true
                        }
                    }
                    else -> {
                        // Destroy stale recognizer so the next hold press creates a fresh SpeechRecognizer
                        // instead of permanently falling back to PCM audio on transient glitches.
                        destroySpeechRecognizer()
                        if (isPreparingAudio && recovered.isNotBlank()) {
                            finalizeSpeechTurnAndSend(recovered)
                        } else if (isRecording) {
                            startPcmFallbackWhileHolding()
                        } else {
                            pendingSpeechTimeoutJob?.cancel()
                            isPreparingAudio = false
                            speechTurnFinalized = true
                            micNotice = if (currentIsBn)
                                "ভয়েস শনাক্ত করতে সমস্যা হয়েছে। আবার বাটন চেপে ধরে বলুন।"
                            else
                                "Voice recognition interrupted. Please press and hold to try again."
                        }
                    }
                }
            }
        })
        speechRecognizer = created
        return created
    }

    fun startHoldRecording() {
        if (voiceState.isProcessing || isPreparingAudio || isRecording) return
        micNotice = null
        stopAllAudioOutput()
        pendingSpeechTimeoutJob?.cancel()
        pendingSpeechTimeoutJob = null
        recordElapsedSec = 0
        micAmplitude = 0f
        liveUserTranscript = ""
        pendingSendingTranscript = ""
        accumulatedSpeechText = ""
        currentSegmentPartial = ""

        val recognizer = if (!speechUnavailableForSession) ensureSpeechRecognizerReady() else null
        if (recognizer != null) {
            usingPcmFallbackThisTurn = false
            speechTurnFinalized = false
            val started = runCatching {
                recognizer.startListening(buildSpeechIntent(activeSpeechLocaleTag))
            }.isSuccess
            if (started) {
                isRecording = true
                return
            }
            speechUnavailableForSession = true
        }

        // Single-shot audio fallback ONLY when SpeechRecognizer is unavailable on this device
        val ok = pcmRecorder.start()
        if (!ok) {
            micNotice = if (isBn)
                "মাইক্রোফোন চালু করা যায়নি। মাইক্রোফোন সেটিংস দেখুন।"
            else
                "Could not start microphone. Please check microphone permissions."
            return
        }
        usingPcmFallbackThisTurn = true
        speechTurnFinalized = true
        isRecording = true
    }

    fun stopHoldRecordingAndSend() {
        if (!isRecording || isPreparingAudio) return
        val liveTextSnapshot = VoiceSpeechUtils
            .mergeSegments(accumulatedSpeechText, currentSegmentPartial)
            .ifBlank { liveUserTranscript.trim() }

        if (!usingPcmFallbackThisTurn) {
            pendingSendingTranscript = liveTextSnapshot
            liveUserTranscript = ""
            isRecording = false
            isPreparingAudio = true
            micAmplitude = 0f
            runCatching { speechRecognizer?.stopListening() }
            pendingSpeechTimeoutJob?.cancel()
            val waitMs = if (liveTextSnapshot.isNotBlank()) 750L else 1_050L
            pendingSpeechTimeoutJob = scope.launch {
                delay(waitMs)
                if (!isDisposed && !speechTurnFinalized && isPreparingAudio && !usingPcmFallbackThisTurn) {
                    val recovered = VoiceSpeechUtils
                        .mergeSegments(accumulatedSpeechText, currentSegmentPartial)
                        .ifBlank { pendingSendingTranscript }
                    runCatching { speechRecognizer?.cancel() }
                    finalizeSpeechTurnAndSend(recovered)
                }
            }
            return
        }

        pendingSendingTranscript = liveTextSnapshot
        liveUserTranscript = ""
        isRecording = false
        isPreparingAudio = true
        micAmplitude = 0f
        scope.launch {
            val (wavBytes, peak) = withContext(Dispatchers.Default) {
                pcmRecorder.stopAndGetWav()
            }
            isPreparingAudio = false
            if (isDisposed) {
                pendingSendingTranscript = ""
                return@launch
            }
            if (wavBytes.isEmpty()) {
                pendingSendingTranscript = ""
                micNotice = if (isBn)
                    "কথা বলার সময় বাটনটি চেপে ধরে রাখুন এবং বলা শেষে ছেড়ে দিন।"
                else
                    "Hold the mic button while speaking, then release to send."
                return@launch
            }
            if (peak < 15) {
                pendingSendingTranscript = ""
                micNotice = if (isBn)
                    "মাইক্রোফোনে কোনো শব্দ পাওয়া যায়নি। আবার চেপে ধরে বলুন।"
                else
                    "No audio detected from microphone. Hold and try again."
                return@launch
            }
            onSendAudio(wavBytes, "audio/wav", liveTextSnapshot, speakOutWithSync, prefetchSpeech)
            pendingSendingTranscript = ""
        }
    }

    fun cancelRecording() {
        pendingSpeechTimeoutJob?.cancel()
        pendingSpeechTimeoutJob = null
        speechTurnFinalized = true
        isRecording = false
        isPreparingAudio = false
        micAmplitude = 0f
        recordElapsedSec = 0
        liveUserTranscript = ""
        pendingSendingTranscript = ""
        accumulatedSpeechText = ""
        currentSegmentPartial = ""
        runCatching { speechRecognizer?.cancel() }
        pcmRecorder.stopAndDiscard()
    }

    fun stopVoiceSession() {
        mainHandler.removeCallbacksAndMessages(null)
        cancelRecording()
        stopAllAudioOutput()
    }

    // Continuous UI amplitude + elapsed timer while holding the mic button (zero Gemini polling!)
    LaunchedEffect(isRecording) {
        if (!isRecording) return@LaunchedEffect
        var ticks = 0
        while (isRecording) {
            delay(80L)
            ticks++
            if (usingPcmFallbackThisTurn) {
                micAmplitude = pcmRecorder.currentAmplitudeNorm
            } else {
                micAmplitude = (micAmplitude * 0.85f).coerceAtLeast(0.08f)
            }
            recordElapsedSec = (ticks * 80) / 1000
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        micNotice = if (granted) {
            if (isBn) "মাইক্রোফোন অনুমতি পাওয়া গেছে! এখন বাটন চেপে ধরে কথা বলুন।"
            else "Microphone permission granted! Press and hold to speak."
        } else {
            if (isBn) "মাইক্রোফোন অনুমতি দেওয়া হয়নি। সেটিংস থেকে অনুমতি দিন।"
            else "Microphone permission denied. Please grant permission in settings."
        }
    }

    val currentBusy by rememberUpdatedState(voiceState.isProcessing || isPreparingAudio)
    val currentRecording by rememberUpdatedState(isRecording)
    val onHoldStartAction by rememberUpdatedState {
        if (!isDisposed && !currentBusy && !currentRecording) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                startHoldRecording()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
    val onHoldEndAction by rememberUpdatedState { cancelled: Boolean ->
        if (currentRecording) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (cancelled) {
                cancelRecording()
            } else {
                stopHoldRecordingAndSend()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed = true
            pendingSpeechTimeoutJob?.cancel()
            pendingSpeechTimeoutJob = null
            mainHandler.removeCallbacksAndMessages(null)
            destroySpeechRecognizer()
            pcmRecorder.stopAndDiscard()
            stopAllAudioOutput()
            runCatching { tts.shutdown() }
        }
    }

    BackHandler(enabled = true) {
        if (showVoiceSettings) {
            showVoiceSettings = false
        } else {
            stopVoiceSession()
            onDismiss()
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(voiceState.messages.size, voiceState.messages.lastOrNull()?.text, liveUserTranscript, pendingSendingTranscript, isRecording, isPreparingAudio, voiceState.isProcessing) {
        val hasExtraLiveBubble = (isRecording && liveUserTranscript.isNotBlank()) || (isPreparingAudio && pendingSendingTranscript.isNotBlank())
        val totalItems = voiceState.messages.size + if (hasExtraLiveBubble) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem((totalItems - 1).coerceAtLeast(0))
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "mic_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isRecording) 1.15f else 1f,
        animationSpec = infiniteRepeatable(animation = tween(500), repeatMode = RepeatMode.Reverse),
        label = "pulse_scale"
    )
    val avatarSpeakingScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isAssistantSpeaking) 1.12f else 1f,
        animationSpec = infiniteRepeatable(animation = tween(520), repeatMode = RepeatMode.Reverse),
        label = "avatar_speaking_scale"
    )

    AnimatedVisibility(
        visible = true,
        enter = slideInVertically(initialOffsetY = { it / 3 }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 3 }) + fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("voice_assistant_sheet"),
                shape = RoundedCornerShape(0.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Full-screen Slim DeepBlue Top Bar with status bar safe insets
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(DeepNavy, PrimaryBlue)))
                            .statusBarsPadding()
                            .height(48.dp)
                            .padding(start = 10.dp, end = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(CyanAccent.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = CyanAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = if (isBn) "হিসাবনেক্সা AI" else "HisabNexa AI",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(34.dp)
                                        .scale(if (isAssistantSpeaking) avatarSpeakingScale else 1f)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isAssistantSpeaking -> Color(0xFF10B981).copy(alpha = 0.28f)
                                                showVoiceSettings -> CyanAccent.copy(alpha = 0.28f)
                                                else -> Color.White.copy(alpha = 0.16f)
                                            }
                                        )
                                        .border(
                                            width = if (isAssistantSpeaking) 1.8.dp else 1.2.dp,
                                            color = if (isAssistantSpeaking) Color(0xFF6EE7B7) else CyanAccent.copy(alpha = 0.7f),
                                            shape = CircleShape
                                        )
                                        .clickable { showVoiceSettings = !showVoiceSettings }
                                        .testTag("voice_active_gender_pill")
                                ) {
                                    Image(
                                        painter = painterResource(
                                            id = if (activeVoiceGender == VoiceGender.MALE) {
                                                R.drawable.ic_voice_boy_face
                                            } else {
                                                R.drawable.ic_voice_girl_face
                                            }
                                        ),
                                        contentDescription = if (activeVoiceGender == VoiceGender.MALE) {
                                            if (isBn) "ছেলে ভয়েস" else "Male voice"
                                        } else {
                                            if (isBn) "মেয়ে ভয়েস" else "Female voice"
                                        },
                                        modifier = Modifier.size(25.dp)
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        ttsMuted = !ttsMuted
                                        if (ttsMuted) stopAllAudioOutput()
                                    }
                                ) {
                                    Icon(
                                        if (ttsMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = if (isBn) "সাউন্ড" else "Sound",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        stopVoiceSession()
                                        onClearChat()
                                    }
                                ) {
                                    Icon(
                                        Icons.Rounded.Refresh,
                                        contentDescription = if (isBn) "নতুন কথা" else "Reset",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { showVoiceSettings = !showVoiceSettings },
                                    modifier = Modifier.testTag("voice_settings_btn")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (showVoiceSettings) CyanAccent.copy(alpha = 0.28f)
                                                else Color.White.copy(alpha = 0.14f)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.Settings,
                                            contentDescription = if (isBn) "ভয়েস সেটিংস" else "Voice Settings",
                                            tint = if (showVoiceSettings) CyanAccent else Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        stopVoiceSession()
                                        onDismiss()
                                    },
                                    modifier = Modifier.testTag("close_voice_sheet_btn")
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Close",
                                        tint = Color.White,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Slim Auto-Saved Frequent Questions Bar right below the Top Bar (most-asked first)
                    AnimatedVisibility(visible = isAssistantSpeaking && !ttsMuted) {
                        Surface(
                            color = if (activeVoiceGender == VoiceGender.FEMALE) Color(0xFFECFDF5) else Color(0xFFFEF2F2),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_speaking_status_strip")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Image(
                                    painter = painterResource(
                                        id = if (activeVoiceGender == VoiceGender.MALE) {
                                            R.drawable.ic_voice_boy_face
                                        } else {
                                            R.drawable.ic_voice_girl_face
                                        }
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .scale(avatarSpeakingScale)
                                )
                                Text(
                                    text = if (isBn) {
                                        if (activeVoiceGender == VoiceGender.FEMALE) "হাসিমুখে উত্তর বলছি..." else "উত্তর বলছি..."
                                    } else {
                                        if (activeVoiceGender == VoiceGender.FEMALE) "Speaking warmly with a smile..." else "Speaking..."
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (activeVoiceGender == VoiceGender.FEMALE) Color(0xFF047857) else PrimaryBlue,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = if (activeVoiceGender == VoiceGender.FEMALE) Color(0xFF10B981) else PrimaryBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    VoiceQuickQuestionsBar(
                        savedQuestions = savedQuestions,
                        isBn = isBn,
                        enabled = !voiceState.isProcessing && !isRecording && !isPreparingAudio,
                        onQuestionClick = { questionText ->
                            stopAllAudioOutput()
                            micNotice = null
                            onSendText(questionText, speakOutWithSync, prefetchSpeech)
                        }
                    )

                    // Active Multi-Turn Draft Summary Banner + Missing Fields Hint
                    if (voiceState.pendingDraft.activeIntent != "none") {
                        VoiceDraftStatusBanner(draft = voiceState.pendingDraft, isBn = isBn)
                    }

                    if (!voiceState.error.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = ErrorRed.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = voiceState.error,
                                    color = ErrorRed,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = onDismissError) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = ErrorRed, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    if (!micNotice.isNullOrBlank()) {
                        Text(
                            text = micNotice.orEmpty(),
                            color = WarningAmber,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }

                    // Chat History
                    val uniqueMessages = remember(voiceState.messages) { voiceState.messages.distinctBy { it.id } }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(uniqueMessages, key = { it.id }) { msg ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                            ) {
                                Surface(
                                    modifier = Modifier.widthIn(max = 300.dp),
                                    shape = RoundedCornerShape(
                                        topStart = 16.dp,
                                        topEnd = 16.dp,
                                        bottomStart = if (msg.isUser) 16.dp else 4.dp,
                                        bottomEnd = if (msg.isUser) 4.dp else 16.dp
                                    ),
                                    color = if (msg.isUser) PrimaryBlue else Color(0xFFFEF2F2),
                                    border = if (msg.isUser) null else BorderStroke(1.dp, Color(0xFFFECACA))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = msg.text,
                                            color = if (msg.isUser) Color.White else PrimaryTextNavy,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (msg.isUser) FontWeight.SemiBold else FontWeight.Bold,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (!msg.isUser) {
                                            IconButton(
                                                onClick = { speakOut(msg.text) }
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Rounded.VolumeUp,
                                                    contentDescription = if (isBn) "শুনুন" else "Speak",
                                                    tint = PrimaryBlue,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val activePreviewText = when {
                            isRecording && liveUserTranscript.isNotBlank() -> liveUserTranscript
                            isPreparingAudio && pendingSendingTranscript.isNotBlank() -> pendingSendingTranscript
                            else -> ""
                        }
                        if (activePreviewText.isNotBlank()) {
                            item(key = "live_typing_user_bubble") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Surface(
                                        modifier = Modifier.widthIn(max = 300.dp),
                                        shape = RoundedCornerShape(
                                            topStart = 16.dp,
                                            topEnd = 16.dp,
                                            bottomStart = 16.dp,
                                            bottomEnd = 4.dp
                                        ),
                                        color = PrimaryBlue.copy(alpha = 0.90f)
                                    ) {
                                        Text(
                                            text = if (isRecording) "$activePreviewText ▍" else activePreviewText,
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                        }

                        val hasStreamingReplyVisible = voiceState.isProcessing && uniqueMessages.lastOrNull()?.isUser == false
                        if ((voiceState.isProcessing && !hasStreamingReplyVisible) || isPreparingAudio) {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                                    Text(
                                        text = if (isBn) "শোনা হচ্ছে ও উত্তর আসছে..." else "Getting instant answer...",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = PrimaryBlue,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // Live Waveform Timer Banner while recording
                    if (isRecording) {
                        val timerStr = String.format(Locale.US, "%02d:%02d", recordElapsedSec / 60, recordElapsedSec % 60)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = ErrorRed.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                val bars = listOf(0.45f, 0.85f, 1f, 0.75f, 0.55f)
                                bars.forEach { weight ->
                                    val h = (8 + (18 * (0.22f + micAmplitude * 0.78f) * weight)).dp
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 2.dp)
                                            .width(4.dp)
                                            .height(h)
                                            .clip(CircleShape)
                                            .background(ErrorRed)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isBn) "🎙️ শুনছি ($timerStr)" else "🎙️ Listening ($timerStr)",
                                    color = ErrorRed,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    // Centered Hold-to-Talk Voice Orb Dock (Hold to record -> Release to auto-send!)
                    Surface(
                        color = Color(0xFFF1F5F9),
                        tonalElevation = 4.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(78.dp)
                            ) {
                                    if (isRecording) {
                                        Box(
                                            modifier = Modifier
                                                .size(76.dp)
                                                .scale(pulseScale)
                                                .clip(CircleShape)
                                                .background(ErrorRed.copy(alpha = 0.20f))
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = when {
                                            isRecording -> ErrorRed
                                            voiceState.isProcessing || isPreparingAudio -> PrimaryBlue.copy(alpha = 0.85f)
                                            else -> PrimaryBlue
                                        },
                                        shadowElevation = 8.dp,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .scale(pulseScale)
                                            .pointerInput(Unit) {
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(requireUnconsumed = false)
                                                    if (currentBusy) return@awaitEachGesture
                                                    down.consume()
                                                    onHoldStartAction()
                                                    try {
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            if (event.changes.all { !it.pressed } ||
                                                                event.changes.any { it.changedToUpIgnoreConsumed() }
                                                            ) {
                                                                break
                                                            }
                                                        }
                                                        onHoldEndAction(false)
                                                    } catch (e: CancellationException) {
                                                        onHoldEndAction(true)
                                                        throw e
                                                    }
                                                }
                                            }
                                            .testTag("voice_mic_listen_btn")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            if (voiceState.isProcessing || isPreparingAudio) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .testTag("voice_mic_loading_spinner"),
                                                    strokeWidth = 3.dp,
                                                    color = Color.White
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = if (isRecording) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                                                    contentDescription = if (isRecording) {
                                                        if (isBn) "শুনছি, ছেড়ে দিলে পাঠাবে" else "Listening, release to send"
                                                    } else {
                                                        if (isBn) "চেপে ধরে কথা বলুন" else "Press and hold to speak"
                                                    },
                                                    tint = Color.White,
                                                    modifier = Modifier.size(30.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                    }
                }
            }

            // Scrim behind the Side Voice Settings Drawer
            if (showVoiceSettings) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.36f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showVoiceSettings = false }
                )
            }

            // Right-Side Voice Changer Settings Drawer
            AnimatedVisibility(
                visible = showVoiceSettings,
                enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp,
                    shadowElevation = 20.dp,
                    shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                    modifier = Modifier
                        .widthIn(min = 255.dp, max = 305.dp)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .testTag("voice_settings_bar")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = null,
                                    tint = PrimaryBlue,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = if (isBn) "ভয়েস সেটিংস" else "Voice Settings",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DeepNavy
                                )
                            }
                            IconButton(
                                onClick = { showVoiceSettings = false }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                    tint = SecondaryTextSlate,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = Color(0xFFE2E8F0))

                        Text(
                            text = if (isBn) "ভয়েস পরিবর্তন করুন" else "Switch Voice",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = PrimaryBlue
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            VoiceGenderFaceOption(
                                drawableRes = R.drawable.ic_voice_girl_face,
                                accessibilityLabel = if (isBn) "মেয়ে ভয়েস" else "Female Voice",
                                selected = activeVoiceGender == VoiceGender.FEMALE,
                                onClick = {
                                    stopAllAudioOutput()
                                    cloudTts.setActiveGender(VoiceGender.FEMALE)
                                    onSelectVoiceGender(VoiceGender.FEMALE.key)
                                    scope.launch(Dispatchers.IO) {
                                        runCatching { cloudTts.prewarm(VoiceGender.FEMALE) }
                                    }
                                    showVoiceSettings = false
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("voice_option_female")
                            )

                            VoiceGenderFaceOption(
                                drawableRes = R.drawable.ic_voice_boy_face,
                                accessibilityLabel = if (isBn) "ছেলে ভয়েস" else "Male Voice",
                                selected = activeVoiceGender == VoiceGender.MALE,
                                onClick = {
                                    stopAllAudioOutput()
                                    cloudTts.setActiveGender(VoiceGender.MALE)
                                    onSelectVoiceGender(VoiceGender.MALE.key)
                                    scope.launch(Dispatchers.IO) {
                                        runCatching { cloudTts.prewarm(VoiceGender.MALE) }
                                    }
                                    showVoiceSettings = false
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("voice_option_male")
                            )
                        }

                        HorizontalDivider(color = Color(0xFFE2E8F0))

                        Surface(
                            onClick = {
                                ttsMuted = !ttsMuted
                                if (ttsMuted) stopAllAudioOutput()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (ttsMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = null,
                                        tint = if (ttsMuted) ErrorRed else PrimaryBlue
                                    )
                                    Text(
                                        text = if (isBn) {
                                            if (ttsMuted) "ভয়েস সাউন্ড বন্ধ" else "ভয়েস সাউন্ড চালু"
                                        } else {
                                            if (ttsMuted) "Voice Muted" else "Voice Sound On"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepNavy
                                    )
                                }
                                Switch(
                                    checked = !ttsMuted,
                                    onCheckedChange = { enabled ->
                                        ttsMuted = !enabled
                                        if (ttsMuted) stopAllAudioOutput()
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        Text(
                            text = if (isBn)
                                "আপনার নির্বাচিত ভয়েসটি স্থায়ীভাবে সেভ থাকবে।"
                            else
                                "Your chosen voice preference is saved automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = SecondaryTextSlate,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceGenderFaceOption(
    drawableRes: Int,
    accessibilityLabel: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) PrimaryBlue.copy(alpha = 0.12f) else Color.White,
        border = BorderStroke(if (selected) 2.dp else 1.2.dp, if (selected) PrimaryBlue else Color(0xFFCBD5E1)),
        shadowElevation = if (selected) 4.dp else 0.dp,
        modifier = modifier.height(78.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (selected) PrimaryBlue.copy(alpha = 0.16f) else Color(0xFFF1F5F9)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = accessibilityLabel,
                    modifier = Modifier.size(38.dp)
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun VoiceDraftStatusBanner(draft: VoicePendingDraft, isBn: Boolean) {
    val title = when (draft.activeIntent) {
        "create_sale" -> if (isBn) "বিক্রি তথ্য সংগ্রহ চলছে" else "Collecting Sale Info"
        "add_product" -> if (isBn) "নতুন পণ্য তথ্য সংগ্রহ চলছে" else "Collecting New Product Info"
        "add_stock" -> if (isBn) "স্টক এন্ট্রি সংগ্রহ চলছে" else "Collecting Stock Entry"
        "add_due" -> if (isBn) "বাকি এন্ট্রি সংগ্রহ চলছে" else "Collecting Customer Due"
        "add_expense" -> if (isBn) "খরচ তথ্য সংগ্রহ চলছে" else "Collecting Expense"
        else -> ""
    }
    val otherChips = buildList {
        if (draft.saleItems.isEmpty()) {
            draft.productName?.let { add((if (isBn) "পণ্য: " else "Item: ") + it) }
            draft.quantity?.let { add((if (isBn) "সংখ্যা: " else "Qty: ") + it.toInt()) }
        }
        draft.model?.let { add((if (isBn) "মডেল: " else "Model: ") + it) }
        draft.color?.let { add((if (isBn) "কালার: " else "Color: ") + it) }
        draft.ram?.let { add("RAM: $it") }
        draft.rom?.let { add("ROM: $it") }
        draft.details?.let { add((if (isBn) "বিবরণ: " else "Details: ") + it) }
        draft.saleTotalAmount?.let { add((if (isBn) "মোট: " else "Total: ") + CurrencyFormatter.bdt(it)) }
        draft.sellingPrice?.takeIf { draft.saleItems.isEmpty() }?.let { add((if (isBn) "বিক্রয়মূল্য: " else "Sell: ") + CurrencyFormatter.bdt(it)) }
        draft.purchasePrice?.let { add((if (isBn) "ক্রয়মূল্য: " else "Buy: ") + CurrencyFormatter.bdt(it)) }
        draft.paidAmount?.let { add((if (isBn) "জমা: " else "Paid: ") + CurrencyFormatter.bdt(it)) }
        draft.customerName?.let { add((if (isBn) "কাস্টমার: " else "Customer: ") + it) }
        draft.customerPhone?.let { add((if (isBn) "ফোন: " else "Phone: ") + it) }
        draft.expenseAmount?.let { add((if (isBn) "খরচ: " else "Expense: ") + CurrencyFormatter.bdt(it)) }
    }
    if (title.isBlank()) return

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFFEF0C7),
        border = BorderStroke(1.dp, Color(0xFFFCD34D))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = Color(0xFF92400E))
            if (draft.saleItems.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    draft.saleItems.forEachIndexed { idx, item ->
                        val sl = if (isBn) {
                            (idx + 1).toString()
                                .replace('0', '০').replace('1', '১').replace('2', '২').replace('3', '৩').replace('4', '৪')
                                .replace('5', '৫').replace('6', '৬').replace('7', '৭').replace('8', '৮').replace('9', '৯')
                        } else "${idx + 1}"
                        val qtyStr = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else item.quantity.toString()
                        val priceText = item.unitPrice?.let { unit ->
                            " × ${CurrencyFormatter.bdt(unit)} = ${CurrencyFormatter.bdt(unit * item.quantity)}"
                        } ?: if (isBn) " (দাম বাকি)" else " (price needed)"
                        Text(
                            text = "$sl. ${item.productName} ($qtyStr ${if (isBn) "পিস" else "Pcs"}$priceText)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryTextNavy
                        )
                    }
                }
            }
            if (otherChips.isNotEmpty()) {
                Text(
                    text = otherChips.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryTextNavy
                )
            }
            if (draft.missingFields.isNotEmpty()) {
                Text(
                    text = (if (isBn) "বাকি আছে: " else "Missing: ") + draft.missingFields.joinToString(", "),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = ErrorRed
                )
            }
        }
    }
}

@Composable
private fun VoiceQuickQuestionsBar(
    savedQuestions: List<SavedVoiceQuestion>,
    isBn: Boolean,
    enabled: Boolean,
    onQuestionClick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFF1F5F9))
            .testTag("voice_quick_questions_bar")
    ) {
        if (savedQuestions.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (isBn) {
                        "আপনার করা প্রশ্নগুলো এখানে অটো সেভ থাকবে — ক্লিক করলেই উত্তর পাবেন"
                    } else {
                        "Your asked questions auto-save here for quick one-tap answers"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = SecondaryTextSlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            val uniqueQuestions = remember(savedQuestions) {
                savedQuestions.distinctBy { com.example.core.config.SavedVoiceQuestionsHelper.normalizeQuestionKey(it.text) }
            }
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(
                    items = uniqueQuestions,
                    key = { com.example.core.config.SavedVoiceQuestionsHelper.normalizeQuestionKey(it.text) }
                ) { question ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(Color.White)
                            .border(
                                width = 1.dp,
                                color = if (enabled) Color(0xFFFECACA) else Color(0xFFE2E8F0),
                                shape = RoundedCornerShape(50)
                            )
                            .clickable(enabled = enabled) {
                                onQuestionClick(question.text)
                            }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                            .testTag("voice_quick_question_chip")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = question.text,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (enabled) PrimaryTextNavy else SecondaryTextSlate,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 210.dp)
                            )
                            if (question.count > 1) {
                                val countLabel = if (isBn) {
                                    question.count.toString()
                                        .replace('0', '০').replace('1', '১').replace('2', '২').replace('3', '৩').replace('4', '৪')
                                        .replace('5', '৫').replace('6', '৬').replace('7', '৭').replace('8', '৮').replace('9', '৯')
                                } else {
                                    question.count.toString()
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(PrimaryBlue.copy(alpha = 0.12f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = countLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PrimaryBlue
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 1.dp)
    }
}

