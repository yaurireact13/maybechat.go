package pe.yapevoice.business.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pe.yapevoice.business.data.settings.AppSettings
import pe.yapevoice.business.data.settings.AudioChannel
import pe.yapevoice.business.data.settings.PriorityMode
import pe.yapevoice.business.data.settings.SettingsRepository
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Mensaje en cola. [paymentId] = 0 para pruebas y repeticiones manuales. */
data class SpeechItem(
    val paymentId: Long,
    val text: String,
    /** true: antes de hablar suena el aviso y vibra (según ajustes). */
    val alert: Boolean,
    val priority: PriorityMode,
)

/** Cualquier cosa que sepa decir un [SpeechItem]; permite probar el procesador sin Android. */
interface Speaker {
    fun enqueue(item: SpeechItem)
}

enum class TtsStatus(val label: String) {
    INITIALIZING("Iniciando motor de voz…"),
    READY("Voz en español lista"),
    LANGUAGE_MISSING("No hay voz en español instalada"),
    UNAVAILABLE("No hay motor de texto a voz disponible"),
}

data class VoiceOption(val name: String, val localeTag: String, val quality: Int, val needsNetwork: Boolean) {
    val label: String
        get() = buildString {
            append(localeTag)
            append(" · ").append(name)
            if (needsNetwork) append(" (requiere internet)")
        }
}

/**
 * Lector de voz: TextToSpeech nativo + cola secuencial (nunca dos mensajes a la vez),
 * enfoque de audio, aviso sonoro y vibración. Todo funciona sin conexión si hay voz instalada.
 */
