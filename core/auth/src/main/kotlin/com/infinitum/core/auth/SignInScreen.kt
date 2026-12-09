package com.infinitum.core.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumMark
import com.infinitum.core.designsystem.InfinitumPrimaryButton
import com.infinitum.core.designsystem.InfinitumSecondaryButton
import com.infinitum.core.designsystem.VerticalGap
import androidx.compose.material3.MaterialTheme

/**
 * The one sign-in screen every Infinitum app uses. It offers "Sign in with Cumulus ID" and,
 * in the same flow, "Create a Cumulus ID" for people who do not have one yet.
 * There is no app-local passcode, PIN or password anywhere.
 */
@Composable
fun SignInScreen(
    auth: CumulusIdAuth,
    productName: String,
    onSignedIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state = auth.state.collectAsState().value

    LaunchedEffect(state) {
        if (state is AuthState.SignedIn) onSignedIn()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        InfinitumMark(size = 44)
        VerticalGap(24)
        Text(
            text = productName,
            style = MaterialTheme.typography.headlineMedium,
            color = InfinitumColors.Ink,
        )
        VerticalGap(8)
        Text(
            text = "Sign in with your Cumulus ID to continue. Your Cumulus ID works across every Infinitum app.",
            style = MaterialTheme.typography.bodyLarge,
            color = InfinitumColors.Slate,
        )
        VerticalGap(32)
        InfinitumPrimaryButton(
            text = "Sign in with Cumulus ID",
            onClick = {
                if (!CumulusIdAuth.launch(context, auth.beginSignIn(createAccount = false))) auth.browserUnavailable()
            },
        )
        VerticalGap(12)
        InfinitumSecondaryButton(
            text = "Create a Cumulus ID",
            onClick = {
                if (!CumulusIdAuth.launch(context, auth.beginSignIn(createAccount = true))) auth.browserUnavailable()
            },
        )
        VerticalGap(16)
        when (state) {
            AuthState.Pending -> Text(
                text = "Finish in your browser, then return here.",
                color = InfinitumColors.Slate,
                modifier = Modifier.fillMaxWidth(),
            )
            is AuthState.Failed -> Text(
                text = state.reason,
                color = InfinitumColors.Danger,
                modifier = Modifier.fillMaxWidth(),
            )
            else -> Unit
        }
    }
}
