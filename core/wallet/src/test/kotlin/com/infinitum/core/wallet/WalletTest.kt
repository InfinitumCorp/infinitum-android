package com.infinitum.core.wallet

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletTest {
    @Test
    fun fakeRepositoryEmitsDefaultHoldings() = runTest {
        val balances = FakeWalletRepository().balances().first()
        assertEquals(FakeWalletRepository.DEFAULT_HOLDINGS, balances)
    }

    @Test
    fun totalUsdSumsAllHoldings() = runTest {
        assertEquals(6_630.0, FakeWalletRepository().totalUsd(), 0.0001)
    }

    @Test
    fun totalUsdIsZeroForEmptyWallet() = runTest {
        assertEquals(0.0, FakeWalletRepository(holdings = emptyList()).totalUsd(), 0.0)
    }

    @Test
    fun totalUsdUsesLatestEmission() = runTest {
        val repo = object : WalletRepository {
            override fun balances() = flowOf(
                listOf(TokenBalance("A", "A", 1.0, 10.0)),
                listOf(TokenBalance("A", "A", 1.0, 25.0)),
            )
        }
        assertEquals(25.0, repo.totalUsd(), 0.0)
    }

    @Test
    fun defaultHoldingsHaveDistinctPositiveEntries() {
        val holdings = FakeWalletRepository.DEFAULT_HOLDINGS
        assertEquals(holdings.size, holdings.map { it.symbol }.toSet().size)
        assertTrue(holdings.all { it.amount > 0 && it.fiatValueUsd > 0 })
    }
}
