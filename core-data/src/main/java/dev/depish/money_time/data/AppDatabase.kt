package dev.depish.money_time.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TransactionEntity::class,
        CategoryEntity::class,
        AccountEntity::class,
        dev.depish.money_time.rates.ExchangeRateEntity::class,
        dev.depish.money_time.recurring.RecurringPaymentEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun accountDao(): AccountDao
    abstract fun exchangeRateDao(): dev.depish.money_time.rates.ExchangeRateDao
    abstract fun recurringPaymentDao(): dev.depish.money_time.recurring.RecurringPaymentDao

    companion object {
        /** v2 adds the columns the phone/watch sync needs: tombstones, edit time, dial order. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
                // Existing rows have never been edited, so the creation time is their last change.
                db.execSQL("UPDATE transactions SET updatedAt = timestamp")

                db.execSQL("ALTER TABLE categories ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE categories ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE categories ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE categories ADD COLUMN synced INTEGER NOT NULL DEFAULT 0")
                // Categories used to be ordered by rowid; keep that order in the new column.
                db.execSQL("UPDATE categories SET sortOrder = rowid")
            }
        }

        /**
         * v3 stores amounts as whole kopecks (`amountMinor INTEGER`) instead of rubles (`amount REAL`).
         *
         * SQLite cannot change a column's type in place, and `RENAME COLUMN` needs 3.25 while API 29
         * ships 3.22, so the table is rebuilt. The new table must match what Room derives from
         * [TransactionEntity] exactly — including which columns carry a SQL default — or Room's
         * schema validation fails on first open. `synced` has no default, as in v2.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE transactions_new (" +
                        "id TEXT NOT NULL, " +
                        "amountMinor INTEGER NOT NULL, " +
                        "type TEXT NOT NULL, " +
                        "categoryId TEXT NOT NULL, " +
                        "timestamp INTEGER NOT NULL, " +
                        "note TEXT, " +
                        "updatedAt INTEGER NOT NULL DEFAULT 0, " +
                        "deleted INTEGER NOT NULL DEFAULT 0, " +
                        "synced INTEGER NOT NULL, " +
                        "PRIMARY KEY(id))",
                )
                // ROUND, not a plain CAST: 19.99 * 100 is 1998.9999… in floating point.
                db.execSQL(
                    "INSERT INTO transactions_new " +
                        "(id, amountMinor, type, categoryId, timestamp, note, updatedAt, deleted, synced) " +
                        "SELECT id, CAST(ROUND(amount * 100) AS INTEGER), type, categoryId, timestamp, " +
                        "note, updatedAt, deleted, synced FROM transactions",
                )
                db.execSQL("DROP TABLE transactions")
                db.execSQL("ALTER TABLE transactions_new RENAME TO transactions")
            }
        }

        /**
         * v4 adds accounts and transfers. Every existing record moves to the default account, which
         * this migration creates with the same fixed id on the phone and on the watch.
         *
         * `categoryId` turns nullable (a transfer has no category), and SQLite cannot drop NOT NULL
         * in place, so the transactions table is rebuilt once more. As in v3 the definitions must
         * match Room's exactly: only `updatedAt` and `deleted` of transactions carry SQL defaults.
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE accounts (" +
                        "id TEXT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "icon TEXT NOT NULL, " +
                        "currency TEXT NOT NULL, " +
                        "openingBalanceMinor INTEGER NOT NULL, " +
                        "sortOrder INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "deleted INTEGER NOT NULL, " +
                        "synced INTEGER NOT NULL, " +
                        "PRIMARY KEY(id))",
                )
                val default = DefaultAccounts.list().single()
                db.execSQL(
                    "INSERT INTO accounts " +
                        "(id, name, icon, currency, openingBalanceMinor, sortOrder, updatedAt, deleted, synced) " +
                        "VALUES (?, ?, ?, ?, 0, 0, 0, 0, 1)",
                    arrayOf(default.id, default.name, default.icon, default.currency),
                )

                db.execSQL(
                    "CREATE TABLE transactions_new (" +
                        "id TEXT NOT NULL, " +
                        "amountMinor INTEGER NOT NULL, " +
                        "type TEXT NOT NULL, " +
                        "categoryId TEXT, " +
                        "accountId TEXT NOT NULL, " +
                        "toAccountId TEXT, " +
                        "toAmountMinor INTEGER, " +
                        "timestamp INTEGER NOT NULL, " +
                        "note TEXT, " +
                        "updatedAt INTEGER NOT NULL DEFAULT 0, " +
                        "deleted INTEGER NOT NULL DEFAULT 0, " +
                        "synced INTEGER NOT NULL, " +
                        "PRIMARY KEY(id))",
                )
                // Both devices assign the same account here, so nothing needs to be re-synced.
                db.execSQL(
                    "INSERT INTO transactions_new " +
                        "(id, amountMinor, type, categoryId, accountId, toAccountId, toAmountMinor, " +
                        "timestamp, note, updatedAt, deleted, synced) " +
                        "SELECT id, amountMinor, type, categoryId, ?, NULL, NULL, " +
                        "timestamp, note, updatedAt, deleted, synced FROM transactions",
                    arrayOf(default.id),
                )
                db.execSQL("DROP TABLE transactions")
                db.execSQL("ALTER TABLE transactions_new RENAME TO transactions")
            }
        }

        /** v5 adds the exchange rate cache. Nothing to migrate: the phone fetches the rates anew. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE exchange_rates (" +
                        "currency TEXT NOT NULL, " +
                        "scale INTEGER NOT NULL, " +
                        "rate TEXT NOT NULL, " +
                        "date TEXT NOT NULL, " +
                        "fetchedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(currency))",
                )
            }
        }

        /** v6 adds recurring payments: phone-only templates, nothing to migrate. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE recurring_payments (" +
                        "id TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "amountMinor INTEGER NOT NULL, " +
                        "type TEXT NOT NULL, " +
                        "categoryId TEXT NOT NULL, " +
                        "accountId TEXT NOT NULL, " +
                        "`repeat` TEXT NOT NULL, " +
                        "startEpochDay INTEGER NOT NULL, " +
                        "nextIndex INTEGER NOT NULL, " +
                        "notifiedIndex INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "deleted INTEGER NOT NULL, " +
                        "PRIMARY KEY(id))",
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "money_time.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build().also { instance = it }
            }
    }
}
