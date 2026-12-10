package com.infinitum.core.wallet

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class FakeWalletRepositoryTest {

    private val holdings = listOf(
        TokenBalance("ETH", "Ether", 1.25, 4_100.0),
        TokenBalance("USDC", "USD Coin", 850.0, 850.0),
        TokenBalance("SOL", "Solana", 12.0, 1_680.0),
    )

    @Test
    fun totalUsdSumsAllHoldings() = runTest {
        val repo = FakeWalletRepository(holdings)
        assertEquals(6_630.0, repo.totalUsd(), 1e-9)
    }

    @Test
    fun totalUsdReturnsPromptlyOnReEmittingFlow() = runTest {
        // A re-emitting stream must not make totalUsd hang or accumulate across
        // snapshots; it returns the current snapshot value without waiting for the
        // later emissions.
        val live = object : WalletRepository {
            override fun balances() = flow {
                emit(listOf(TokenBalance("ETH", "Ether", 1.0, 1_000.0)))
                delay(1_000)
                emit(listOf(TokenBalance("BTC", "Bitcoin", 0.5, 30_000.0)))
            }
        }
        // Returns immediately on the first snapshot, not the sum of all emissions.
        assertEquals(1_000.0, live.totalUsd(), 1e-9)
    }

    @Test
    fun totalUsdRespectsConfiguredLatency() = runTest {
        val repo = FakeWalletRepository(holdings, latencyMillis = 5)
        assertEquals(6_630.0, repo.totalUsd(), 1e-9)
    }

    @Test
    fun emptyHoldingsYieldZero() = runTest {
        assertEquals(0.0, FakeWalletRepository(emptyList()).totalUsd(), 1e-9)
    }

    @Test
    fun totalUsdSkipsBrokenValues() = runTest {
        val repo = FakeWalletRepository(
            holdings = listOf(
                TokenBalance("A", "A", 1.0, 100.0),
                TokenBalance("B", "B", 1.0, Double.NaN),
                TokenBalance("C", "C", 1.0, Double.POSITIVE_INFINITY),
                TokenBalance("D", "D", 1.0, -50.0),
            ),
        )
        assertEquals(100.0, repo.totalUsd(), 1e-9)
    }

    @Test
    fun totalUsdOverflowIsCapped() {
        val big = TokenBalance("A", "A", 1.0, Double.MAX_VALUE)
        assertEquals(Double.MAX_VALUE, listOf(big, big).totalFiatUsd(), 0.0)
    }

    @Test
    fun totalOfAFlowThatNeverEmitsIsZero() = runTest {
        val empty = object : WalletRepository {
            override fun balances() = flow<List<TokenBalance>> { }
        }
        assertEquals(0.0, empty.totalUsd(), 0.0)
    }
}
