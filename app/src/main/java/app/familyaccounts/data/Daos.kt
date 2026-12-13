package app.familyaccounts.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Columns and joins shared by every query that returns [TransactionRow]. */
private const val ROW_SELECT = """
        SELECT t.*, c.name AS categoryName, c.icon AS categoryIcon, w.name AS walletName,
               tw.name AS toWalletName, m.displayName AS createdByName, fu.name AS fundName
        FROM transactions t
        LEFT JOIN categories c ON c.id = t.categoryId
        LEFT JOIN wallets w ON w.id = t.walletId
        LEFT JOIN wallets tw ON tw.id = t.toWalletId
        LEFT JOIN members m ON m.userId = t.createdBy AND m.familyId = t.familyId
        LEFT JOIN funds fu ON fu.id = t.fundId"""

/** Queries the screens use. Everything is scoped to one family and skips soft-deleted rows. */
@Dao
interface AppDao {

    // ----- Family -----

    @Query("SELECT * FROM families WHERE id = :familyId")
    fun family(familyId: String): Flow<Family?>

    @Query("SELECT * FROM members WHERE familyId = :familyId ORDER BY displayName")
    fun members(familyId: String): Flow<List<Member>>

    // ----- Wallets -----

    @Query(
        """
        SELECT w.*, w.openingBalanceMinor
          + COALESCE((SELECT SUM(CASE WHEN t.type = 'INCOME' THEN t.amountMinor ELSE -t.amountMinor END)
                      FROM transactions t WHERE t.walletId = w.id AND t.deleted = 0), 0)
          + COALESCE((SELECT SUM(t.amountMinor) FROM transactions t
                      WHERE t.toWalletId = w.id AND t.type = 'TRANSFER' AND t.deleted = 0), 0)
          + COALESCE((SELECT SUM(CASE
                        WHEN (l.direction = 'GIVEN' AND e.kind = 'PRINCIPAL')
                          OR (l.direction = 'TAKEN' AND e.kind = 'REPAYMENT') THEN -e.amountMinor
                        ELSE e.amountMinor END)
                      FROM loan_entries e JOIN loans l ON l.id = e.loanId
                      WHERE e.walletId = w.id AND e.deleted = 0 AND l.deleted = 0), 0) AS balance
        FROM wallets w
        WHERE w.familyId = :familyId AND w.deleted = 0
        ORDER BY w.archived, w.createdAt, w.name
        """
    )
    fun walletsWithBalance(familyId: String): Flow<List<WalletWithBalance>>

    @Query("SELECT * FROM wallets WHERE familyId = :familyId AND deleted = 0 ORDER BY archived, createdAt, name")
    fun wallets(familyId: String): Flow<List<Wallet>>

    @Query(
        """
        SELECT (SELECT COUNT(*) FROM transactions WHERE (walletId = :walletId OR toWalletId = :walletId) AND deleted = 0)
             + (SELECT COUNT(*) FROM loan_entries WHERE walletId = :walletId AND deleted = 0)
        """
    )
    suspend fun walletUsage(walletId: String): Int

    // ----- Categories -----

    @Query("SELECT * FROM categories WHERE familyId = :familyId AND deleted = 0 ORDER BY archived, name")
    fun categories(familyId: String): Flow<List<Category>>

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :categoryId AND deleted = 0")
    suspend fun categoryUsage(categoryId: String): Int

    @Query(
        """
        SELECT c.*, COALESCE((SELECT SUM(t.amountMinor) FROM transactions t
            WHERE t.categoryId = c.id AND t.deleted = 0 AND t.type = 'EXPENSE' AND t.fundId IS NULL
              AND t.occurredOn BETWEEN :from AND :to), 0) AS spent
        FROM categories c
        WHERE c.familyId = :familyId AND c.deleted = 0 AND c.kind = 'EXPENSE'
        ORDER BY c.name
        """
    )
    fun expenseCategorySpend(familyId: String, from: String, to: String): Flow<List<CategorySpend>>

    // ----- Transactions -----

    @Query(
        """
        $ROW_SELECT
        WHERE t.familyId = :familyId AND t.deleted = 0 AND t.occurredOn BETWEEN :from AND :to
        ORDER BY t.occurredOn DESC, t.createdAt DESC
        """
    )
    fun transactionRows(familyId: String, from: String, to: String): Flow<List<TransactionRow>>

