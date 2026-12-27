package dev.anode.core.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import dev.anode.core.engine.BatteryRunStats
import dev.anode.core.engine.CapacityObservation
import dev.anode.core.engine.RunEndReason
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

@Entity(tableName = "battery_runs")
data class BatteryRunEntity(
    @PrimaryKey val runId: Long,
    val startWallClockMs: Long,
    val lastUpdateWallClockMs: Long,
    val endReason: String,
    val isActive: Boolean,
    val totalDischargeMah: Double,
    val percentChargedInRun: Double,
    val learnedCapacityMahInRun: Int?,
    val payloadJson: String,
)

@Entity(tableName = "capacity_observations")
data class CapacityObservationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long,
    val deltaPercent: Int,
    val deltaMah: Double,
    val estimatedFullMah: Int,
)

@Dao
interface BatteryRunDao {
    @Query("SELECT * FROM battery_runs WHERE isActive = 1 LIMIT 1")
    fun observeActiveRun(): Flow<BatteryRunEntity?>

    @Query("SELECT * FROM battery_runs WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveRun(): BatteryRunEntity?

    @Query("SELECT * FROM battery_runs WHERE isActive = 0 ORDER BY lastUpdateWallClockMs DESC LIMIT 1")
    fun observeLastCompletedRun(): Flow<BatteryRunEntity?>

    @Query("SELECT * FROM battery_runs ORDER BY startWallClockMs DESC LIMIT :limit")
    fun observeRecentRuns(limit: Int = 30): Flow<List<BatteryRunEntity>>

    @Query("SELECT COALESCE(SUM(percentChargedInRun), 0.0) FROM battery_runs")
    fun observeTotalPercentCharged(): Flow<Double>

    @Query("SELECT COALESCE(MAX(runId), 0) FROM battery_runs")
    suspend fun getMaxRunId(): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRun(run: BatteryRunEntity)

    @Insert
    suspend fun insertObservation(obs: CapacityObservationEntity)

    @Query("SELECT * FROM capacity_observations ORDER BY timestampMs DESC LIMIT 30")
    fun observeRecentObservations(): Flow<List<CapacityObservationEntity>>
}

@Database(
    entities = [BatteryRunEntity::class, CapacityObservationEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AnodeDatabase : RoomDatabase() {
    abstract fun batteryRunDao(): BatteryRunDao

    companion object {
        @Volatile
        private var instance: AnodeDatabase? = null

        fun getInstance(context: Context): AnodeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AnodeDatabase::class.java,
                    "anode.db",
                ).build().also { instance = it }
            }
        }
    }
}

object RunMapper {
    private val json = Json { ignoreUnknownKeys = true }

    fun toEntity(stats: BatteryRunStats, isActive: Boolean): BatteryRunEntity {
        return BatteryRunEntity(
            runId = stats.runId,
            startWallClockMs = stats.startWallClockMs,
            lastUpdateWallClockMs = stats.lastUpdateWallClockMs,
            endReason = stats.endReason.name,
            isActive = isActive,
            totalDischargeMah = stats.totalDischargeMah,
            percentChargedInRun = stats.percentChargedInRun,
            learnedCapacityMahInRun = stats.learnedCapacityMahInRun,
            payloadJson = json.encodeToString(BatteryRunStats.serializer(), stats),
        )
    }

    fun fromEntity(entity: BatteryRunEntity): BatteryRunStats {
        return runCatching {
            json.decodeFromString(BatteryRunStats.serializer(), entity.payloadJson)
        }.getOrElse {
            BatteryRunStats(
                runId = entity.runId,
                startWallClockMs = entity.startWallClockMs,
                lastUpdateWallClockMs = entity.lastUpdateWallClockMs,
                startLevelPercent = 100,
                currentLevelPercent = 0,
                endReason = RunEndReason.ACTIVE,
            )
        }
    }

    fun toDomain(entity: CapacityObservationEntity): CapacityObservation {
        return CapacityObservation(
            deltaPercent = entity.deltaPercent,
            deltaMah = entity.deltaMah,
        )
    }
}
