package pe.yapevoice.business.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pe.yapevoice.business.service.SettingsSource

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "yapevoice_settings")

/** Preferencias locales (DataStore). Nada sale del teléfono. */
class SettingsRepository(context: Context) : SettingsSource {
    private val store = context.applicationContext.dataStore

    val settings: Flow<AppSettings> = store.data.map { it.toSettings() }

    val discovered: Flow<List<DiscoveredApp>> = store.data.map { prefs ->
        decodeDiscovered(prefs[K_DISCOVERED])
    }

    override suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs -> prefs.write(transform(prefs.toSettings())) }
    }

    /** Guarda un paquete visto (nombre y etiqueta solamente). Máximo 40, sin duplicados. */
    override suspend fun recordDiscovered(app: DiscoveredApp) {
        store.edit { prefs ->
            val list = decodeDiscovered(prefs[K_DISCOVERED]).toMutableList()
            if (list.any { it.packageName == app.packageName }) return@edit
            list.add(0, app)
            prefs[K_DISCOVERED] = list.take(MAX_DISCOVERED).joinToString("\n") { "${it.packageName}\t${it.label.replace('\t', ' ').replace('\n', ' ')}" }
        }
    }

    suspend fun clearDiscovered() {
        store.edit { it.remove(K_DISCOVERED) }
    }

    private fun decodeDiscovered(raw: String?): List<DiscoveredApp> =
        raw?.lines()?.mapNotNull { line ->
            val p = line.split('\t')
            if (p.size >= 2 && MonitoredApp.isValidPackage(p[0])) DiscoveredApp(p[0], p[1]) else null
        } ?: emptyList()

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            readerEnabled = this[K_READER] ?: d.readerEnabled,
            autoVoice = this[K_AUTO_VOICE] ?: d.autoVoice,
            readName = this[K_READ_NAME] ?: d.readName,
            readAmount = this[K_READ_AMOUNT] ?: d.readAmount,
            readCurrency = this[K_READ_CURRENCY] ?: d.readCurrency,
            readApp = this[K_READ_APP] ?: d.readApp,
            unknownMode = enumOf(this[K_UNKNOWN_MODE], d.unknownMode),
            speechRate = (this[K_RATE] ?: d.speechRate).coerceIn(0.5f, 2.0f),
            pitch = (this[K_PITCH] ?: d.pitch).coerceIn(0.5f, 2.0f),
            volume = (this[K_VOLUME] ?: d.volume).coerceIn(0.1f, 1.0f),
            voiceName = this[K_VOICE]?.takeIf { it.isNotBlank() },
            audioChannel = enumOf(this[K_CHANNEL], d.audioChannel),
            priorityMode = enumOf(this[K_PRIORITY], d.priorityMode),
            alertSound = this[K_ALERT] ?: d.alertSound,
            vibration = this[K_VIBRATION] ?: d.vibration,
            themeMode = enumOf(this[K_THEME], d.themeMode),
            mutedUntil = this[K_MUTED_UNTIL] ?: 0L,
            monitoredApps = MonitoredAppsCodec.decode(this[K_APPS]),
            customFormats = this[K_FORMATS]?.lines()?.filter { it.isNotBlank() } ?: emptyList(),
        )
    }

    private fun MutablePreferences.write(s: AppSettings) {
        this[K_READER] = s.readerEnabled
        this[K_AUTO_VOICE] = s.autoVoice
        this[K_READ_NAME] = s.readName
        this[K_READ_AMOUNT] = s.readAmount
        this[K_READ_CURRENCY] = s.readCurrency
        this[K_READ_APP] = s.readApp
        this[K_UNKNOWN_MODE] = s.unknownMode.name
        this[K_RATE] = s.speechRate
        this[K_PITCH] = s.pitch
        this[K_VOLUME] = s.volume
        if (s.voiceName == null) remove(K_VOICE) else this[K_VOICE] = s.voiceName
        this[K_CHANNEL] = s.audioChannel.name
        this[K_PRIORITY] = s.priorityMode.name
        this[K_ALERT] = s.alertSound
        this[K_VIBRATION] = s.vibration
        this[K_THEME] = s.themeMode.name
        this[K_MUTED_UNTIL] = s.mutedUntil
        this[K_APPS] = MonitoredAppsCodec.encode(s.monitoredApps)
        this[K_FORMATS] = s.customFormats.joinToString("\n")
    }

    private inline fun <reified E : Enum<E>> enumOf(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    private companion object {
        const val MAX_DISCOVERED = 40
        val K_READER = booleanPreferencesKey("reader_enabled")
        val K_AUTO_VOICE = booleanPreferencesKey("auto_voice")
        val K_READ_NAME = booleanPreferencesKey("read_name")
        val K_READ_AMOUNT = booleanPreferencesKey("read_amount")
        val K_READ_CURRENCY = booleanPreferencesKey("read_currency")
        val K_READ_APP = booleanPreferencesKey("read_app")
        val K_UNKNOWN_MODE = stringPreferencesKey("unknown_mode")
        val K_RATE = floatPreferencesKey("speech_rate")
        val K_PITCH = floatPreferencesKey("pitch")
        val K_VOLUME = floatPreferencesKey("volume")
        val K_VOICE = stringPreferencesKey("voice_name")
        val K_CHANNEL = stringPreferencesKey("audio_channel")
        val K_PRIORITY = stringPreferencesKey("priority_mode")
        val K_ALERT = booleanPreferencesKey("alert_sound")
        val K_VIBRATION = booleanPreferencesKey("vibration")
        val K_THEME = stringPreferencesKey("theme_mode")
        val K_MUTED_UNTIL = longPreferencesKey("muted_until")
        val K_APPS = stringPreferencesKey("monitored_apps")
        val K_FORMATS = stringPreferencesKey("custom_formats")
        val K_DISCOVERED = stringPreferencesKey("discovered_apps")
    }
}
