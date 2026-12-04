package com.infinitum.node

/**
 * Consent scopes for Node. Every scope is OFF until the person explicitly allows it.
 * Node never scans for networks or offers this device's connection to neighbours without a recorded "yes".
 */
enum class NodeScope(val label: String, val explanation: String) {
    NearbyWifi(
        label = "Nearby Wi-Fi",
        explanation = "Look for community networks around you. A scan runs only when you tap Rescan, and only after Android grants the Wi-Fi scan permission.",
    ),
    ShareNetwork(
        label = "Share my network",
        explanation = "Offer part of this device's connection to nearby neighbours. Stub: nothing is broadcast.",
    ),
}

/** A community network shown on the Nearby screen. Signal is in dBm (closer to 0 is stronger). */
data class CommunityNetwork(
    val id: String,
    val name: String,
    val band: String,
    val signalDbm: Int,
    val secured: Boolean,
)

/** Sharing settings chosen by the person. Caps are clamped by NodeRules before use. */
data class SharingSettings(
    val enabled: Boolean,
    val maxGuests: Int,
    val capMbps: Int,
)

/** Consent answers. Absent keys are undecided, true is allowed, false is refused. */
typealias NodeAnswers = Map<NodeScope, Boolean>

/** Pure rules for Node. No Android or network code, so every rule is unit-tested on the JVM. */
object NodeRules {

    const val MIN_GUESTS = 1
    const val MAX_GUESTS = 10
    const val MIN_CAP_MBPS = 1
    const val MAX_CAP_MBPS = 100

    fun isDecided(answers: NodeAnswers): Boolean = NodeScope.entries.all { answers.containsKey(it) }

    fun isAllowed(scope: NodeScope, answers: NodeAnswers): Boolean = answers[scope] == true

    /** Scan results are shown only when Nearby Wi-Fi is allowed; otherwise the list stays empty. */
    fun visibleNetworks(networks: List<CommunityNetwork>, answers: NodeAnswers): List<CommunityNetwork> =
        if (isAllowed(NodeScope.NearbyWifi, answers)) networks else emptyList()

    /** Sharing may be switched on only when the Share my network scope is allowed. */
    fun canShare(answers: NodeAnswers): Boolean = isAllowed(NodeScope.ShareNetwork, answers)

    /** Returns the scope that blocks sharing, or null when sharing may be switched on. */
    fun shareBlocker(answers: NodeAnswers): NodeScope? =
        if (canShare(answers)) null else NodeScope.ShareNetwork

    /** Sets one scope's answer and keeps every other answer as it was. */
    fun withAnswer(answers: NodeAnswers, scope: NodeScope, allowed: Boolean): NodeAnswers =
        answers.toMutableMap().apply { put(scope, allowed) }

    /** Records an answer for every scope at once, e.g. from the first-run consent screen. */
    fun fromDraft(draft: Map<NodeScope, Boolean>): NodeAnswers =
        NodeScope.entries.associateWith { draft[it] ?: false }

    /** Refuses every scope. Used by "Turn off all consent" in Settings. */
    fun revokeAll(): NodeAnswers = NodeScope.entries.associateWith { false }

    /** Turning sharing off is always allowed. Turning it on is refused without consent. */
    fun applySharing(current: SharingSettings, requested: Boolean, answers: NodeAnswers): SharingSettings {
        val enabled = if (requested) canShare(answers) else false
        return current.copy(enabled = enabled)
    }

    /**
     * Sharing settings read back from storage. Values are clamped, and sharing comes back ON only
     * when the Share my network consent is still allowed. A stored "on" never bypasses consent.
     */
    fun restoreSharing(saved: SharingSettings, answers: NodeAnswers): SharingSettings =
        saved.copy(
            enabled = saved.enabled && canShare(answers),
            maxGuests = clampGuests(saved.maxGuests),
            capMbps = clampCap(saved.capMbps),
        )

    /** Keeps the guest count inside 1..10. */
    fun clampGuests(guests: Int): Int = guests.coerceIn(MIN_GUESTS, MAX_GUESTS)

    /** Keeps the bandwidth cap inside 1..100 Mbps. */
    fun clampCap(mbps: Int): Int = mbps.coerceIn(MIN_CAP_MBPS, MAX_CAP_MBPS)

    /** Fair share per guest in whole Mbps, never below 1 and never more than the cap. */
    fun fairShareMbps(capMbps: Int, guests: Int): Int {
        val cap = clampCap(capMbps)
        val count = clampGuests(guests)
        return (cap / count).coerceAtLeast(1).coerceAtMost(cap)
    }

    /** Coarse label for a signal strength in dBm. */
    fun signalLabel(dbm: Int): String = when {
        dbm >= -50 -> "Excellent"
        dbm >= -60 -> "Good"
        dbm >= -70 -> "Fair"
        else -> "Weak"
    }

    /** Networks ordered strongest first; ties keep their given order. */
    fun strongestFirst(networks: List<CommunityNetwork>): List<CommunityNetwork> =
        networks.sortedByDescending { it.signalDbm }
}
