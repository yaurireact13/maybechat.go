package pe.yapevoice.business.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.export.CsvExporter
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Compartir y exportar sin permisos de almacenamiento (Intents + FileProvider + Storage Access Framework). */
object ShareHelper {
    fun shareText(context: Context, text: String, subject: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, subject).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun csvFileName(): String =
        "yapevoice_historial_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")) + ".csv"

    /** Escribe el CSV en un archivo elegido por el usuario (documento del sistema). */
    suspend fun writeCsv(context: Context, uri: android.net.Uri, payments: List<PaymentEntity>): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
                    CsvExporter.write(payments, it)
                } != null
            }.getOrDefault(false)
        }

    /** Genera el CSV en la caché y abre el selector «Compartir». */
    suspend fun shareCsv(context: Context, payments: List<PaymentEntity>): Boolean {
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000L }?.forEach { it.delete() }
                File(dir, csvFileName()).also { f -> f.bufferedWriter(Charsets.UTF_8).use { CsvExporter.write(payments, it) } }
            }.getOrNull()
        } ?: return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "YAPEVOICE BUSINESS – historial")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Compartir historial CSV").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