    @Query(
        """
        $ROW_SELECT
        WHERE t.familyId = :familyId AND t.deleted = 0
        ORDER BY t.occurredOn DESC, t.createdAt DESC
        """
    )
    suspend fun allTransactionRows(familyId: String): List<TransactionRow>

    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN type = 'INCOME' THEN amountMinor END), 0) AS income,
               COALESCE(SUM(CASE WHEN type = 'EXPENSE' THEN amountMinor END), 0) AS expense
        FROM transactions
        WHERE familyId = :familyId AND deleted = 0 AND fundId IS NULL AND occurredOn BETWEEN :from AND :to
        """
    )
    fun monthTotals(familyId: String, from: String, to: String): Flow<MonthTotals>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun transaction(id: String): Transaction?

    // ----- Funds (church money) -----

    @Query(
        """
        SELECT f.*,
          COALESCE((SELECT SUM(t.amountMinor) FROM transactions t
                    WHERE t.fundId = f.id AND t.deleted = 0 AND t.type = 'EXPENSE'), 0) AS spent,
          COALESCE((SELECT SUM(t.amountMinor) FROM transactions t
                    WHERE t.fundId = f.id AND t.deleted = 0 AND t.type = 'INCOME'), 0) AS received,
          COALESCE((SELECT SUM(CASE WHEN t.type = 'EXPENSE' THEN t.amountMinor ELSE -t.amountMinor END)
                    FROM transactions t WHERE t.fundId = f.id AND t.deleted = 0), 0) AS balance
        FROM funds f
        WHERE f.familyId = :familyId AND f.deleted = 0
        ORDER BY f.archived, f.createdAt, f.name
        """
    )
    fun fundsWithBalance(familyId: String): Flow<List<FundWithBalance>>

    @Query(
        """
        SELECT f.*,
          COALESCE((SELECT SUM(t.amountMinor) FROM transactions t
                    WHERE t.fundId = f.id AND t.deleted = 0 AND t.type = 'EXPENSE'), 0) AS spent,
          COALESCE((SELECT SUM(t.amountMinor) FROM transactions t
                    WHERE t.fundId = f.id AND t.deleted = 0 AND t.type = 'INCOME'), 0) AS received,
          COALESCE((SELECT SUM(CASE WHEN t.type = 'EXPENSE' THEN t.amountMinor ELSE -t.amountMinor END)
                    FROM transactions t WHERE t.fundId = f.id AND t.deleted = 0), 0) AS balance
        FROM funds f WHERE f.id = :fundId
        """
    )
    fun fundWithBalance(fundId: String): Flow<FundWithBalance?>

    @Query(
        """
        $ROW_SELECT
        WHERE t.fundId = :fundId AND t.deleted = 0
        ORDER BY t.occurredOn DESC, t.createdAt DESC
        """
    )
    fun fundTransactionRows(fundId: String): Flow<List<TransactionRow>>

    @Query("SELECT * FROM funds WHERE familyId = :familyId AND deleted = 0 ORDER BY archived, createdAt, name")
    fun funds(familyId: String): Flow<List<Fund>>

    @Query("SELECT * FROM funds WHERE id = :id") suspend fun fund(id: String): Fund?

    @Query("SELECT COUNT(*) FROM transactions WHERE fundId = :fundId AND deleted = 0")
    suspend fun fundUsage(fundId: String): Int

    // ----- Loans -----

    @Query(
        """
        SELECT l.*,
          COALESCE((SELECT SUM(e.amountMinor) FROM loan_entries e
                    WHERE e.loanId = l.id AND e.deleted = 0 AND e.kind = 'PRINCIPAL'), 0) AS principal,
          COALESCE((SELECT SUM(e.amountMinor) FROM loan_entries e
                    WHERE e.loanId = l.id AND e.deleted = 0 AND e.kind = 'REPAYMENT'), 0) AS repaid
        FROM loans l
        WHERE l.familyId = :familyId AND l.deleted = 0
        ORDER BY l.closed, l.createdAt DESC
        """
    )
    fun loansWithTotals(familyId: String): Flow<List<LoanWithTotals>>

    @Query(
        """
        SELECT l.*,
          COALESCE((SELECT SUM(e.amountMinor) FROM loan_entries e
                    WHERE e.loanId = l.id AND e.deleted = 0 AND e.kind = 'PRINCIPAL'), 0) AS principal,
          COALESCE((SELECT SUM(e.amountMinor) FROM loan_entries e
                    WHERE e.loanId = l.id AND e.deleted = 0 AND e.kind = 'REPAYMENT'), 0) AS repaid
        FROM loans l WHERE l.id = :loanId
        """
    )
    fun loanWithTotals(loanId: String): Flow<LoanWithTotals?>

    @Query(
        """
        SELECT e.*, w.name AS walletName, m.displayName AS createdByName
        FROM loan_entries e
        LEFT JOIN wallets w ON w.id = e.walletId
        LEFT JOIN members m ON m.userId = e.createdBy AND m.familyId = e.familyId
        WHERE e.loanId = :loanId AND e.deleted = 0
        ORDER BY e.occurredOn DESC, e.createdAt DESC
        """
    )
    fun loanEntries(loanId: String): Flow<List<LoanEntryRow>>

    @Query("SELECT * FROM loans WHERE id = :id")
    suspend fun loan(id: String): Loan?

    @Query("SELECT * FROM loan_entries WHERE id = :id")
    suspend fun loanEntry(id: String): LoanEntry?

    @Query("SELECT * FROM loan_entries WHERE loanId = :loanId AND deleted = 0")
    suspend fun loanEntriesOf(loanId: String): List<LoanEntry>

    // ----- Local writes (the repository marks rows dirty before saving) -----

    @Upsert suspend fun upsertWallet(row: Wallet)
    @Upsert suspend fun upsertCategory(row: Category)
    @Upsert suspend fun upsertFund(row: Fund)
    @Upsert suspend fun upsertTransaction(row: Transaction)
    @Upsert suspend fun upsertLoan(row: Loan)
    @Upsert suspend fun upsertLoanEntry(row: LoanEntry)
    @Upsert suspend fun upsertLoanEntries(rows: List<LoanEntry>)

    @Query("SELECT * FROM wallets WHERE id = :id") suspend fun wallet(id: String): Wallet?
    @Query("SELECT * FROM categories WHERE id = :id") suspend fun category(id: String): Category?
}

/** Low-level access used only by the sync engine. */
@Dao
interface SyncDao {
    @Query("SELECT * FROM wallets WHERE dirty != 0") suspend fun dirtyWallets(): List<Wallet>
    @Query("SELECT * FROM categories WHERE dirty != 0") suspend fun dirtyCategories(): List<Category>
    @Query("SELECT * FROM funds WHERE dirty != 0") suspend fun dirtyFunds(): List<Fund>
    @Query("SELECT * FROM transactions WHERE dirty != 0") suspend fun dirtyTransactions(): List<Transaction>
    @Query("SELECT * FROM loans WHERE dirty != 0") suspend fun dirtyLoans(): List<Loan>
    @Query("SELECT * FROM loan_entries WHERE dirty != 0") suspend fun dirtyLoanEntries(): List<LoanEntry>

    @Query("UPDATE wallets SET dirty = 0 WHERE id = :id AND dirty = :dirty") suspend fun cleanWallet(id: String, dirty: Long)
    @Query("UPDATE categories SET dirty = 0 WHERE id = :id AND dirty = :dirty") suspend fun cleanCategory(id: String, dirty: Long)
    @Query("UPDATE funds SET dirty = 0 WHERE id = :id AND dirty = :dirty") suspend fun cleanFund(id: String, dirty: Long)
    @Query("UPDATE transactions SET dirty = 0 WHERE id = :id AND dirty = :dirty") suspend fun cleanTransaction(id: String, dirty: Long)
    @Query("UPDATE loans SET dirty = 0 WHERE id = :id AND dirty = :dirty") suspend fun cleanLoan(id: String, dirty: Long)
    @Query("UPDATE loan_entries SET dirty = 0 WHERE id = :id AND dirty = :dirty") suspend fun cleanLoanEntry(id: String, dirty: Long)

    @Query("SELECT dirty FROM wallets WHERE id = :id") suspend fun walletDirty(id: String): Long?
    @Query("SELECT dirty FROM categories WHERE id = :id") suspend fun categoryDirty(id: String): Long?
    @Query("SELECT dirty FROM funds WHERE id = :id") suspend fun fundDirty(id: String): Long?
    @Query("SELECT dirty FROM transactions WHERE id = :id") suspend fun transactionDirty(id: String): Long?
    @Query("SELECT dirty FROM loans WHERE id = :id") suspend fun loanDirty(id: String): Long?
    @Query("SELECT dirty FROM loan_entries WHERE id = :id") suspend fun loanEntryDirty(id: String): Long?

    @Upsert suspend fun upsertWallets(rows: List<Wallet>)
    @Upsert suspend fun upsertCategories(rows: List<Category>)
    @Upsert suspend fun upsertFunds(rows: List<Fund>)
    @Upsert suspend fun upsertTransactions(rows: List<Transaction>)
    @Upsert suspend fun upsertLoans(rows: List<Loan>)
    @Upsert suspend fun upsertLoanEntries(rows: List<LoanEntry>)
    @Upsert suspend fun upsertFamilies(rows: List<Family>)

    @Query("SELECT updatedAt FROM sync_cursors WHERE tableName = :table") suspend fun cursor(table: String): String?
    @Upsert suspend fun setCursor(cursor: SyncCursor)

    @Query("DELETE FROM members WHERE familyId = :familyId") suspend fun clearMembers(familyId: String)
    @Upsert suspend fun upsertMembers(rows: List<Member>)

    @Query(
        """
        SELECT (SELECT COUNT(*) FROM wallets WHERE dirty != 0) + (SELECT COUNT(*) FROM categories WHERE dirty != 0)
             + (SELECT COUNT(*) FROM transactions WHERE dirty != 0) + (SELECT COUNT(*) FROM loans WHERE dirty != 0)
             + (SELECT COUNT(*) FROM loan_entries WHERE dirty != 0) + (SELECT COUNT(*) FROM funds WHERE dirty != 0)
        """
    )
    fun pendingCount(): Flow<Int>
}
