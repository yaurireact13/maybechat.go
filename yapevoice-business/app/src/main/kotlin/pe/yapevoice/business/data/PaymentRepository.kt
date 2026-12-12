package pe.yapevoice.business.data

import kotlinx.coroutines.flow.Flow
import pe.yapevoice.business.data.db.PaymentDao
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.data.db.VoiceStatus
import pe.yapevoice.business.parser.AmountParser
import pe.yapevoice.business.parser.TextNormalizer
import pe.yapevoice.business.service.PaymentStore
import pe.yapevoice.business.util.DateRanges
import java.time.LocalDate

/** Filtro de búsqueda del historial. */
data class HistoryFilter(
    val fromMs: Long? = null,
    val toMs: Long? = null,
    val text: String = "",
)

class PaymentRepository(private val dao: PaymentDao) : PaymentStore {
    override suspend fun insert(payment: PaymentEntity): Long = dao.insert(payment)

    override suspend fun setVoiceStatus(id: Long, status: VoiceStatus) = dao.updateVoiceStatus(id, status)

    fun observeDay(day: LocalDate): Flow<List<PaymentEntity>> {
        val (from, to) = DateRanges.dayRange(day)
        return dao.observeRange(from, to)
    }

    suspend fun getDay(day: LocalDate): List<PaymentEntity> {
        val (from, to) = DateRanges.dayRange(day)
        return dao.getRange(from, to)
    }

    /** El texto se compara con el nombre del remitente; si es un número, también con el importe exacto. */
    fun observeFiltered(filter: HistoryFilter): Flow<List<PaymentEntity>> {
        val raw = filter.text.trim()
        val like = if (raw.isEmpty()) null else escapeLike(TextNormalizer.searchKey(raw)).takeIf { it.isNotEmpty() }
        val cents = if (raw.isEmpty()) null else parseSearchAmount(raw)
        val query = if (like == null && cents != null) "\u0000" else like // sin coincidencia por nombre cuando solo es importe
        return dao.observeFiltered(filter.fromMs, filter.toMs, query, cents)
    }

    fun observeCount(): Flow<Int> = dao.observeCount()

    fun observeLatestRecognized(): Flow<PaymentEntity?> = dao.observeLatestRecognized()

    suspend fun getById(id: Long): PaymentEntity? = dao.getById(id)

    suspend fun delete(id: Long): Boolean = dao.deleteById(id) > 0

    /** Reinserta un registro eliminado (deshacer). Conserva su id. */
    suspend fun restore(payment: PaymentEntity): Boolean = dao.insert(payment) > 0

    suspend fun deleteAll(): Int = dao.deleteAll()

    companion object {
        fun escapeLike(s: String): String = s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

        /** «50», «50.5», «S/ 50.00», «1,200» → céntimos; otro texto → null. */
        fun parseSearchAmount(raw: String): Long? {
            val cleaned = raw.trim().removePrefix("S/").removePrefix("s/").removePrefix("$").trim()
            if (cleaned.isEmpty() || !cleaned.all { it.isDigit() || it == '.' || it == ',' }) return null
            return AmountParser.toCents(cleaned)
        }
    }
}
