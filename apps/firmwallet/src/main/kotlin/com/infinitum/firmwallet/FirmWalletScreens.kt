package com.infinitum.firmwallet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumListRow
import com.infinitum.core.designsystem.InfinitumMetricCard
import com.infinitum.core.designsystem.InfinitumSecondaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap
import com.infinitum.core.wallet.TokenBalance
import com.infinitum.core.wallet.WalletRepository
import com.infinitum.core.wallet.totalFiatUsd

/** Demo network fee for an ETH send, in ETH. Not a live gas estimate. */
private const val DEMO_NETWORK_FEE_ETH = 0.0021

@Composable
fun WalletScreen(wallet: WalletRepository) {
    // One flow per repository, not a new one (and a new collection) on every recomposition.
    val balances by remember(wallet) { wallet.balances() }.collectAsState(initial = emptyList())
    // totalFiatUsd leaves out NaN, infinite or negative values from a broken price feed, which a plain
    // sum would turn into a "$NaN" or negative total; Metatron's dashboard already uses it.
    val total = balances.totalFiatUsd()
    var showSend by rememberSaveable { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Wallet")
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfinitumMetricCard(
                label = "Total value",
                value = "$%,.2f".format(total),
                caption = "Demo holdings. No chain connected.",
            )
            InfinitumSecondaryButton(
                text = if (showSend) "Hide send" else "Send ETH",
                onClick = { showSend = !showSend },
            )
            if (showSend) {
                SendForm(ethBalance = balances.firstOrNull { it.symbol == "ETH" }?.amount ?: 0.0)
            }
        }
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
            itemsIndexed(balances, key = { index, it -> "$index-${it.symbol}" }) { _, token: TokenBalance ->
                InfinitumListRow(
                    title = "${token.symbol} · ${token.name}",
                    subtitle = "%,.4f ${token.symbol}".format(token.amount),
                    trailing = "$%,.2f".format(token.fiatValueUsd),
                )
                InfinitumDivider()
            }
        }
    }
}

/**
 * Review-only send form. It runs [WalletRules.checkSend] and shows the result.
 * Nothing is signed, broadcast or stored.
 */
@Composable
fun SendForm(ethBalance: Double) {
    var amountText by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var review by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Demo send. Review only: nothing is signed or broadcast.",
            color = InfinitumColors.Slate,
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = amountText,
            onValueChange = { amountText = WalletRules.sanitizeAmountInput(it, amountText) },
            label = { Text("Amount in ETH") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = address,
            onValueChange = { address = it.take(42) },
            label = { Text("Recipient 0x address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                review = when (val r = WalletRules.checkSend(
                    balance = ethBalance,
                    amount = amountText.toDoubleOrNull() ?: 0.0,
                    networkFee = DEMO_NETWORK_FEE_ETH,
                    address = address,
                )) {
                    is RuleResult.Ok -> "Valid. %.6f ETH would remain after the demo fee. Not sent.".format(r.value)
                    is RuleResult.Refused -> r.reason
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = InfinitumColors.Ink),
        ) { Text("Review send", color = InfinitumColors.PaperRaised) }
        review?.let { Text(text = it, color = InfinitumColors.Slate, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** Demo pool reserves. Real DEX pool data is not read in this test app. */
private const val DEMO_RESERVE_IN = 1_000.0
private const val DEMO_RESERVE_OUT = 2_000_000.0

@Composable
fun SwapScreen() {
    var input by rememberSaveable { mutableStateOf("") }
    val amount = input.toDoubleOrNull() ?: 0.0
    val result = if (input.isBlank()) null else WalletRules.quoteSwap(DEMO_RESERVE_IN, DEMO_RESERVE_OUT, amount)

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfinitumTopBar(title = "Swap")
        Text(
            text = "Demo pool: ETH to USDC, 0.30% fee. Quotes only. Nothing is sent or signed.",
            color = InfinitumColors.Slate,
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = input,
            onValueChange = { input = WalletRules.sanitizeAmountInput(it, input) },
            label = { Text("Amount in ETH") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        when (val r = result) {
            null -> Text("Enter an amount to see a quote.", color = InfinitumColors.Slate)
            is RuleResult.Refused -> Text(r.reason, color = InfinitumColors.Accent)
            is RuleResult.Ok -> {
                InfinitumMetricCard(
                    label = "You receive",
                    value = "%,.2f USDC".format(r.value.amountOut),
                    caption = "Fee %.4f ETH · impact %.2f%%".format(r.value.feePaid, r.value.priceImpactBps / 100.0),
                )
            }
        }
    }
}

@Composable
fun TokensScreen(watchlist: TokenWatchlist) {
    var symbols by remember { mutableStateOf(watchlist.all()) }
    var draft by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Tokens")
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(TokenWatchlist.MAX_SYMBOL_LENGTH + 1) },
                    label = { Text("Add symbol") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        when (val r = watchlist.add(draft)) {
                            is RuleResult.Ok -> {
                                message = "Added ${r.value}."
                                draft = ""
                                symbols = watchlist.all()
                            }
                            is RuleResult.Refused -> message = r.reason
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = InfinitumColors.Ink),
                ) { Text("Add", color = InfinitumColors.PaperRaised) }
            }
            message?.let { Text(it, color = InfinitumColors.Slate, style = MaterialTheme.typography.bodyMedium) }
        }
        LazyColumn {
            items(symbols, key = { it }) { symbol ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InfinitumListRow(
                        title = symbol,
                        subtitle = "Watching",
                        modifier = Modifier.weight(1f),
                    )
                    InfinitumSecondaryButton(
                        text = "Remove",
                        onClick = {
                            watchlist.remove(symbol)
                            symbols = watchlist.all()
                        },
                    )
                }
                InfinitumDivider()
            }
        }
    }
}

@Composable
fun FirmWalletSettingsScreen(container: FirmWalletContainer) {
    val state by container.auth.state.collectAsState()
    val email = (state as? AuthState.SignedIn)?.session?.email ?: "Signed in"
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfinitumTopBar(title = "Settings")
        InfinitumMetricCard(label = "Account", value = email, caption = "Cumulus ID")
        InfinitumMetricCard(
            label = "Sign-in issuer",
            value = BuildConfig.CUMULUS_ISSUER.removePrefix("https://"),
            caption = "Set cumulus.issuer in gradle properties to use a mirror.",
        )
        InfinitumMetricCard(
            label = "Analytics",
            value = if (BuildConfig.AMPLITUDE_API_KEY.isBlank()) "Off (no key)" else "On, US region",
            caption = "Page views and sessions only.",
        )
        VerticalGap(8)
        InfinitumSecondaryButton(
            text = "Sign out",
            onClick = { container.signOut() },
        )
    }
}
