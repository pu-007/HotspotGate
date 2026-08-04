package com.hotspotgate.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Converters {
    @TypeConverter
    fun kindToString(kind: DeviceKind): String = kind.name

    @TypeConverter
    fun stringToKind(value: String): DeviceKind =
        runCatching { DeviceKind.valueOf(value) }.getOrDefault(DeviceKind.UNKNOWN)
}

@Database(
    entities = [
        DeviceProfile::class,
        TrafficSample::class,
        QuotaState::class,
        SimUsage::class,
        IfaceCounter::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class GateDatabase : RoomDatabase() {

    abstract fun deviceProfiles(): DeviceProfileDao
    abstract fun traffic(): TrafficDao
    abstract fun quota(): QuotaDao
    abstract fun simUsage(): SimUsageDao
    abstract fun ifaceCounters(): IfaceCounterDao

    companion object {
        @Volatile
        private var instance: GateDatabase? = null

        /**
         * v1 → v2：新增 SIM 用量与接口计数两张表。
         *
         * 这里写迁移而不是直接重建，是因为设备档案里存着用户手改的名字、标签和分组，
         * 那些是丢了就再也回不来的数据。
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS sim_usage (
                        subId INTEGER NOT NULL PRIMARY KEY,
                        periodStartAt INTEGER NOT NULL DEFAULT 0,
                        consumedBytes INTEGER NOT NULL DEFAULT 0,
                        breached INTEGER NOT NULL DEFAULT 0,
                        breachedAt INTEGER NOT NULL DEFAULT 0,
                        quotaEnabled INTEGER NOT NULL DEFAULT 0,
                        limitBytes INTEGER NOT NULL DEFAULT 0,
                        periodType TEXT NOT NULL DEFAULT 'MONTHLY',
                        resetDay INTEGER NOT NULL DEFAULT 1
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS iface_counters (
                        iface TEXT NOT NULL PRIMARY KEY,
                        subId INTEGER NOT NULL DEFAULT -1,
                        lastRx INTEGER NOT NULL DEFAULT 0,
                        lastTx INTEGER NOT NULL DEFAULT 0,
                        updatedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        fun get(context: Context): GateDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                GateDatabase::class.java,
                "hotspotgate.db",
            )
                .addMigrations(MIGRATION_1_2)
                // 兜底：万一遇到没写迁移的旧库，宁可重建也别让应用起不来
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
                .also { instance = it }
        }
    }
}
