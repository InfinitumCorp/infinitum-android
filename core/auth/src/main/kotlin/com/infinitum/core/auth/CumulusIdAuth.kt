package com.infinitum.core.auth

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.infinitum.core.network.HttpClient
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONException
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

/** The PKCE verifier and CSRF state of a sign-in that is waiting for its browser redirect. */
data class PendingAuthorization(val state: String, val verifier: String, val createdAtMillis: Long)

/** Persists the signed-in session. Implemented with app-private SharedPreferences. */
interface SessionStore {
    fun load(): CumulusSession?
    fun save(session: CumulusSession)
    fun clear()

    /**
     * Keeps the in-flight authorization across activity recreation and process death while the
     * Custom Tab is in front. Defaults are no-ops so in-memory stores keep working unchanged.
     */
    fun savePending(pending: PendingAuthorization) {}
    fun loadPending(): PendingAuthorization? = null
    fun clearPending() {}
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

    /** True while a code exchange runs; a duplicate redirect arriving meanwhile must not report Failed. */
    @Volatile
    private var exchangeInFlight = false

    /** Builds the authorization URL and remembers the PKCE verifier and state for the callback. */
    fun beginSignIn(createAccount: Boolean): String {
        val verifier = Pkce.newVerifier(random)
        val state = Pkce.newState(random)
        val record = PendingAuthorization(state = state, verifier = verifier, createdAtMillis = clock())
        pending = record
        store.savePending(record)
        mutableState.value = AuthState.Pending
        return buildAuthorizeUrl(config, state, Pkce.challengeFor(verifier), createAccount)
    }

    /**
     * Handles the redirect back into the app. Validates state, exchanges the code,
     * stores the session and publishes [AuthState.SignedIn].
     */
    suspend fun completeSignIn(callbackUri: String): AuthState {
        val params = parseCallbackQuery(callbackUri)
        val expected = pending ?: restoredPending()
        // A redirect delivered again with no sign-in in flight (for example the launch intent
        // re-read after a rotation) must not knock an already signed-in person out.
        val current = mutableState.value
        if (expected == null && current is AuthState.SignedIn) return current
        // The same redirect delivered twice (onNewIntent plus a re-read launch intent) while the first
        // exchange is still running: the first one owns the outcome, so do not flash Failed over it.
        if (expected == null && exchangeInFlight) return current
        val code = params["code"]
        val state = params["state"]
        // The callback scheme can be fired by any app or web page. Only a redirect carrying the
        // state of the sign-in in flight consumes it; a forged or stale one leaves it in place, so
        // the genuine redirect that follows still completes.
        val stateMatches = expected != null && state == expected.state
        if (stateMatches || expected == null) {
            pending = null
            store.clearPending()
        }
        val error = params["error"]
        if (error != null) return fail("Cumulus ID returned: ${safeErrorCode(error)}")
        if (!stateMatches || expected == null) return fail("Sign-in state did not match. Try again.")
        if (code.isNullOrBlank()) return fail("No authorization code was returned.")
        // The single-use code is spent once the exchange starts. Finish it even if the caller's
        // scope is cancelled (rotation, activity finishing), so the session is not lost.
        exchangeInFlight = true
        return try {
            withContext(NonCancellable) { exchangeAndStore(code, expected.verifier) }
        } finally {
            exchangeInFlight = false
        }
    }

    private suspend fun exchangeAndStore(code: String, verifier: String): AuthState {
        return try {
            val token = exchanger.exchange(config, code, verifier)
            if (token.accessToken.isBlank()) return fail("Cumulus ID returned an empty access token.")
            // A negative or absurd expires_in must not overflow into a session that never (or already) expires.
            val ttlSeconds = token.expiresInSeconds.coerceIn(0L, MAX_TTL_SECONDS)
            val session = CumulusSession(
                accessToken = token.accessToken,
                idToken = token.idToken,
                email = token.idToken?.let(::emailFromIdToken),
                expiresAtMillis = clock() + ttlSeconds * 1000,
            )
            store.save(session)
            AuthState.SignedIn(session).also { mutableState.value = it }
        } catch (e: Exception) {
            fail("Could not finish sign-in: ${e.message ?: e::class.simpleName}")
        }
    }

    /**
     * The authorization page could not be opened (no browser installed or enabled). Drops the
     * sign-in in flight and reports why, instead of leaving the screen stuck in Pending.
     */
    fun browserUnavailable(): AuthState {
        pending = null
        store.clearPending()
        return fail("No browser is available to open Cumulus ID. Enable a browser and try again.")
    }

    fun signOut() {
        store.clear()
        store.clearPending()
        pending = null
        mutableState.value = AuthState.SignedOut
    }

    /**
     * True when the signed-in session's token has run out while the process kept running. Expiry is
     * otherwise only checked when a stored session is restored at startup, so an app left in the
     * background past the token lifetime would still show the person as signed in. Activities call
     * this when they come to the foreground and sign out when it is true.
     */
    fun sessionExpired(): Boolean = (mutableState.value as? AuthState.SignedIn)?.session?.let {
        it.expiresAtMillis <= clock()
    } ?: false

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

