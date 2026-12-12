package pe.yapevoice.business.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PaymentDao {
    /** Devuelve -1 si ya existía un registro con la misma huella (deduplicación). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(payment: PaymentEntity): Long

    @Query("SELECT * FROM payments WHERE receivedAt >= :from AND receivedAt < :to ORDER BY receivedAt DESC, id DESC")
    fun observeRange(from: Long, to: Long): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments WHERE receivedAt >= :from AND receivedAt < :to ORDER BY receivedAt DESC, id DESC")
    suspend fun getRange(from: Long, to: Long): List<PaymentEntity>

    /**
     * Historial con filtros opcionales. [query] se compara con el nombre (sin tildes, ya escapado para LIKE);
     * [cents] coincide con el importe exacto.
     */
    @Query(
        """
        SELECT * FROM payments
        WHERE (:from IS NULL OR receivedAt >= :from)
          AND (:to IS NULL OR receivedAt < :to)
          AND (:query IS NULL OR senderSearch LIKE '%' || :query || '%' ESCAPE '\' OR (:cents IS NOT NULL AND amountCents = :cents))
        ORDER BY receivedAt DESC, id DESC
        """
    )
    fun observeFiltered(from: Long?, to: Long?, query: String?, cents: Long?): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments WHERE id = :id")
    suspend fun getById(id: Long): PaymentEntity?

    @Query("DELETE FROM payments WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM payments")
    suspend fun deleteAll(): Int

    @Query("UPDATE payments SET voiceStatus = :status WHERE id = :id")
    suspend fun updateVoiceStatus(id: Long, status: VoiceStatus)

    @Query("SELECT * FROM payments ORDER BY receivedAt DESC, id DESC LIMIT 1")
    suspend fun latest(): PaymentEntity?

    @Query("SELECT * FROM payments WHERE status = 'RECOGNIZED' ORDER BY receivedAt DESC, id DESC LIMIT 1")
    fun observeLatestRecognized(): Flow<PaymentEntity?>

    @Query("SELECT COUNT(*) FROM payments")
    fun observeCount(): Flow<Int>
}
