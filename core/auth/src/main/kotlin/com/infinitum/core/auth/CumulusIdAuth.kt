package com.infinitum.core.auth

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.infinitum.core.network.HttpClient
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Sign-in configuration. Every Infinitum commercial app uses Cumulus ID (id.cumuluscloud.app)
 * and never an app-local passcode. The issuer is configurable so a Russia mirror can be set
 * without a code change (see gradle property `cumulus.issuer`).
 */
data class CumulusIdConfig(
    val issuer: String = DEFAULT_ISSUER,
    val clientId: String,
    val redirectUri: String,
) {
    init {
        require(issuer.startsWith("https://")) { "Cumulus ID issuer must be https: $issuer" }
        require(clientId.isNotBlank()) { "clientId is required" }
        require(redirectUri.contains("://")) { "redirectUri must be a custom scheme URI" }
    }

    val authorizeEndpoint: String get() = issuer.trimEnd('/') + "/oauth/authorize"
    val tokenEndpoint: String get() = issuer.trimEnd('/') + "/oauth/token"

    companion object {
        const val DEFAULT_ISSUER = "https://id.cumuluscloud.app"
    }
}

/** Signed-in session. Tokens stay on the device in app-private storage. */
data class CumulusSession(
    val accessToken: String,
    val idToken: String?,
    val email: String?,
    val expiresAtMillis: Long,
)

sealed interface AuthState {
    data object SignedOut : AuthState
    data object Pending : AuthState
    data class SignedIn(val session: CumulusSession) : AuthState
    data class Failed(val reason: String) : AuthState
}

/** Result of the token endpoint call. Implemented over HTTP in the app, faked in tests. */
data class TokenResult(val accessToken: String, val idToken: String?, val expiresInSeconds: Long)

interface TokenExchanger {
    suspend fun exchange(config: CumulusIdConfig, code: String, verifier: String): TokenResult
}

/** Persists the signed-in session. Implemented with app-private SharedPreferences. */
interface SessionStore {
    fun load(): CumulusSession?
    fun save(session: CumulusSession)
    fun clear()
}

/**
 * Cumulus ID sign-in over OAuth 2.0 authorization code + PKCE, opened in Chrome Custom Tabs.
 * "Create a Cumulus ID" uses the same flow with the signup hint, and the user comes back
 * to the app already signed in once the redirect is handled by [completeSignIn].
 */
