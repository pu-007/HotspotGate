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
        SimUsage::class,
        IfaceCounter::class,
    ],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class GateDatabase : RoomDatabase() {

    abstract fun deviceProfiles(): DeviceProfileDao
    abstract fun traffic(): TrafficDao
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

        /**
         * v2 → v3：删掉旧的全局流量上限表。
         *
         * 那个上限按「经热点转发的量」算，跟运营商按整卡计费的口径对不上，
         * 早就被按卡设置的上限取代了，留着只会让两套数字打架。
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS quota_state")
            }
        }

        /** v3 → v4：设备档案记下「这次连接从什么时候开始」，应用重启后连接时长不归零。 */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE device_profiles ADD COLUMN sessionStartAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun get(context: Context): GateDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                GateDatabase::class.java,
                "hotspotgate.db",
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                // 兜底：万一遇到没写迁移的旧库，宁可重建也别让应用起不来
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
                .also { instance = it }
        }
    }
}
