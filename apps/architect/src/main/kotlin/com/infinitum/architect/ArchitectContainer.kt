package com.infinitum.architect

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.persist.AccountSnapshots
import com.infinitum.core.persist.AndroidSnapshotStore

/** Hand-wired dependency graph for ARCHITECT. No DI framework, so the app stays small to audit. */
class ArchitectContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = ArchitectAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = ArchitectAuthWiring.SESSION_PREFS),
    )

    val board: ExecutionBoard = ExecutionBoard()

    /** Keeps the board across restarts, for the signed-in account only. */
    private val saved = AccountSnapshots(
        store = AndroidSnapshotStore(context),
        capture = { BoardSnapshot.encode(board) },
        restore = { BoardSnapshot.restore(it, board) },
        reset = board::reset,
    ).apply { bind(auth.state, board.projects, board.items, board.activity) }

    /**
     * Signs out and deletes the board, saved and in memory, so the next person to sign in on this
     * device does not see the last person's moves and activity.
     */
    fun signOut() {
        saved.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: ArchitectContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): ArchitectContainer =
            instance ?: synchronized(this) {
                instance ?: ArchitectContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.architect://callback"
    }
}
