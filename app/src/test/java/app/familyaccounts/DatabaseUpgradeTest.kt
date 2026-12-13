package app.familyaccounts

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import app.familyaccounts.data.AppDatabase
import app.familyaccounts.data.Fund
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A phone with version 1.0 of the app updates to the church-money version:
 * everything on the phone must survive, including changes not uploaded yet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseUpgradeTest {

    @Test
    fun updatingTheAppKeepsEverythingOnThePhone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.getDatabasePath("family-accounts.db").apply { parentFile?.mkdirs() }

        // Build the database exactly as version 1 of the app left it.
        val schema = Json.parseToJsonElement(
            File("schemas/app.familyaccounts.data.AppDatabase/1.json").readText()
        ).jsonObject["database"]!!.jsonObject
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (entity in schema["entities"]!!.jsonArray) {
                val table = entity.jsonObject["tableName"]!!.jsonPrimitive.content
                db.execSQL(entity.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                entity.jsonObject["indices"]?.jsonArray?.forEach { index ->
                    db.execSQL(index.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
            schema["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL(
                "INSERT INTO wallets (id, familyId, name, type, openingBalanceMinor, archived, createdBy, createdAt, updatedAt, deleted, dirty) " +
                    "VALUES ('w1', 'f1', 'Cash', 'CASH', 100000, 0, 'u1', '2026-12-01T00:00:00Z', NULL, 0, 0)"
            )
            // An expense saved offline that has not reached Supabase yet.
            db.execSQL(
                "INSERT INTO transactions (id, familyId, type, amountMinor, walletId, toWalletId, categoryId, occurredOn, note, createdBy, createdAt, updatedAt, deleted, dirty) " +
                    "VALUES ('t1', 'f1', 'EXPENSE', 25000, 'w1', NULL, NULL, '2026-12-10', 'Offline milk', 'u1', '2026-12-10T08:00:00Z', NULL, 0, 777)"
            )
            db.version = 1
        }

        val db = AppDatabase.create(context)
        try {
            runBlocking {
                val tx = db.appDao().transaction("t1")!!
                assertEquals("Offline milk", tx.note)
                assertNull(tx.fundId)
                assertEquals(777L, db.syncDao().dirtyTransactions().single().dirty)
                assertEquals(1, db.appDao().wallets("f1").first().size)

                // The new church tables work straight away.
                db.syncDao().upsertFunds(listOf(Fund("fu1", "f1", "Church", createdAt = "2026-12-12T00:00:00Z")))
                assertEquals(0L, db.appDao().fundsWithBalance("f1").first().single().balance)
            }
        } finally {
            db.close()
        }
    }
}
