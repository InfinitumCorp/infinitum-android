package com.infinitum.core.wallet

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** A holding in the wallet. Amounts are display values; no chain integration in this module. */
data class TokenBalance(
    val symbol: String,
    val name: String,
    val amount: Double,
    val fiatValueUsd: Double,
)

/** Wallet surface used by FirmWallet and other commercial apps. Real chain backends plug in later. */
interface WalletRepository {
    /** Emits the current balances. Implementations may re-emit as prices or holdings change. */
    fun balances(): Flow<List<TokenBalance>>

    /** Total fiat value across all holdings. */
    suspend fun totalUsd(): Double = balances().let { flow ->
        var total = 0.0
        flow.collect { list -> total = list.sumOf { it.fiatValueUsd } }
        total
    }
}

/** Fake wallet with fixed demo holdings, used until a real backend is wired. */
class FakeWalletRepository(
    private val holdings: List<TokenBalance> = DEFAULT_HOLDINGS,
    private val latencyMillis: Long = 0L,
) : WalletRepository {

    override fun balances(): Flow<List<TokenBalance>> = flow {
        if (latencyMillis > 0) delay(latencyMillis)
        emit(holdings)
    }

    companion object {
        val DEFAULT_HOLDINGS = listOf(
            TokenBalance(symbol = "ETH", name = "Ether", amount = 1.25, fiatValueUsd = 4_100.0),
            TokenBalance(symbol = "USDC", name = "USD Coin", amount = 850.0, fiatValueUsd = 850.0),
            TokenBalance(symbol = "SOL", name = "Solana", amount = 12.0, fiatValueUsd = 1_680.0),
        )
    }
}
