package com.infinitum.firmwallet

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Result of a rule check. Failures carry a short reason for the UI. */
sealed interface RuleResult<out T> {
    data class Ok<T>(val value: T) : RuleResult<T>
    data class Refused(val reason: String) : RuleResult<Nothing>
}

/** A constant-product (x * y = k) swap quote. Demo pool math only; no chain call is made. */
data class SwapQuote(
    val amountOut: Double,
    val feePaid: Double,
    val priceImpactBps: Int,
)

/**
 * Pure rules for FirmWallet. No network, no keys, no signing.
 * Real DEX routing and transaction signing are out of scope for this test app.
 */
object WalletRules {

    /** Pool fee in basis points (0.30%). */
    const val DEFAULT_FEE_BPS = 30

    /** Largest price impact the demo will quote without a warning, in basis points (5%). */
    const val MAX_IMPACT_BPS = 500

    /** Quotes a swap of [amountIn] against a pool. Refuses bad input and oversized impact. */
    fun quoteSwap(
        reserveIn: Double,
        reserveOut: Double,
        amountIn: Double,
        feeBps: Int = DEFAULT_FEE_BPS,
    ): RuleResult<SwapQuote> {
        // NaN fails every `<=` test, so check it before the range guards: otherwise a NaN
        // reserve would flow into the quote and come back as an Ok result with a NaN amountOut.
        if (reserveIn.isNaN() || reserveOut.isNaN() || reserveIn.isInfinite() || reserveOut.isInfinite()) {
            return RuleResult.Refused("Pool has no liquidity.")
        }
        if (reserveIn <= 0.0 || reserveOut <= 0.0) return RuleResult.Refused("Pool has no liquidity.")
        if (amountIn <= 0.0 || amountIn.isNaN() || amountIn.isInfinite()) {
            return RuleResult.Refused("Enter an amount above zero.")
        }
        if (feeBps !in 0..1_000) return RuleResult.Refused("Fee is out of range.")

        val feeFactor = 1.0 - feeBps / 10_000.0
        val amountInAfterFee = amountIn * feeFactor
        val amountOut = reserveOut * amountInAfterFee / (reserveIn + amountInAfterFee)
        // Impact is measured against the post-fee input, so the pool fee is not counted twice.
        val spot = reserveOut / reserveIn
        val execution = amountOut / amountInAfterFee
        val impact = 1.0 - execution / spot
        // Huge but finite inputs can overflow to Infinity/NaN here; such a quote must not come
        // back as Ok with an impact that `toInt()` and `coerceAtLeast` silently turned into 0.
        if (!amountOut.isFinite() || amountOut <= 0.0 || !spot.isFinite() || !impact.isFinite()) {
            return RuleResult.Refused("Amount is too large or too small for this pool.")
        }
        val impactBps = (impact * 10_000.0).toInt().coerceAtLeast(0)

        if (impactBps > MAX_IMPACT_BPS) {
            return RuleResult.Refused("Price impact ${impactBps / 100.0}% is above the 5% limit. Try a smaller amount.")
        }
        return RuleResult.Ok(
            SwapQuote(
                amountOut = amountOut,
                feePaid = amountIn - amountInAfterFee,
                priceImpactBps = impactBps,
            ),
        )
    }

    /** Checks a send. The fee is taken out of the balance and must still be covered. */
    fun checkSend(
        balance: Double,
        amount: Double,
        networkFee: Double,
        address: String,
    ): RuleResult<Double> {
        if (!isLikelyEvmAddress(address)) return RuleResult.Refused("Address does not look like 0x followed by 40 hex characters.")
        if (amount <= 0.0 || amount.isNaN() || amount.isInfinite()) {
            return RuleResult.Refused("Enter an amount above zero.")
        }
        // NaN fails the `<` comparisons below, so check it explicitly: NaN inputs must be refused,
        // not silently turned into an Ok result carrying a NaN remaining balance.
        if (networkFee.isNaN() || networkFee.isInfinite() || balance.isNaN() || balance.isInfinite()) {
            return RuleResult.Refused("Enter valid amounts.")
        }
        if (networkFee < 0.0) return RuleResult.Refused("Network fee cannot be negative.")
        if (amount + networkFee > balance) return RuleResult.Refused("Balance is too low to cover the amount and the network fee.")
        return RuleResult.Ok(balance - amount - networkFee)
    }