class CumulusIdAuth(
    private val config: CumulusIdConfig,
    private val exchanger: TokenExchanger,
    private val store: SessionStore,
    private val random: SecureRandom = SecureRandom(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutableState = MutableStateFlow<AuthState>(restoredState())
    val state: StateFlow<AuthState> = mutableState.asStateFlow()

    private var pending: PendingAuthorization? = null

    /** Builds the authorization URL and remembers the PKCE verifier and state for the callback. */
    fun beginSignIn(createAccount: Boolean): String {
        val verifier = Pkce.newVerifier(random)
        val state = Pkce.newState(random)
        pending = PendingAuthorization(state = state, verifier = verifier)
        mutableState.value = AuthState.Pending
        return buildAuthorizeUrl(config, state, Pkce.challengeFor(verifier), createAccount)
    }

    /**
     * Handles the redirect back into the app. Validates state, exchanges the code,
     * stores the session and publishes [AuthState.SignedIn].
     */
    suspend fun completeSignIn(callbackUri: String): AuthState {
        val params = parseCallbackQuery(callbackUri)
        val expected = pending
        pending = null
        val error = params["error"]
        if (error != null) return fail("Cumulus ID returned: $error")
        val code = params["code"]
        val state = params["state"]
        if (expected == null || state != expected.state) return fail("Sign-in state did not match. Try again.")
        if (code.isNullOrBlank()) return fail("No authorization code was returned.")
        return try {
            val token = exchanger.exchange(config, code, expected.verifier)
            val session = CumulusSession(
                accessToken = token.accessToken,
                idToken = token.idToken,
                email = token.idToken?.let(::emailFromIdToken),
                expiresAtMillis = clock() + token.expiresInSeconds * 1000,
            )
            store.save(session)
            AuthState.SignedIn(session).also { mutableState.value = it }
        } catch (e: Exception) {
            fail("Could not finish sign-in: ${e.message ?: e::class.simpleName}")
        }
    }

    fun signOut() {
        store.clear()
        pending = null
        mutableState.value = AuthState.SignedOut
    }

    fun isSignedIn(): Boolean = (mutableState.value as? AuthState.SignedIn)?.session?.let {
        it.expiresAtMillis > clock()
    } ?: false

    /**
     * A stored session is only trusted at startup while its token is still valid.
     * An expired one starts signed out, so the gate asks for Cumulus ID again.
     */
    private fun restoredState(): AuthState {
        val saved = store.load() ?: return AuthState.SignedOut
        return if (saved.expiresAtMillis > clock()) AuthState.SignedIn(saved) else AuthState.SignedOut
    }

    private fun fail(reason: String): AuthState = AuthState.Failed(reason).also { mutableState.value = it }

    private class PendingAuthorization(val state: String, val verifier: String)

    companion object {
        /** Pure URL builder so the PKCE/CSRF parameters can be unit tested. */
        fun buildAuthorizeUrl(
            config: CumulusIdConfig,
            state: String,
            codeChallenge: String,
            createAccount: Boolean,
        ): String {
            val params = linkedMapOf(
                "response_type" to "code",
                "client_id" to config.clientId,
                "redirect_uri" to config.redirectUri,
                "scope" to "openid profile email",
                "state" to state,
                "code_challenge" to codeChallenge,
                "code_challenge_method" to "S256",
            )
            if (createAccount) {
                params["screen_hint"] = "signup"
                params["prompt"] = "create"
            }
            val query = params.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
            return "${config.authorizeEndpoint}?$query"
        }

        /** Reads the email claim from an unverified id_token payload, for display only. */
        fun emailFromIdToken(idToken: String): String? = runCatching {
            val payload = idToken.split('.').getOrNull(1) ?: return null
            val json = JSONObject(String(java.util.Base64.getUrlDecoder().decode(payload), Charsets.UTF_8))
            json.optString("email").ifBlank { null }
        }.getOrNull()

        private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

        /** Parses the query string of a redirect URI without android.net.Uri (so it runs on the JVM). */
        fun parseCallbackQuery(callbackUri: String): Map<String, String> {
            val query = callbackUri.substringAfter('?', missingDelimiterValue = "").substringBefore('#')
            if (query.isEmpty()) return emptyMap()
            return query.split('&').filter { it.isNotEmpty() }.associate { part ->
                val key = part.substringBefore('=')
                val value = part.substringAfter('=', missingDelimiterValue = "")
                URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
            }
        }

        /** Opens the authorization URL in a Chrome Custom Tab. */
        fun launch(context: Context, authorizeUrl: String) {
            CustomTabsIntent.Builder().setShowTitle(true).build()
                .launchUrl(context, Uri.parse(authorizeUrl))
        }
    }
}

/** Token exchange over the shared HTTP client. Used by the apps in production. */
class HttpTokenExchanger(private val http: HttpClient) : TokenExchanger {
    override suspend fun exchange(config: CumulusIdConfig, code: String, verifier: String): TokenResult {
        val response = http.postForm(
            config.tokenEndpoint,
            mapOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "redirect_uri" to config.redirectUri,
                "client_id" to config.clientId,
                "code_verifier" to verifier,
            ),
        )
        check(response.isSuccess) { "token endpoint returned HTTP ${response.code}" }
        val json = JSONObject(response.body)
        return TokenResult(
            accessToken = json.getString("access_token"),
            idToken = json.optString("id_token").ifBlank { null },
            expiresInSeconds = json.optLong("expires_in", 3600L),
        )
    }
}
