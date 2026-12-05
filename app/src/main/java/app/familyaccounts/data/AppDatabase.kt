package app.familyaccounts.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Wallet::class, Category::class, Transaction::class, Loan::class, LoanEntry::class, Family::class, Member::class, SyncCursor::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao
    abstract fun syncDao(): SyncDao

    companion object {
        fun create(context: Context, inMemory: Boolean = false): AppDatabase =
            (if (inMemory) Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            else Room.databaseBuilder(context, AppDatabase::class.java, "family-accounts.db"))
                // The phone's copy can always be rebuilt from Supabase, so a schema
                // change simply starts it fresh instead of needing a migration.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
