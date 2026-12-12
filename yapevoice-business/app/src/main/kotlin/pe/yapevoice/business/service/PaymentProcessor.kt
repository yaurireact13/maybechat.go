package pe.yapevoice.business.service

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.data.db.ProcessStatus
import pe.yapevoice.business.data.db.VoiceStatus
import pe.yapevoice.business.data.settings.AppSettings
import pe.yapevoice.business.data.settings.DiscoveredApp
import pe.yapevoice.business.parser.PaymentParser
import pe.yapevoice.business.parser.TextNormalizer
import pe.yapevoice.business.parser.Verdict
import pe.yapevoice.business.speech.SpeechItem
import pe.yapevoice.business.speech.SpeechPhraseBuilder
import pe.yapevoice.business.speech.Speaker
import pe.yapevoice.business.util.DateRanges
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

interface PaymentStore {
    suspend fun insert(payment: PaymentEntity): Long
    suspend fun setVoiceStatus(id: Long, status: VoiceStatus)
}

interface SettingsSource {
    suspend fun current(): AppSettings
    suspend fun recordDiscovered(app: DiscoveredApp)
}

sealed interface Outcome {
    data object ReaderPaused : Outcome
    data object NotMonitored : Outcome
    data class Ignored(val reason: String) : Outcome
    data object Duplicate : Outcome
    data class Saved(val payment: PaymentEntity, val queuedForVoice: Boolean) : Outcome
}

/** Evita procesar dos veces el mismo texto del mismo paquete en una ventana corta. */
class RecentDeduplicator(private val windowMs: Long = 5_000L) {
    private val seen = LinkedHashMap<String, Long>()

    @Synchronized
    fun isDuplicate(key: String, now: Long): Boolean {
        val it = seen.entries.iterator()
        while (it.hasNext()) if (now - it.next().value > windowMs) it.remove() else break
        val last = seen.remove(key)
        seen[key] = now
        return last != null && now - last <= windowMs
    }
}

object DedupKey {
    fun compute(packageName: String, whenMs: Long, postTimeMs: Long, text: String): String {
        val stamp = if (whenMs > 0) "w$whenMs" else "p$postTimeMs"
        val digest = MessageDigest.getInstance("SHA-256").digest("$packageName|$stamp|$text".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Tubería completa de un aviso: ¿lector activo? → ¿app monitoreada? → análisis → deduplicación →
 * guardado → cola de voz. Sin dependencias de Android para poder probarla en la JVM.
 */
class PaymentProcessor(
    private val store: PaymentStore,
    private val settings: SettingsSource,
    private val speaker: Speaker,
    private val scope: CoroutineScope,
    private val ownPackage: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val recent = RecentDeduplicator()
    private val discoveredSeen = ConcurrentHashMap.newKeySet<String>()

    fun submit(n: IncomingNotification) {
        scope.launch {
            try {
                process(n)
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (t: Throwable) {
                Log.e(TAG, "Error procesando notificación de ${n.packageName}", t)
            }
        }
    }

    suspend fun process(n: IncomingNotification): Outcome {
        val s = settings.current()
        recordDiscovery(n)

        if (!s.readerEnabled) return Outcome.ReaderPaused
        val app = s.monitoredApps.firstOrNull { it.enabled && it.packageName == n.packageName }
            ?: return Outcome.NotMonitored

        val parsed = PaymentParser(s.customFormats).parse(n.content)
        if (parsed.verdict == Verdict.IGNORED) return Outcome.Ignored(parsed.reason)

        val original = n.content.originalText().take(MAX_ORIGINAL)
        val now = clock()
        if (recent.isDuplicate("${n.packageName}|$original", now)) return Outcome.Duplicate

        val recognized = parsed.verdict == Verdict.RECEIVED_PAYMENT && parsed.amountCents != null
        val label = parsed.labelHint ?: app.speechLabel
        val phrase = if (recognized) {
            SpeechPhraseBuilder.payment(label, parsed.senderName, parsed.amountCents!!, parsed.currency, s)
        } else {
            SpeechPhraseBuilder.unknown(label, original, s.unknownMode)
        }
        val willSpeak = s.autoVoice && !s.isMuted(now) && phrase != null

        val at = Instant.ofEpochMilli(now).atZone(zone())
        val entity = PaymentEntity(
            senderName = if (recognized) parsed.senderName else null,
            senderSearch = if (recognized) TextNormalizer.searchKey(parsed.senderName) else "",
            amountCents = if (recognized) parsed.amountCents else null,
            currency = if (recognized) parsed.currency else null,
            sourceApp = label,
            sourcePackage = n.packageName,
            receivedAt = now,
            date = at.toLocalDate().format(DateRanges.DATE_ISO),
            time = at.toLocalTime().format(DateRanges.TIME_ISO),
            originalText = original,
            status = if (recognized) ProcessStatus.RECOGNIZED else ProcessStatus.UNKNOWN_FORMAT,
            voiceStatus = if (willSpeak) VoiceStatus.PENDING else VoiceStatus.SKIPPED,
            dedupKey = DedupKey.compute(n.packageName, n.whenMs, n.postTimeMs, original),
        )
        val id = store.insert(entity)
        if (id <= 0) return Outcome.Duplicate

        if (willSpeak && phrase != null) {
            speaker.enqueue(SpeechItem(id, phrase, alert = true, priority = s.priorityMode))
        }
        return Outcome.Saved(entity.copy(id = id), willSpeak)
    }

    private suspend fun recordDiscovery(n: IncomingNotification) {
        val pkg = n.packageName
        if (pkg == ownPackage || pkg == "android" || pkg.startsWith("com.android.systemui")) return
        if (!discoveredSeen.add(pkg)) return
        runCatching { settings.recordDiscovered(DiscoveredApp(pkg, (n.appLabel ?: pkg).take(40))) }
    }

    private companion object {
        const val TAG = "PaymentProcessor"
        const val MAX_ORIGINAL = 600
    }
}