    /** A persisted authorization is only honoured inside [PENDING_TTL_MILLIS] of being started. */
    private fun restoredPending(): PendingAuthorization? {
        val saved = store.loadPending() ?: return null
        val age = clock() - saved.createdAtMillis
        return if (age in 0..PENDING_TTL_MILLIS) saved else null
    }

    private fun fail(reason: String): AuthState = AuthState.Failed(reason).also { mutableState.value = it }

    companion object {
        /** Upper bound for a token lifetime taken from the server (30 days). */
        const val MAX_TTL_SECONDS: Long = 30L * 24 * 60 * 60

        /** How long a sign-in started in the browser may take before its redirect is refused (10 min). */
        const val PENDING_TTL_MILLIS: Long = 10L * 60 * 1000

        /** The callback is attacker-controllable, so only a short RFC 6749-style error code is echoed back. */
        internal fun safeErrorCode(error: String): String {
            val cleaned = error.filter { it.isLetterOrDigit() && it.code < 128 || it == '_' || it == '-' || it == '.' }.take(64)
            return cleaned.ifEmpty { "unknown_error" }
        }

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
            // opt + String check: optString turns a JSON null into the text "null" on Android.
            (json.opt("email") as? String)?.takeIf { it.isNotBlank() }
        }.getOrNull()

        private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

        /**
         * Parses the query string of a redirect URI without android.net.Uri (so it runs on the JVM).
         * The redirect can be fired by any app or web page, so malformed percent-encoding is skipped
         * instead of throwing, and a parameter that appears more than once is dropped as ambiguous
         * (a repeated `state` or `code` then fails the state check instead of picking one silently).
         */
        fun parseCallbackQuery(callbackUri: String): Map<String, String> {
            val query = callbackUri.substringBefore('#').substringAfter('?', missingDelimiterValue = "")
            if (query.isEmpty()) return emptyMap()
            val result = LinkedHashMap<String, String>()
            val repeated = HashSet<String>()
            for (part in query.split('&')) {
                if (part.isEmpty()) continue
                val key = decodeOrNull(part.substringBefore('=')) ?: continue
                val value = decodeOrNull(part.substringAfter('=', missingDelimiterValue = "")) ?: continue
                if (key in result || key in repeated) {
                    result.remove(key)
                    repeated.add(key)
                } else {
                    result[key] = value
                }
            }
            return result
        }

        private fun decodeOrNull(raw: String): String? =
            try { URLDecoder.decode(raw, "UTF-8") } catch (e: IllegalArgumentException) { null }

        /**
         * Opens the authorization URL in a Custom Tab, falling back to any browser. Returns false
         * when nothing can open it; the caller should then call [browserUnavailable].
         */
        fun launch(context: Context, authorizeUrl: String): Boolean {
            val uri = Uri.parse(authorizeUrl)
            try {
                CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
                return true
            } catch (e: ActivityNotFoundException) {
                // No Custom Tabs provider; try a plain browser below.
            } catch (e: SecurityException) {
                // A provider that is not exported to us (seen on some OEM builds); try a plain browser.
            }
            return try {
                val view = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
                if (context !is Activity) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(view)
                true
            } catch (e: ActivityNotFoundException) {
                false
            } catch (e: SecurityException) {
                false
            }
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
        return parseTokenResponse(response.body)
    }

    companion object {
        const val DEFAULT_EXPIRES_IN_SECONDS = 3600L

        /**
         * Reads a token endpoint response. org.json turns a JSON null into the text "null" through
         * getString/optString, which used to become an access token "null" (a signed-in session with
         * a useless token) or an id token "null". Only real non-blank strings are accepted here; a
         * missing or non-string access token throws, which the caller reports as a failed sign-in.
         * A token_type other than Bearer is refused, since the apps only send Bearer tokens.
         */
        fun parseTokenResponse(body: String): TokenResult {
            // JSONException messages quote the offending text, and the failure reason is shown on the
            // sign-in screen; a fixed message keeps whatever the server sent off the screen.
            val json = try {
                JSONObject(body)
            } catch (_: JSONException) {
                throw IllegalStateException("token response is not valid JSON")
            }
            val accessToken = (json.opt("access_token") as? String)?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("token response has no access_token")
            val tokenType = json.opt("token_type") as? String
            check(tokenType == null || tokenType.equals("Bearer", ignoreCase = true)) {
                "unsupported token_type"
            }
            val idToken = (json.opt("id_token") as? String)?.takeIf { it.isNotBlank() }
            val expiresIn = when (val raw = json.opt("expires_in")) {
                is Number -> raw.toLong()
                is String -> raw.trim().toLongOrNull() ?: DEFAULT_EXPIRES_IN_SECONDS
                else -> DEFAULT_EXPIRES_IN_SECONDS
            }
            return TokenResult(accessToken = accessToken, idToken = idToken, expiresInSeconds = expiresIn)
        }
    }
}
