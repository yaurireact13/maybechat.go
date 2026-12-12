package pe.yapevoice.business.util

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import pe.yapevoice.business.service.PaymentNotificationListener

/**
 * Atajos a pantallas del sistema para que el usuario conceda lo que Android no permite activar por código.
 * Las pantallas propias de cada fabricante pueden cambiar entre versiones: siempre hay alternativa.
 */
object DeviceGuide {
    private val manufacturer: String = Build.MANUFACTURER.orEmpty().lowercase()

    private fun launch(context: Context, intent: Intent): Boolean = try {
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    fun openNotificationAccess(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 30) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(context, PaymentNotificationListener::class.java).flattenToString(),
            )
            if (launch(context, detail)) return true
        }
        return launch(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openAppDetails(context: Context): Boolean =
        launch(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))

    /** Lista de apps con optimización de batería (no requiere permisos especiales). */
    fun openBatteryOptimization(context: Context): Boolean =
        launch(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) || openAppDetails(context)

    fun openTtsSettings(context: Context): Boolean =
        launch(context, Intent("com.android.settings.TTS_SETTINGS")) ||
            launch(context, Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) ||
            launch(context, Intent(Settings.ACTION_SETTINGS))

    fun openInstallTtsData(context: Context): Boolean =
        launch(context, Intent("android.speech.tts.engine.INSTALL_TTS_DATA")) || openTtsSettings(context)

    fun openSoundSettings(context: Context): Boolean = launch(context, Intent(Settings.ACTION_SOUND_SETTINGS))

    /** Intenta abrir la pantalla de «Inicio automático» del fabricante. @return true si alguna abrió. */
    fun openAutoStart(context: Context): Boolean {
        for ((pkg, cls) in autoStartTargets()) {
            if (launch(context, Intent().setComponent(ComponentName(pkg, cls)))) return true
        }
        return false
    }

    fun hasVendorAutoStart(): Boolean = autoStartTargets().isNotEmpty()

    private fun autoStartTargets(): List<Pair<String, String>> = when {
        "xiaomi" in manufacturer || "redmi" in manufacturer || "poco" in manufacturer ->
            listOf("com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity")
        "huawei" in manufacturer || "honor" in manufacturer ->
            listOf(
                "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
            )
        "oppo" in manufacturer || "realme" in manufacturer || "oneplus" in manufacturer ->
            listOf(
                "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
            )
        "vivo" in manufacturer || "iqoo" in manufacturer ->
            listOf(
                "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
            )
        "asus" in manufacturer ->
            listOf("com.asus.mobilemanager" to "com.asus.mobilemanager.powersaver.PowerSaverSettings")
        else -> emptyList()
    }

    /** Consejo específico del fabricante (texto de ayuda en la guía). */
    fun vendorTip(): String = when {
        "xiaomi" in manufacturer || "redmi" in manufacturer || "poco" in manufacturer ->
            "Xiaomi/Redmi/POCO: Seguridad → Permisos → Inicio automático → activa YAPEVOICE BUSINESS. En Ahorro de batería de la app elige «Sin restricciones». Además, fija la app en Recientes (candado)."
        "samsung" in manufacturer ->
            "Samsung: Ajustes → Batería → Límites de uso en segundo plano → quita YAPEVOICE BUSINESS de «Apps en suspensión» y «Apps en suspensión profunda»."
        "huawei" in manufacturer || "honor" in manufacturer ->
            "Huawei/Honor: Batería → Inicio de aplicaciones → YAPEVOICE BUSINESS → «Gestionar manualmente» y activa las tres opciones."
        "oppo" in manufacturer || "realme" in manufacturer || "oneplus" in manufacturer ->
            "OPPO/Realme/OnePlus: permite «Inicio automático» y «Actividad en segundo plano», y en Batería elige «Permitir actividad en segundo plano»."
        "vivo" in manufacturer || "iqoo" in manufacturer ->
            "vivo/iQOO: Ajustes → Batería → Consumo en segundo plano → YAPEVOICE BUSINESS → «Permitir». Activa también «Inicio automático»."
        "motorola" in manufacturer ->
            "Motorola: Ajustes → Aplicaciones → YAPEVOICE BUSINESS → Batería → «Sin restricciones»."
        "tecno" in manufacturer || "infinix" in manufacturer || "itel" in manufacturer || "transsion" in manufacturer ->
            "TECNO/Infinix/itel: abre el gestor del teléfono (Phone Master) → Inicio automático y permite YAPEVOICE BUSINESS; en Batería elige «Sin restricciones»."
        else ->
            "Ajustes → Aplicaciones → YAPEVOICE BUSINESS → Batería → «Sin restricciones» (o «No optimizar»). Si tu teléfono tiene «Inicio automático», actívalo."
    }

    val deviceName: String get() = "${Build.MANUFACTURER.orEmpty().replaceFirstChar { it.titlecase() }} ${Build.MODEL.orEmpty()}".trim()
}
