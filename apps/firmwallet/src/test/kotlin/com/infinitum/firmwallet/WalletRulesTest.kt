package com.infinitum.firmwallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletRulesTest {

    private val addr = "0x1111111111111111111111111111111111111111"

    @Test
    fun swapQuoteOnDeepPoolHasSmallImpact() {
        val r = WalletRules.quoteSwap(reserveIn = 1_000_000.0, reserveOut = 1_000_000.0, amountIn = 100.0)
        val ok = r as RuleResult.Ok
        assertTrue(ok.value.amountOut > 99.0 && ok.value.amountOut < 100.0)
        assertTrue(ok.value.priceImpactBps <= 1)
        assertEquals(0.3, ok.value.feePaid, 1e-9)
    }

    @Test
    fun swapRefusesEmptyPool() {
        val r = WalletRules.quoteSwap(0.0, 10.0, 1.0)
        assertTrue(r is RuleResult.Refused)
    }

    @Test
    fun swapRefusesZeroOrNegativeAmount() {
        assertTrue(WalletRules.quoteSwap(10.0, 10.0, 0.0) is RuleResult.Refused)
        assertTrue(WalletRules.quoteSwap(10.0, 10.0, -1.0) is RuleResult.Refused)
        assertTrue(WalletRules.quoteSwap(10.0, 10.0, Double.NaN) is RuleResult.Refused)
        assertTrue(WalletRules.quoteSwap(10.0, 10.0, Double.POSITIVE_INFINITY) is RuleResult.Refused)
    }

    @Test
    fun swapRefusesNaNOrInfiniteReserves() {
        // NaN passes every <= comparison, so it must be refused explicitly rather than
        // yielding an Ok quote with a NaN amountOut.
        assertTrue(WalletRules.quoteSwap(Double.NaN, 10.0, 1.0) is RuleResult.Refused)
        assertTrue(WalletRules.quoteSwap(10.0, Double.NaN, 1.0) is RuleResult.Refused)
        assertTrue(WalletRules.quoteSwap(Double.POSITIVE_INFINITY, 10.0, 1.0) is RuleResult.Refused)
        assertTrue(WalletRules.quoteSwap(10.0, Double.NEGATIVE_INFINITY, 1.0) is RuleResult.Refused)
    }

    @Test
    fun swapRefusesLargePriceImpact() {
        // Selling half the pool moves the price far more than 5%.
        val r = WalletRules.quoteSwap(reserveIn = 100.0, reserveOut = 100.0, amountIn = 50.0)
        assertTrue(r is RuleResult.Refused)
    }

    @Test
    fun zeroFeeQuoteIsFeeFree() {
        val ok = WalletRules.quoteSwap(1_000_000.0, 1_000_000.0, 10.0, feeBps = 0) as RuleResult.Ok
        assertEquals(0.0, ok.value.feePaid, 1e-12)
    }

    @Test
    fun sendLeavesBalanceAfterAmountAndFee() {
        val ok = WalletRules.checkSend(balance = 2.0, amount = 1.5, networkFee = 0.1, address = addr) as RuleResult.Ok
        assertEquals(0.4, ok.value, 1e-9)
    }

    @Test
    fun sendRefusesWhenFeeNotCovered() {
        val r = WalletRules.checkSend(balance = 1.0, amount = 0.95, networkFee = 0.1, address = addr)
        assertTrue(r is RuleResult.Refused)
    }

    @Test
    fun sendAllowsExactlyBalanceWithFeeAndLeavesZero() {
        val ok = WalletRules.checkSend(balance = 1.0, amount = 0.5, networkFee = 0.5, address = addr) as RuleResult.Ok
        assertEquals(0.0, ok.value, 1e-12)
    }

    @Test
    fun sendRefusesZeroNaNAndNegativeAmounts() {
        assertTrue(WalletRules.checkSend(1.0, 0.0, 0.0, addr) is RuleResult.Refused)
        assertTrue(WalletRules.checkSend(1.0, Double.NaN, 0.0, addr) is RuleResult.Refused)
        assertTrue(WalletRules.checkSend(1.0, -0.5, 0.0, addr) is RuleResult.Refused)
        assertTrue(WalletRules.checkSend(1.0, Double.POSITIVE_INFINITY, 0.0, addr) is RuleResult.Refused)
    }

    @Test
    fun sendRefusesNaNOrInfiniteFeeAndBalance() {
        // NaN/Infinity slip past range comparisons, so they must be refused explicitly.
        assertTrue(WalletRules.checkSend(1.0, 0.1, Double.NaN, addr) is RuleResult.Refused)
        assertTrue(WalletRules.checkSend(Double.NaN, 0.1, 0.0, addr) is RuleResult.Refused)
        assertTrue(WalletRules.checkSend(1.0, 0.1, Double.POSITIVE_INFINITY, addr) is RuleResult.Refused)
        assertTrue(WalletRules.checkSend(Double.NEGATIVE_INFINITY, 0.1, 0.0, addr) is RuleResult.Refused)
    }

    @Test
    fun sendRefusesNegativeNetworkFee() {
        assertTrue(WalletRules.checkSend(1.0, 0.1, -0.01, addr) is RuleResult.Refused)
    }

    @Test
    fun sendRefusesBadAddress() {
        assertFalse(WalletRules.isLikelyEvmAddress("0x123"))
        assertFalse(WalletRules.isLikelyEvmAddress("1111111111111111111111111111111111111111111"))
        assertTrue(WalletRules.isLikelyEvmAddress("  $addr  "))
        assertTrue(WalletRules.checkSend(1.0, 0.1, 0.0, "nope") is RuleResult.Refused)
    }

    @Test
    fun watchlistNormalisesAndRejectsDuplicates() {
        val w = TokenWatchlist()
        assertEquals("ETH", (w.add("  eth ") as RuleResult.Ok).value)
        assertTrue(w.add("ETH") is RuleResult.Refused)
        assertEquals(listOf("ETH"), w.all())
    }

    @Test
    fun watchlistRejectsBadSymbols() {
        val w = TokenWatchlist()
        assertTrue(w.add("   ") is RuleResult.Refused)
        assertTrue(w.add("A".repeat(13)) is RuleResult.Refused)
        assertTrue(w.add("US-DC") is RuleResult.Refused)
    }

    @Test
    fun watchlistCapsAtMaximum() {
        val w = TokenWatchlist()
        repeat(TokenWatchlist.MAX_WATCHED) { w.add("T$it") }
        assertTrue(w.add("EXTRA") is RuleResult.Refused)
        assertEquals(TokenWatchlist.MAX_WATCHED, w.all().size)
    }

    @Test
    fun watchlistResetRestoresTheStartingSymbols() {
        val w = TokenWatchlist(listOf("eth", "sol"))
        w.add("PEPE")
        w.remove("ETH")
        w.reset()
        assertEquals(listOf("ETH", "SOL"), w.all())
    }

    @Test
    fun watchlistRemove() {
        val w = TokenWatchlist(listOf("sol", "eth"))
        assertTrue(w.remove("SOL"))
        assertFalse(w.remove("SOL"))
        assertEquals(listOf("ETH"), w.all())
    }

    @Test
    fun swapRefusesQuoteThatOverflows() {
        assertTrue(WalletRules.quoteSwap(1e200, 1e200, 1e200) is RuleResult.Refused)
        assertTrue(WalletRules.quoteSwap(1e300, 1e300, 1e10) is RuleResult.Refused)
    }

    @Test
    fun watchlistRefusesNonAsciiLookalikes() {
        val w = TokenWatchlist(listOf("ETH"))
        assertTrue(w.add("ЕТН") is RuleResult.Refused) // Cyrillic lookalike of ETH
        assertTrue(w.add("ＡＢＣ") is RuleResult.Refused) // fullwidth ABC
        assertTrue(w.add("straße") is RuleResult.Refused)
        assertTrue(w.add("usdc") is RuleResult.Ok)
        assertEquals(listOf("ETH", "USDC"), w.all())
    }

    @Test
    fun amountInputKeepsCommaAsDecimalSeparator() {
        assertEquals("0.5", WalletRules.sanitizeAmountInput("0,5"))
        assertEquals("1.25", WalletRules.sanitizeAmountInput("1.25"))
        assertEquals("12.5", WalletRules.sanitizeAmountInput("12,5"))
        // Arabic-Indic digits, spaces and letters are dropped; the result always parses.
        assertEquals("3", WalletRules.sanitizeAmountInput("٣ 3 ETH"))
        assertEquals(WalletRules.MAX_AMOUNT_CHARS, WalletRules.sanitizeAmountInput("9".repeat(40)).length)
    }

    @Test
    fun amountInputTreatsGroupingCommasAsThousandsAndRefusesAmbiguity() {
        assertEquals("1000.5", WalletRules.sanitizeAmountInput("1,000.5"))
        assertEquals("1000000", WalletRules.sanitizeAmountInput("1,000,000"))
        // "1,000" could be 1 or 1000: the edit is refused and the previous text stays.
        assertEquals("1", WalletRules.sanitizeAmountInput("1,000", previous = "1"))
        assertEquals(".000", WalletRules.sanitizeAmountInput(",000"))
        // A second decimal point is refused, not silently merged ("1.5" + "." stays "1.5").
        assertEquals("1.5", WalletRules.sanitizeAmountInput("1.5.", previous = "1.5"))
        assertEquals("1.5", WalletRules.sanitizeAmountInput("1.,5", previous = "1."))
    }
}
