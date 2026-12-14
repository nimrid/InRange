package com.example.data.local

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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tracked_positions")
data class TrackedPositionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val poolAddress: String,
  val dexId: String,
  val dexDisplayName: String,
  val pairName: String,
  val baseMint: String,
  val quoteMint: String,
  val baseSymbol: String,
  val quoteSymbol: String,
  val baseDecimals: Int = 9,
  val quoteDecimals: Int = 6,
  val baseImageUrl: String? = null,
  val quoteImageUrl: String? = null,
  val depositUsd: Double,
  val feeTierBps: Int,
  val entryPairRatio: Double,
  val minPairRatio: Double,
  val maxPairRatio: Double,
  val minLiquidityFloorUsd: Double,
  val maxIlAlertPct: Double,
  val nearEdgeBufferPct: Double = 10.0,
  val alertsEnabled: Boolean = true,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val lastObservedRatio: Double = entryPairRatio,
  val lastObservedReserveUsd: Double = 0.0,
  val lastObservedVolume24h: Double = 0.0,
  val lastCheckedAtMillis: Long = 0L,
  val lastTriggeredAtMillis: Long = 0L,
  val isWatchlist: Boolean = false,
  val isOnChainImported: Boolean = false,
  val positionAddress: String? = null,
  val sourceWalletAddress: String? = null,
  val unclaimedFeesUsd: Double? = null,
  val onChainSyncedAtMillis: Long = 0L,
  val isClosedOnChain: Boolean = false
)

@Entity(tableName = "alert_events")
data class AlertEventEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val positionId: Long,
  val poolAddress: String,
  val pairName: String,
  val dexId: String,
  val baseMint: String,
  val quoteMint: String,
  val severity: String, // CRITICAL, WARNING, INFO
  val alertType: String, // OUT_OF_RANGE_HIGH, OUT_OF_RANGE_LOW, NEAR_EDGE, LIQUIDITY_DRAIN, IL_BREACH
  val headline: String,
  val detail: String,
  val triggeredAtMillis: Long = System.currentTimeMillis(),
  val isRead: Boolean = false
)

@Dao
interface InRangeDao {
  @Query("SELECT * FROM tracked_positions ORDER BY createdAtMillis DESC")
  fun observePositions(): Flow<List<TrackedPositionEntity>>

  @Query("SELECT * FROM tracked_positions WHERE alertsEnabled = 1")
  suspend fun getEnabledPositionsOnce(): List<TrackedPositionEntity>

  @Query("SELECT * FROM tracked_positions")
  suspend fun getAllPositionsOnce(): List<TrackedPositionEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPosition(position: TrackedPositionEntity): Long

  @Query("UPDATE tracked_positions SET alertsEnabled = :enabled WHERE id = :id")
  suspend fun setAlertsEnabled(id: Long, enabled: Boolean)

  @Query(
    """
    UPDATE tracked_positions
    SET lastObservedRatio = :ratio,
        lastObservedReserveUsd = :reserveUsd,
        lastObservedVolume24h = :volume24h,
        lastCheckedAtMillis = :checkedAtMillis
    WHERE id = :id
    """
  )
  suspend fun updateObservedMetrics(
    id: Long,
    ratio: Double,
    reserveUsd: Double,
    volume24h: Double,
    checkedAtMillis: Long
  )

  @Query("UPDATE tracked_positions SET lastTriggeredAtMillis = :triggeredAtMillis WHERE id = :id")
  suspend fun markPositionTriggered(id: Long, triggeredAtMillis: Long)

  @Query("DELETE FROM tracked_positions WHERE id = :id")
  suspend fun deletePositionById(id: Long)

  @Query("SELECT * FROM alert_events ORDER BY triggeredAtMillis DESC LIMIT 50")
  fun observeAlertEvents(): Flow<List<AlertEventEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAlertEvent(event: AlertEventEntity): Long

  @Query("UPDATE alert_events SET isRead = 1 WHERE isRead = 0")
  suspend fun markAllAlertsRead()

  @Query("DELETE FROM alert_events")
  suspend fun clearAllAlerts()
}

@Database(
  entities = [TrackedPositionEntity::class, AlertEventEntity::class],
  version = 4,
  exportSchema = false
)
abstract class InRangeDatabase : RoomDatabase() {
  abstract fun dao(): InRangeDao

  companion object {
    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracked_positions ADD COLUMN isWatchlist INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tracked_positions ADD COLUMN isOnChainImported INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tracked_positions ADD COLUMN positionAddress TEXT")
        db.execSQL("ALTER TABLE tracked_positions ADD COLUMN sourceWalletAddress TEXT")
        db.execSQL("ALTER TABLE tracked_positions ADD COLUMN unclaimedFeesUsd REAL")
        db.execSQL("ALTER TABLE tracked_positions ADD COLUMN onChainSyncedAtMillis INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tracked_positions ADD COLUMN isClosedOnChain INTEGER NOT NULL DEFAULT 0")
      }
    }

    @Volatile
    private var INSTANCE: InRangeDatabase? = null

    fun getInstance(context: Context): InRangeDatabase =
      INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          InRangeDatabase::class.java,
          "inrange_lp.db"
        ).addMigrations(MIGRATION_3_4)
          .fallbackToDestructiveMigration(dropAllTables = true)
          .build()
          .also { INSTANCE = it }
      }
  }
}

class LpPositionRepository(private val dao: InRangeDao) {
  val positions: Flow<List<TrackedPositionEntity>> = dao.observePositions()
  val alertEvents: Flow<List<AlertEventEntity>> = dao.observeAlertEvents()

  suspend fun getEnabledPositionsOnce(): List<TrackedPositionEntity> = dao.getEnabledPositionsOnce()
  suspend fun getAllPositionsOnce(): List<TrackedPositionEntity> = dao.getAllPositionsOnce()
  suspend fun savePosition(position: TrackedPositionEntity): Long = dao.upsertPosition(position)
  suspend fun setAlertsEnabled(id: Long, enabled: Boolean) = dao.setAlertsEnabled(id, enabled)
  suspend fun updateObservedMetrics(
    id: Long,
    ratio: Double,
    reserveUsd: Double,
    volume24h: Double,
    checkedAtMillis: Long
  ) = dao.updateObservedMetrics(id, ratio, reserveUsd, volume24h, checkedAtMillis)

  suspend fun markPositionTriggered(id: Long, triggeredAtMillis: Long) =
    dao.markPositionTriggered(id, triggeredAtMillis)

  suspend fun deletePosition(id: Long) = dao.deletePositionById(id)
  suspend fun logAlert(event: AlertEventEntity): Long = dao.insertAlertEvent(event)
  suspend fun markAllAlertsRead() = dao.markAllAlertsRead()
  suspend fun clearAlerts() = dao.clearAllAlerts()
}
