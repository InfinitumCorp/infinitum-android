package com.infinitum.core.consent

/**
 * Pure, offline consent ledger for consent-first features (identity tools, capture, breach lookups).
 *
 * The ledger is an append-only list of grant and withdraw events per scope. Nothing is ever edited
 * or deleted, so the history can be shown to the person ("when did I agree, and to which policy
 * version?"). Every operation returns a new ledger; the old one is unchanged.
 *
 * Rules:
 * - A scope that was never granted is WITHDRAWN. Consent is never assumed.
 * - A grant counts only while it is the latest event for its scope AND it was given under the
 *   policy version the caller asks about. A new policy version therefore needs fresh consent.
 * - Events for one scope must not go back in time. An out-of-order grant is refused. An
 *   out-of-order withdrawal (the device clock moved back) is recorded at the time of the last
 *   event instead, because withdrawing consent must never fail.
 *
 * No network, disk, clock or Android types are used. Callers pass the time in.
 * Serialization is a line-based text form (`scope|STATUS|atMillis|version`) that is easy to store
 * in any key-value store. Malformed or out-of-order lines are skipped when parsing.
 */
class ConsentLedger private constructor(private val events: List<ConsentEvent>) {

    /** Latest status for [scope]; [ConsentStatus.WITHDRAWN] if there is no event for it. */
    fun status(scope: String): ConsentStatus =
        events.lastOrNull { it.scope == scope }?.status ?: ConsentStatus.WITHDRAWN

    /**
     * True only when the latest event for [scope] is a grant and, if [policyVersion] is given,
     * that grant was made under the same policy version.
     */
    fun isGranted(scope: String, policyVersion: String? = null): Boolean {
        val latest = events.lastOrNull { it.scope == scope } ?: return false
        if (latest.status != ConsentStatus.GRANTED) return false
        return policyVersion == null || latest.policyVersion == policyVersion
    }

    /** Events in the order they were recorded, optionally only for one [scope]. */
    fun history(scope: String? = null): List<ConsentEvent> =
        if (scope == null) events else events.filter { it.scope == scope }

    /** Scopes that have at least one event, in first-seen order. */
    fun scopes(): List<String> = events.map { it.scope }.distinct()

    /** Records a grant. Throws [IllegalArgumentException] for a bad scope, version or time. */
    fun grant(scope: String, atMillis: Long, policyVersion: String): ConsentLedger =
        append(ConsentEvent(scope, ConsentStatus.GRANTED, atMillis, policyVersion))

    /**
     * Records a withdrawal. Throws [IllegalArgumentException] for a bad scope only (a scope that
     * can never have been granted). A negative time, or a time earlier than the scope's last
     * event, is moved up to that event's time (or 0). An invalid [policyVersion] is replaced by
     * the version of the scope's last event, so withdrawing a granted scope never fails.
     */
    fun withdraw(scope: String, atMillis: Long, policyVersion: String): ConsentLedger {
        val last = events.lastOrNull { it.scope == scope }
        val floor = last?.atMillis ?: 0L
        val at = if (atMillis < floor) floor else atMillis
        val version = when {
            isValidVersion(policyVersion) -> policyVersion
            last != null -> last.policyVersion
            else -> policyVersion // never granted; append() rejects it, nothing to withdraw
        }
        return append(ConsentEvent(scope, ConsentStatus.WITHDRAWN, at, version))
    }

    /**
     * Withdraws every scope that is currently granted, in one step. Scopes that are already
     * withdrawn are left alone, so the history only grows where something actually changed.
     */
    fun withdrawAll(atMillis: Long, policyVersion: String): ConsentLedger {
        var next = this
        for (scope in scopes()) {
            if (next.status(scope) == ConsentStatus.GRANTED) {
                next = next.withdraw(scope, atMillis, policyVersion)
            }
        }
        return next
    }

    /** Line-based text form. Round-trips through [parse]. */
    fun serialize(): String =
        events.joinToString(separator = "\n") { e ->
            listOf(e.scope, e.status.name, e.atMillis.toString(), e.policyVersion).joinToString("|")
        }

    private fun append(event: ConsentEvent): ConsentLedger {
        requireValidScope(event.scope)
        requireValidVersion(event.policyVersion)
        require(event.atMillis >= 0) { "time must not be negative" }
        val last = events.lastOrNull { it.scope == event.scope }
        require(last == null || event.atMillis >= last.atMillis) {
            "event for ${event.scope} is earlier than the last recorded event"
        }
        return ConsentLedger(events + event)
    }

    companion object {
        const val MAX_SCOPE_LENGTH = 64
        const val MAX_VERSION_LENGTH = 32

        private val SCOPE_PATTERN = Regex("[a-z][a-z0-9_.]{0,${MAX_SCOPE_LENGTH - 1}}")

        /** A ledger with no events: every scope is WITHDRAWN. */
        fun empty(): ConsentLedger = ConsentLedger(emptyList())

        /**
         * Rebuilds a ledger from [serialize] output. Lines that do not have four fields, use an
         * unknown status, an invalid scope or version, a negative time, or go back in time for
         * their scope are skipped. Nothing is ever granted by a malformed line.
         *
         * Fails closed: when a skipped line names a scope that is granted at that point (for
         * example a withdrawal cut short by a partial write), a withdrawal is recorded for that
         * scope instead, so a damaged line can never leave consent switched on.
         */
        fun parse(text: String): ConsentLedger {
            val kept = mutableListOf<ConsentEvent>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                val parts = line.split('|')
                val event = parseEvent(parts)
                val scope = event?.scope ?: parts[0]
                val last = kept.lastOrNull { it.scope == scope }
                if (event != null && (last == null || event.atMillis >= last.atMillis)) {
                    kept.add(event)
                } else if (last != null && last.status == ConsentStatus.GRANTED) {
                    kept.add(last.copy(status = ConsentStatus.WITHDRAWN))
                }
            }
            return ConsentLedger(kept)
        }

        private fun parseEvent(parts: List<String>): ConsentEvent? {
            if (parts.size != 4) return null
            val status = ConsentStatus.entries.firstOrNull { it.name == parts[1] } ?: return null
            val at = parts[2].toLongOrNull() ?: return null
            if (!isValidScope(parts[0]) || !isValidVersion(parts[3]) || at < 0) return null
            return ConsentEvent(parts[0], status, at, parts[3])
        }

        /** True when [scope] is lowercase letters, digits, `_` or `.`, starting with a letter. */
        fun isValidScope(scope: String): Boolean = SCOPE_PATTERN.matches(scope)

        /**
         * True when [version] is 1 to 32 characters with no `|`, whitespace (including Unicode
         * spaces, which [parse] would trim away) or control characters.
         */
        fun isValidVersion(version: String): Boolean =
            version.isNotEmpty() &&
                version.length <= MAX_VERSION_LENGTH &&
                version.all { it.code > 32 && it != '|' && !it.isISOControl() && !it.isWhitespace() && !Character.isSpaceChar(it) }

        private fun requireValidScope(scope: String) =
            require(isValidScope(scope)) { "invalid consent scope: $scope" }

        private fun requireValidVersion(version: String) =
            require(isValidVersion(version)) { "invalid policy version" }
    }
}

enum class ConsentStatus { GRANTED, WITHDRAWN }

/** One recorded change. [policyVersion] is the version of the notice the person saw. */
data class ConsentEvent(
    val scope: String,
    val status: ConsentStatus,
    val atMillis: Long,
    val policyVersion: String,
)
