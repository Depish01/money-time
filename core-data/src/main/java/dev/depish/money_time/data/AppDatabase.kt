package dev.depish.money_time.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [TransactionEntity::class, CategoryEntity::class], version = 3, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao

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

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "money_time.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
    }
}
