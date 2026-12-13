package app.familyaccounts.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Wallet::class, Category::class, Transaction::class, Loan::class, LoanEntry::class,
        Family::class, Member::class, SyncCursor::class, Fund::class,
    ],
    version = 2,
    exportSchema = true,
    // Keeps everything on the phone, including changes not yet uploaded.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao
    abstract fun syncDao(): SyncDao

    companion object {
        fun create(context: Context, inMemory: Boolean = false): AppDatabase =
            (if (inMemory) Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            else Room.databaseBuilder(context, AppDatabase::class.java, "family-accounts.db"))
                // Versions without a migration above start fresh and reload from Supabase.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
