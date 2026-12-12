package pe.yapevoice.business.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter
    fun fromProcessStatus(value: ProcessStatus): String = value.name

    @TypeConverter
    fun toProcessStatus(value: String): ProcessStatus =
        runCatching { ProcessStatus.valueOf(value) }.getOrDefault(ProcessStatus.UNKNOWN_FORMAT)

    @TypeConverter
    fun fromVoiceStatus(value: VoiceStatus): String = value.name

    @TypeConverter
    fun toVoiceStatus(value: String): VoiceStatus =
        runCatching { VoiceStatus.valueOf(value) }.getOrDefault(VoiceStatus.SKIPPED)
}

@Database(entities = [PaymentEntity::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun paymentDao(): PaymentDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "yapevoice.db").build()
    }
}
