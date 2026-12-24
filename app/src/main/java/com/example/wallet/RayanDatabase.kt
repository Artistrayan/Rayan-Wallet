package com.example.wallet

import android.content.Context
import androidx.room.ColumnInfo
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
import com.example.qr.ReplayNonceStore
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "wallet_accounts")
data class WalletAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val derivationIndex: Int,
    val address: String,
    val isActive: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val isWatchOnly: Boolean = false
)

@Entity(tableName = "replay_nonces")
data class ReplayNonceEntity(
    @PrimaryKey val key: String,
    val nonce: String,
    val txId: String,
    val seenAtMillis: Long
)

@Entity(tableName = "dapp_sessions")
data class DAppSessionEntity(
    @PrimaryKey val topic: String,
    val dappName: String,
    val dappUrl: String,
    val networkId: String,
    val accountAddress: String,
    val connectedAtMillis: Long
)

@Entity(tableName = "escrow_activity")
data class EscrowActivityEntity(
    @PrimaryKey val escrowId: String,
    val networkId: String,
    val contractAddress: String,
    val counterpartyAddress: String,
    val amountUsdtBaseUnits: String,
    val stateName: String,
    val updatedAtMillis: Long
)

@Dao
interface WalletAccountDao {
    @Query("SELECT * FROM wallet_accounts ORDER BY isActive DESC, derivationIndex ASC")
    fun observeAll(): Flow<List<WalletAccountEntity>>

    @Query("SELECT * FROM wallet_accounts ORDER BY derivationIndex ASC")
    suspend fun getAll(): List<WalletAccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: WalletAccountEntity): Long

    @Query("UPDATE wallet_accounts SET isActive = CASE WHEN id = :activeId THEN 1 ELSE 0 END")
    suspend fun setActive(activeId: Long)

    @Query("UPDATE wallet_accounts SET name = :newName WHERE id = :id")
    suspend fun rename(id: Long, newName: String)

    @Query("DELETE FROM wallet_accounts")
    suspend fun deleteAll()
}

@Dao
interface ReplayNonceDao {
    @Query("SELECT COUNT(*) FROM replay_nonces WHERE nonce = :nonce OR txId = :txId")
    fun countSync(nonce: String, txId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertSync(entity: ReplayNonceEntity)

    @Query("DELETE FROM replay_nonces")
    suspend fun deleteAll()
}

@Dao
interface DAppSessionDao {
    @Query("SELECT * FROM dapp_sessions ORDER BY connectedAtMillis DESC")
    fun observeAll(): Flow<List<DAppSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: DAppSessionEntity)

    @Query("DELETE FROM dapp_sessions WHERE topic = :topic")
    suspend fun revoke(topic: String)

    @Query("DELETE FROM dapp_sessions")
    suspend fun revokeAll()
}

@Dao
interface EscrowActivityDao {
    @Query("SELECT * FROM escrow_activity ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<EscrowActivityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: EscrowActivityEntity)

    @Query("DELETE FROM escrow_activity")
    suspend fun deleteAll()
}

@Database(
    entities = [
        WalletAccountEntity::class,
        ReplayNonceEntity::class,
        DAppSessionEntity::class,
        EscrowActivityEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class RayanDatabase : RoomDatabase() {
    abstract fun accountDao(): WalletAccountDao
    abstract fun replayNonceDao(): ReplayNonceDao
    abstract fun dappSessionDao(): DAppSessionDao
    abstract fun escrowActivityDao(): EscrowActivityDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE wallet_accounts ADD COLUMN isWatchOnly INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var INSTANCE: RayanDatabase? = null

        fun getInstance(context: Context): RayanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RayanDatabase::class.java,
                    "rayan_wallet_local.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}

/**
 * Persistent Room-backed anti-replay store for Cold Wallet QR signing.
 */
class RoomReplayNonceStore(
    private val dao: ReplayNonceDao
) : ReplayNonceStore {
    override fun hasSeen(nonce: String, txId: String): Boolean {
        return dao.countSync(nonce.lowercase(), txId.lowercase()) > 0
    }

    override fun markSeen(nonce: String, txId: String, timestampMillis: Long) {
        val cleanNonce = nonce.lowercase()
        val cleanTxId = txId.lowercase()
        dao.insertSync(
            ReplayNonceEntity(
                key = "$cleanNonce:$cleanTxId",
                nonce = cleanNonce,
                txId = cleanTxId,
                seenAtMillis = timestampMillis
            )
        )
    }
}