    /** Longest amount text the Send and Swap fields keep. */
    const val MAX_AMOUNT_CHARS = 16

    /**
     * Cleans typed or pasted amount text; [previous] is the field's current text.
     *
     * - A lone comma is a decimal separator (Russian and European keyboards): "0,5" is 0.5, not the
     *   "05" (5 ETH) the old digit filter produced.
     * - Commas next to a dot, or several commas, are thousands separators: "1,000.5" is 1000.5.
     * - A lone comma followed by exactly three digits ("1,000") could mean 1 or 1000, so the edit is
     *   refused and [previous] is kept rather than guessing an amount off by 1000x.
     * - A second decimal point is refused the same way instead of being silently dropped.
     * Only ASCII digits are kept, so the result always parses with toDoubleOrNull.
     */
    fun sanitizeAmountInput(raw: String, previous: String = ""): String {
        val kept = raw.filter { it in '0'..'9' || it == '.' || it == ',' }
        val commas = kept.count { it == ',' }
        val normalized = when {
            commas == 0 -> kept
            kept.contains('.') || commas > 1 -> kept.replace(",", "")
            else -> {
                val after = kept.substringAfter(',')
                if (kept.indexOf(',') > 0 && after.length == 3) return previous
                kept.replace(',', '.')
            }
        }
        if (normalized.count { it == '.' } > 1) return previous
        return normalized.take(MAX_AMOUNT_CHARS)
    }

    /** Format check only. It does not verify the EIP-55 checksum or that the address is live. */
    fun isLikelyEvmAddress(address: String): Boolean =
        Regex("^0x[0-9a-fA-F]{40}$").matches(address.trim())
}

/** Watchlist of token symbols the user follows. Symbols are trimmed, upper-cased and unique. */
class TokenWatchlist(private val initial: List<String> = emptyList()) {

    private val symbols = LinkedHashSet<String>()
    private val revisionState = MutableStateFlow(0)

    /** Ticks after every change to the list, so it can be saved. */
    val revision: StateFlow<Int> = revisionState.asStateFlow()

    init {
        initial.forEach { add(it) }
    }

    fun all(): List<String> = symbols.toList()

    fun add(raw: String): RuleResult<String> {
        val trimmed = raw.trim()
        // Checked before upper-casing too: "ß" would otherwise become the plain-ASCII "SS".
        if (!trimmed.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' } && trimmed.isNotEmpty()) {
            return RuleResult.Refused("Use letters and digits only.")
        }
        val symbol = trimmed.uppercase()
        if (symbol.isEmpty()) return RuleResult.Refused("Symbol cannot be empty.")
        if (symbol.length > MAX_SYMBOL_LENGTH) return RuleResult.Refused("Symbol must be $MAX_SYMBOL_LENGTH characters or fewer.")
        // ASCII only: Unicode letters would let a lookalike such as Cyrillic "ЕТН" sit next to "ETH".
        if (!symbol.all { it in 'A'..'Z' || it in '0'..'9' }) return RuleResult.Refused("Use letters and digits only.")
        if (symbol in symbols) return RuleResult.Refused("$symbol is already on the watchlist.")
        if (symbols.size >= MAX_WATCHED) return RuleResult.Refused("Watchlist is full ($MAX_WATCHED tokens).")
        symbols.add(symbol)
        revisionState.value++
        return RuleResult.Ok(symbol)
    }

    fun remove(raw: String): Boolean =
        symbols.remove(raw.trim().uppercase()).also { removed -> if (removed) revisionState.value++ }

    /** Back to the starting symbols. Called on sign-out so the next person does not see this list. */
    fun reset() = restore(initial)

    /** Replaces the list with a saved one. Each symbol goes through the same checks as [add]. */
    fun restore(saved: List<String>) {
        symbols.clear()
        revisionState.value++
        saved.forEach { add(it) }
    }

    companion object {
        const val MAX_SYMBOL_LENGTH = 12
        const val MAX_WATCHED = 20
    }
}
