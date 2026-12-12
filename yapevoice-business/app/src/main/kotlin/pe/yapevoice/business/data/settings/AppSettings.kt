package pe.yapevoice.business.data.settings

/** Tipo de aplicación monitoreada; define la etiqueta que se dice en voz alta. */
enum class AppKind { YAPE, PLIN, OTHER }

/** Aplicación cuyas notificaciones se leen. Se identifica por su paquete Android, nunca por su nombre. */
data class MonitoredApp(
    val packageName: String,
    val name: String,
    val kind: AppKind,
    val enabled: Boolean = true,
) {
    /** Palabra que se pronuncia ("Yape recibido…"). */
    val speechLabel: String
        get() = when (kind) {
            AppKind.YAPE -> "Yape"
            AppKind.PLIN -> "Plin"
            AppKind.OTHER -> name
        }

    companion object {
        private val PACKAGE_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
        fun isValidPackage(value: String): Boolean = PACKAGE_REGEX.matches(value.trim())
    }
}

/** Paquete visto en una notificación (solo nombre de paquete y etiqueta; jamás su contenido). */
data class DiscoveredApp(val packageName: String, val label: String)

enum class ThemeMode(val label: String) { SYSTEM("Automático (sistema)"), LIGHT("Claro"), DARK("Oscuro") }

enum class AudioChannel(val label: String, val hint: String) {
    MEDIA("Multimedia", "Usa el volumen de multimedia"),
    NOTIFICATION("Notificaciones", "Usa el volumen de notificaciones"),
    ALARM("Alarma", "Suena fuerte aunque el teléfono esté en silencio"),
}

/** Qué hacer cuando llega un pago mientras otro se está leyendo. */
enum class PriorityMode(val label: String, val hint: String) {
    QUEUE("En orden de llegada", "El nuevo pago espera su turno"),
    NEWEST_FIRST("El más reciente primero", "El nuevo pago se lee al terminar el mensaje actual"),
    INTERRUPT("Interrumpir al instante", "El nuevo pago corta el mensaje actual; este se repite después"),
}

/** Qué decir cuando la notificación viene de una app monitoreada pero no se entiende. */
enum class UnknownMode(val label: String) {
    READ_ORIGINAL("Leer el texto original"),
    WARN_ONLY("Solo avisar «formato desconocido»"),
    SILENT("No decir nada (solo registrar)"),
}

data class AppSettings(
    val readerEnabled: Boolean = true,
    val autoVoice: Boolean = true,
    val readName: Boolean = true,
    val readAmount: Boolean = true,
    val readCurrency: Boolean = true,
    val readApp: Boolean = true,
    val unknownMode: UnknownMode = UnknownMode.READ_ORIGINAL,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val volume: Float = 1.0f,
    val voiceName: String? = null,
    val audioChannel: AudioChannel = AudioChannel.MEDIA,
    val priorityMode: PriorityMode = PriorityMode.QUEUE,
    val alertSound: Boolean = true,
    val vibration: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Epoch ms hasta el que la voz está silenciada (0 = no silenciada). */
    val mutedUntil: Long = 0L,
    val monitoredApps: List<MonitoredApp> = DEFAULT_APPS,
    /** Expresiones regulares propias del usuario (ver pantalla «Probar analizador»). */
    val customFormats: List<String> = emptyList(),
) {
    fun isMuted(now: Long): Boolean = mutedUntil > now

    companion object {
        /**
         * Paquetes sugeridos. Son editables: la pantalla de ajustes lista los paquetes que realmente
         * publican notificaciones en el teléfono para elegir el correcto.
         */
        val DEFAULT_APPS = listOf(
            MonitoredApp("com.bcp.innovacxion.yapeapp", "Yape", AppKind.YAPE),
            MonitoredApp("pe.com.interbank.mobilebanking", "Interbank", AppKind.OTHER),
            MonitoredApp("com.bbva.nxt_peru", "BBVA", AppKind.OTHER),
        )
    }
}

/** Serialización de la lista de apps monitoreadas (una por línea, campos separados por TAB). */
object MonitoredAppsCodec {
    private const val SEP = '\t'

    fun encode(apps: List<MonitoredApp>): String = apps.joinToString("\n") {
        listOf(it.packageName, it.name.clean(), it.kind.name, if (it.enabled) "1" else "0").joinToString(SEP.toString())
    }

    fun decode(raw: String?): List<MonitoredApp> {
        if (raw == null) return AppSettings.DEFAULT_APPS
        return raw.lines().mapNotNull { line ->
            val p = line.split(SEP)
            if (p.size < 4 || !MonitoredApp.isValidPackage(p[0])) return@mapNotNull null
            val kind = runCatching { AppKind.valueOf(p[2]) }.getOrDefault(AppKind.OTHER)
            MonitoredApp(p[0].trim(), p[1].ifBlank { p[0] }, kind, p[3] == "1")
        }
    }

    private fun String.clean() = replace('\t', ' ').replace('\n', ' ').trim().take(40)
}
