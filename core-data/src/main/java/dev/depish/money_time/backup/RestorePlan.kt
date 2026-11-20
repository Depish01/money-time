package dev.depish.money_time.backup

import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity

/**
 * What restoring a backup would change. Restoring merges rather than replaces, by the same
 * last-write-wins rule as the sync: a row from the file is taken only when this device does not
 * have it or has an older edit of it. So restoring the wrong file, or the same file twice, never
 * loses anything — the second time the plan is simply empty.
 *
 * The counts describe live records for the confirmation dialog; [accounts], [categories] and
 * [transactions] are the rows to write.
 */
class RestorePlan(
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val transactionsAdded: Int,
    val transactionsUpdated: Int,
    val categoriesAdded: Int,
    val categoriesUpdated: Int,
    val accountsAdded: Int,
    val accountsUpdated: Int,
) {
    val isEmpty: Boolean get() = accounts.isEmpty() && categories.isEmpty() && transactions.isEmpty()

    companion object {
        fun of(
            contents: BackupContents,
            localAccounts: List<AccountEntity>,
            localCategories: List<CategoryEntity>,
            localTransactions: List<TransactionEntity>,
        ): RestorePlan {
            // Archived accounts and categories are not tombstones: old transactions still need them
            // for their name, icon and currency, so they are restored even onto a device that never
            // had them.
            val accountMerge = merge(
                contents.accounts, localAccounts, { it.id }, { it.updatedAt }, { it.deleted },
                sameContent = { a, b -> a.copy(updatedAt = 0, synced = false) == b.copy(updatedAt = 0, synced = false) },
                keepAbsentDeleted = true,
            )
            val categoryMerge = merge(
                contents.categories, localCategories, { it.id }, { it.updatedAt }, { it.deleted },
                sameContent = { a, b -> a.copy(updatedAt = 0, synced = false) == b.copy(updatedAt = 0, synced = false) },
                keepAbsentDeleted = true,
            )
            val transactionMerge = merge(
                contents.transactions, localTransactions, { it.id }, { it.updatedAt }, { it.deleted },
                sameContent = { a, b -> a.copy(updatedAt = 0, synced = false) == b.copy(updatedAt = 0, synced = false) },
                keepAbsentDeleted = false,
            )
            return RestorePlan(
                accounts = accountMerge.winners,
                categories = categoryMerge.winners,
                transactions = transactionMerge.winners,
                transactionsAdded = transactionMerge.added,
                transactionsUpdated = transactionMerge.updated,
                categoriesAdded = categoryMerge.added,
                categoriesUpdated = categoryMerge.updated,
                accountsAdded = accountMerge.added,
                accountsUpdated = accountMerge.updated,
            )
        }

        private class Merge<T>(val winners: List<T>, val added: Int, val updated: Int)

        private fun <T> merge(
            incoming: List<T>,
            local: List<T>,
            id: (T) -> String,
            updatedAt: (T) -> Long,
            deleted: (T) -> Boolean,
            sameContent: (T, T) -> Boolean,
            keepAbsentDeleted: Boolean,
        ): Merge<T> {
            val localById = local.associateBy(id)
            var added = 0
            var updated = 0
            val winners = incoming.filter { row ->
                val current = localById[id(row)]
                when {
                    // A transaction this device never had and that was deleted anyway: nothing to restore.
                    current == null && deleted(row) -> keepAbsentDeleted
                    current == null -> true.also { added++ }
                    // Newer but identical — typically a seed, stamped differently on each install.
                    // Writing it would change nothing, and counting it would make the confirmation
                    // dialog promise changes that are not there.
                    sameContent(row, current) -> false
                    // Ties keep the local row, which also makes a second restore a no-op.
                    updatedAt(row) > updatedAt(current) -> true.also { updated++ }
                    else -> false
                }
            }
            return Merge(winners, added, updated)
        }
    }
}
