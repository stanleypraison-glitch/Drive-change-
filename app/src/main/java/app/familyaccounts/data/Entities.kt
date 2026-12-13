package app.familyaccounts.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Rows that sync with Supabase. Each class is both a Room table (on the phone)
 * and the JSON shape of the matching Supabase table.
 *
 * [dirty] is local only: 0 when the row matches the server, otherwise the time
 * of the last local change that still has to be pushed.
 */
interface Syncable {
    val id: String
    val dirty: Long
}

object TxType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    const val TRANSFER = "TRANSFER"
}

object WalletType {
    const val CASH = "CASH"
    const val BANK = "BANK"
    const val UPI = "UPI"
    const val CARD = "CARD"
    const val OTHER = "OTHER"
    val all = listOf(CASH, BANK, UPI, CARD, OTHER)

    fun label(type: String) = when (type) {
        CASH -> "Cash"
        BANK -> "Bank account"
        UPI -> "UPI / wallet app"
        CARD -> "Credit card"
        else -> "Other"
    }

    fun icon(type: String) = when (type) {
        CASH -> "💵"
        BANK -> "🏦"
        UPI -> "📲"
        CARD -> "💳"
        else -> "👛"
    }
}

object LoanDirection {
    /** We gave money; the other person owes us. */
    const val GIVEN = "GIVEN"
    /** We borrowed money; we owe the other person. */
    const val TAKEN = "TAKEN"
}

object LoanEntryKind {
    const val PRINCIPAL = "PRINCIPAL"
    const val REPAYMENT = "REPAYMENT"
}

@Serializable
@Entity(tableName = "wallets")
data class Wallet(
    @PrimaryKey override val id: String,
    @SerialName("family_id") val familyId: String,
    val name: String,
    val type: String,
    @SerialName("opening_balance_minor") val openingBalanceMinor: Long = 0,
    val archived: Boolean = false,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String? = null,
    val deleted: Boolean = false,
    @Transient override val dirty: Long = 0,
) : Syncable

@Serializable
@Entity(tableName = "categories")
data class Category(
    @PrimaryKey override val id: String,
    @SerialName("family_id") val familyId: String,
    val name: String,
    val kind: String,
    val icon: String = "",
    @SerialName("budget_minor") val budgetMinor: Long = 0,
    val archived: Boolean = false,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String? = null,
    val deleted: Boolean = false,
    @Transient override val dirty: Long = 0,
) : Syncable

@Serializable
@Entity(tableName = "transactions")
data class Transaction(
    @PrimaryKey override val id: String,
    @SerialName("family_id") val familyId: String,
    val type: String,
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("wallet_id") val walletId: String,
    @SerialName("to_wallet_id") val toWalletId: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    /** yyyy-MM-dd */
    @SerialName("occurred_on") val occurredOn: String,
    val note: String = "",
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String? = null,
    val deleted: Boolean = false,
    /** Set when this entry is church (or other fund) money rather than the family's own. */
    @SerialName("fund_id") val fundId: String? = null,
    @Transient override val dirty: Long = 0,
) : Syncable

/**
 * Money the family looks after for someone else, such as the church.
 * Entries are transactions with [Transaction.fundId] set:
 * EXPENSE = spent for the fund, INCOME = received from it.
 */
@Serializable
@Entity(tableName = "funds")
data class Fund(
    @PrimaryKey override val id: String,
    @SerialName("family_id") val familyId: String,
    val name: String,
    val archived: Boolean = false,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String? = null,
    val deleted: Boolean = false,
    @Transient override val dirty: Long = 0,
) : Syncable

@Serializable
@Entity(tableName = "loans")
data class Loan(
    @PrimaryKey override val id: String,
    @SerialName("family_id") val familyId: String,
    val person: String,
    val direction: String,
    val note: String = "",
    val closed: Boolean = false,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String? = null,
    val deleted: Boolean = false,
    @Transient override val dirty: Long = 0,
) : Syncable

@Serializable
@Entity(tableName = "loan_entries")
data class LoanEntry(
    @PrimaryKey override val id: String,
    @SerialName("family_id") val familyId: String,
    @SerialName("loan_id") val loanId: String,
    val kind: String,
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("wallet_id") val walletId: String? = null,
    @SerialName("occurred_on") val occurredOn: String,
    val note: String = "",
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String? = null,
    val deleted: Boolean = false,
    @Transient override val dirty: Long = 0,
) : Syncable

/** Pulled from the server only; phones never write these directly. */
@Serializable
@Entity(tableName = "families")
data class Family(
    @PrimaryKey val id: String,
    val name: String,
    @SerialName("invite_code") val inviteCode: String,
)

@Serializable
@Entity(tableName = "members", primaryKeys = ["familyId", "userId"])
data class Member(
    @SerialName("family_id") val familyId: String,
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String,
)

/** How far each table has been pulled from the server (newest updated_at seen). */
@Entity(tableName = "sync_cursors")
data class SyncCursor(
    @PrimaryKey val tableName: String,
    val updatedAt: String,
)

// ----- Query results -----

data class WalletWithBalance(
    @Embedded val wallet: Wallet,
    val balance: Long,
)

data class CategorySpend(
    @Embedded val category: Category,
    val spent: Long,
)

data class TransactionRow(
    @Embedded val tx: Transaction,
    val categoryName: String?,
    val categoryIcon: String?,
    val walletName: String?,
    val toWalletName: String?,
    val createdByName: String?,
    val fundName: String?,
)

/**
 * [balance] is what the fund owes the family: spent for it minus received from it.
 * Negative means the family is holding the fund's money.
 */
data class FundWithBalance(
    @Embedded val fund: Fund,
    val balance: Long,
    val spent: Long,
    val received: Long,
)

data class MonthTotals(
    val income: Long,
    val expense: Long,
)

data class LoanWithTotals(
    @Embedded val loan: Loan,
    val principal: Long,
    val repaid: Long,
) {
    val outstanding: Long get() = (principal - repaid).coerceAtLeast(0)
}

data class LoanEntryRow(
    @Embedded val entry: LoanEntry,
    val walletName: String?,
    val createdByName: String?,
)
