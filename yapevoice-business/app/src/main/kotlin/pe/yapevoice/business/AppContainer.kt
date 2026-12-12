package pe.yapevoice.business

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import pe.yapevoice.business.data.PaymentRepository
import pe.yapevoice.business.data.db.AppDatabase
import pe.yapevoice.business.data.db.VoiceStatus
import pe.yapevoice.business.data.settings.SettingsRepository
import pe.yapevoice.business.service.PaymentProcessor
import pe.yapevoice.business.speech.SpeechManager
import pe.yapevoice.business.speech.SpeechPhraseBuilder

/** Dependencias compartidas de toda la app (sin framework de inyección: es suficiente y ligero). */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    /** Alcance de vida de toda la app: el procesamiento de un pago no debe cancelarse con una pantalla. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: AppDatabase by lazy { AppDatabase.create(appContext) }
    val settings: SettingsRepository by lazy { SettingsRepository(appContext) }
    val payments: PaymentRepository by lazy { PaymentRepository(database.paymentDao()) }

    val speech: SpeechManager by lazy {
        SpeechManager(appContext, appScope, settings).also { sm ->
            sm.onItemFinished = { id, ok ->
                payments.setVoiceStatus(id, if (ok) VoiceStatus.SPOKEN else VoiceStatus.FAILED)
            }
        }
    }

    val processor: PaymentProcessor by lazy {
        PaymentProcessor(
            store = payments,
            settings = settings,
            speaker = speech,
            scope = appScope,
            ownPackage = appContext.packageName,
        )
    }

    /** Vuelve a leer en voz alta un registro guardado. @return false si no hay nada que decir. */
    suspend fun speakPayment(id: Long): Boolean {
        val entity = payments.getById(id) ?: return false
        return speakEntity(entity)
    }

    suspend fun repeatLast(): Boolean {
        val last = database.paymentDao().latest() ?: return false
        return speakEntity(last)
    }

    private suspend fun speakEntity(entity: pe.yapevoice.business.data.db.PaymentEntity): Boolean {
        val text = SpeechPhraseBuilder.forEntity(entity, settings.current()) ?: return false
        speech.speakNow(text)
        return true
    }
}