class SpeechManager(
    context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
) : Speaker {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private val vibrator: Vibrator? = appContext.getSystemService(Vibrator::class.java)
    private val chime = ChimePlayer()

    /** Se invoca al terminar un mensaje de un pago: (paymentId, éxito). */
    @Volatile
    var onItemFinished: (suspend (paymentId: Long, ok: Boolean) -> Unit)? = null

    private val lock = Any()
    private val queue = SpeechQueue<SpeechItem>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var current: SpeechItem? = null
    private var currentInterrupted = false

    private val _status = MutableStateFlow(TtsStatus.INITIALIZING)
    val status: StateFlow<TtsStatus> = _status.asStateFlow()

    private val _voices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val voices: StateFlow<List<VoiceOption>> = _voices.asStateFlow()

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    @Volatile
    private var tts: TextToSpeech? = null
    private var ready = CompletableDeferred<Boolean>()
    private val utterances = ConcurrentHashMap<String, CompletableDeferred<Result>>()
    private val utteranceCounter = AtomicInteger()

    private enum class Result { DONE, INTERRUPTED, ERROR }

    init {
        scope.launch { runWorker() }
    }

    /** Crea el motor de voz si aún no existe. Seguro de llamar muchas veces. */
    fun ensureInitialized() {
        synchronized(lock) {
            if (tts != null) return
            _status.value = TtsStatus.INITIALIZING
            ready = CompletableDeferred()
        }
        // El motor se crea en el hilo principal; su callback llega después de que termine este bloque.
        scope.launch(Dispatchers.Main) {
            var engine: TextToSpeech? = null
            engine = try {
                TextToSpeech(appContext) { code ->
                    val e = engine
                    if (code == TextToSpeech.SUCCESS && e != null) onEngineReady(e) else onEngineFailed()
                }
            } catch (t: Throwable) {
                Log.e(TAG, "No se pudo crear TextToSpeech", t)
                onEngineFailed()
                null
            }
            synchronized(lock) { tts = engine }
        }
    }

    /** Descarta el motor actual y lo vuelve a crear (por ejemplo tras instalar voces). */
    fun reinitialize() {
        val old = synchronized(lock) { tts.also { tts = null } }
        old?.let { runCatching { it.stop(); it.shutdown() } }
        ensureInitialized()
    }

    private fun onEngineFailed() {
        _status.value = TtsStatus.UNAVAILABLE
        ready.complete(false)
    }

    private fun onEngineReady(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = finish(utteranceId, Result.DONE)

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finish(utteranceId, Result.ERROR)
            override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId, Result.ERROR)
            override fun onStop(utteranceId: String?, interrupted: Boolean) =
                finish(utteranceId, if (interrupted) Result.INTERRUPTED else Result.DONE)
        })
        val spanish = engine.voices.orEmpty()
            .filter { it.locale.language == "es" }
            .sortedWith(compareBy<Voice>({ countryRank(it.locale) }, { it.isNetworkConnectionRequired }, { -it.quality }, { it.name }))
            .map { VoiceOption(it.name, it.locale.toLanguageTag(), it.quality, it.isNetworkConnectionRequired) }
        _voices.value = spanish
        _status.value = if (selectSpanishLanguage(engine)) TtsStatus.READY else TtsStatus.LANGUAGE_MISSING
        ready.complete(true)
    }

    private fun countryRank(l: Locale): Int = when (l.country) {
        "PE" -> 0
        "US", "419" -> 1
        "MX", "CO", "AR", "CL" -> 2
        "ES" -> 3
        else -> 4
    }

    private fun selectSpanishLanguage(engine: TextToSpeech): Boolean {
        val candidates = listOf(
            Locale("es", "PE"), Locale("es", "US"), Locale("es", "MX"), Locale("es", "419"),
            Locale("es", "CO"), Locale("es", "AR"), Locale("es", "ES"), Locale("es"),
        )
        for (l in candidates) {
            val r = engine.isLanguageAvailable(l)
            if (r == TextToSpeech.LANG_AVAILABLE || r == TextToSpeech.LANG_COUNTRY_AVAILABLE || r == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE) {
                if (engine.setLanguage(l) >= TextToSpeech.LANG_AVAILABLE) return true
            }
        }
        return false
    }

    private fun finish(utteranceId: String?, result: Result) {
        utteranceId?.let { utterances.remove(it) }?.complete(result)
    }

    // ------------------------------------------------------------------ cola

    override fun enqueue(item: SpeechItem) {
        ensureInitialized()
        val result = synchronized(lock) {
            val r = queue.add(item, item.priority)
            if (r.interruptCurrent && current != null) {
                currentInterrupted = true
                tts?.stop()
            }
            r
        }
        wake.trySend(Unit)
        if (result.dropped.isNotEmpty()) {
            scope.launch { result.dropped.forEach { report(it, false) } }
        }
    }

    /** Lectura inmediata de un texto de prueba o repetición (interrumpe lo que esté sonando). */
    fun speakNow(text: String, alert: Boolean = false) =
        enqueue(SpeechItem(0L, text, alert, PriorityMode.INTERRUPT))

    /** Corta la lectura actual y vacía la cola. */
    fun stopAll() {
        val dropped = synchronized(lock) {
            val d = queue.clear()
            if (current != null) {
                currentInterrupted = false
                tts?.stop()
            }
            d
        }
        scope.launch { dropped.forEach { report(it, false) } }
    }

    private suspend fun report(item: SpeechItem, ok: Boolean) {
        if (item.paymentId > 0) runCatching { onItemFinished?.invoke(item.paymentId, ok) }
    }

    private suspend fun runWorker() {
        while (true) {
            val item = synchronized(lock) { queue.poll()?.also { current = it; currentInterrupted = false } }
            if (item == null) {
                wake.receive()
                continue
            }
            _speaking.value = true
            val lockHeld = acquireWakeLock()
            val outcome = try {
                speakItem(item)
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (t: Throwable) {
                Log.e(TAG, "Error al leer", t)
                Result.ERROR
            }
            val wasInterrupted = synchronized(lock) {
                val flag = currentInterrupted && outcome == Result.INTERRUPTED
                current = null
                currentInterrupted = false
                if (flag) queue.requeueInterrupted(item)
                flag
            }
            if (!wasInterrupted) report(item, outcome == Result.DONE)
            val empty = synchronized(lock) { queue.size == 0 }
            if (empty) {
                abandonFocus()
                _speaking.value = false
            }
            releaseWakeLock(lockHeld)
        }
    }

    private suspend fun speakItem(item: SpeechItem): Result {
        val engineOk = withTimeoutOrNull(INIT_TIMEOUT_MS) { ready.await() } ?: false
        val engine = tts
        if (!engineOk || engine == null) return Result.ERROR
        val s = settings.current()
        val attrs = audioAttributes(s.audioChannel)
        requestFocus(attrs)
        if (item.alert) {
            if (s.vibration) vibrate()
            if (s.alertSound) runCatching { chime.play(attrs, s.volume) }
        }
        applyVoice(engine, s, attrs)
        val id = "yv-${utteranceCounter.incrementAndGet()}"
        val done = CompletableDeferred<Result>()
        utterances[id] = done
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, s.volume) }
        val text = item.text.take(MAX_CHARS)
        val rc = engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, id)
        if (rc != TextToSpeech.SUCCESS) {
            utterances.remove(id)
            return Result.ERROR
        }
        return withTimeoutOrNull(8_000L + text.length * 130L) { done.await() }
            ?: run {
                utterances.remove(id)
                engine.stop()
                Result.ERROR
            }
    }

    private fun applyVoice(engine: TextToSpeech, s: AppSettings, attrs: AudioAttributes) {
        engine.setAudioAttributes(attrs)
        engine.setSpeechRate(s.speechRate)
        engine.setPitch(s.pitch)
        // setLanguage restablece la voz, por eso primero el idioma y después la voz elegida.
        selectSpanishLanguage(engine)
        s.voiceName?.let { wanted ->
            engine.voices.orEmpty().firstOrNull { it.name == wanted }?.let { engine.voice = it }
        }
    }

    // ------------------------------------------------------------------ audio

    private fun audioAttributes(channel: AudioChannel): AudioAttributes {
        val b = AudioAttributes.Builder()
        when (channel) {
            AudioChannel.MEDIA -> b.setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            AudioChannel.NOTIFICATION -> b.setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            AudioChannel.ALARM -> b.setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        }
        return b.build()
    }

    private var focusRequest: AudioFocusRequest? = null

    private fun requestFocus(attrs: AudioAttributes) {
        val am = audioManager ?: return
        abandonFocus()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { }
            .build()
        focusRequest = req
        runCatching { am.requestAudioFocus(req) }
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        focusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        focusRequest = null
    }

    private fun vibrate() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching { v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 90, 120), -1)) }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    private fun acquireWakeLock(): Boolean {
        val pm = powerManager ?: return false
        return runCatching {
            val wl = wakeLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yapevoice:speech").also {
                it.setReferenceCounted(false)
                wakeLock = it
            }
            wl.acquire(WAKE_LOCK_MS)
            true
        }.getOrDefault(false)
    }

    private fun releaseWakeLock(held: Boolean) {
        if (!held) return
        val empty = synchronized(lock) { queue.size == 0 }
        if (empty) runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
    }

    /** Descarta todo y libera el motor (solo para pruebas / cierre completo). */
    suspend fun shutdown() = withContext(Dispatchers.Main) {
        stopAll()
        tts?.shutdown()
        tts = null
    }

    private companion object {
        const val TAG = "SpeechManager"
        const val INIT_TIMEOUT_MS = 10_000L
        const val WAKE_LOCK_MS = 60_000L
        const val MAX_CHARS = 700
    }
}
