package dev.depish.money_time.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchAccountTest {

    private fun account(id: String) = AccountEntity(
        id = id, name = id, icon = "CreditCard", currency = "BYN", openingBalanceMinor = 0,
        sortOrder = 0, updatedAt = 0, deleted = false, synced = true,
    )

    private val card = account("card")
    private val default = account(DefaultAccounts.DEFAULT_ACCOUNT_ID)
    private val cash = account("cash")

    @Test
    fun `the chosen account while it is active`() {
        assertEquals(card, resolveWatchAccount("card", listOf(default, card, cash)))
    }

    @Test
    fun `falls back to the default account, then the first one`() {
        // No choice yet, or the chosen account was archived and is no longer in the active list.
        assertEquals(default, resolveWatchAccount(null, listOf(card, default)))
        assertEquals(default, resolveWatchAccount("archived", listOf(card, default)))
        assertEquals(card, resolveWatchAccount("archived", listOf(card, cash)))
        assertNull(resolveWatchAccount("card", emptyList()))
    }
}
