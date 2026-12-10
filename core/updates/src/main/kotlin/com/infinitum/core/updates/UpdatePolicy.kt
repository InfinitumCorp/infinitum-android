package com.infinitum.core.updates

/**
 * Pure, offline in-app update decision logic.
 *
 * Nothing here touches the network, the disk or the UI. A host app fetches its own
 * [UpdateManifest] however it likes (or ships it with the build) and asks [UpdatePolicy.decide]
 * what to show. Invalid input never blocks the app: it resolves to [UpdateKind.NONE].
 */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private const val MAX_PART_DIGITS = 6

        /**
         * Parses "1", "1.2", "1.2.3" or "v1.2.3". Missing minor/patch count as 0.
         * Pre-release or build suffixes ("1.2.3-beta", "1.2.3+4"), extra parts, signs,
         * blanks inside the version and parts longer than six digits are refused (null).
         */
        fun parse(text: String?): AppVersion? {
            if (text == null) return null
            var s = text.trim()
            if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1)
            if (s.isEmpty()) return null
            val parts = s.split('.')
            if (parts.size > 3) return null
            val numbers = IntArray(3)
            for ((index, part) in parts.withIndex()) {
                if (part.isEmpty() || part.length > MAX_PART_DIGITS) return null
                if (!part.all { it in '0'..'9' }) return null
                numbers[index] = part.toInt()
            }
            return AppVersion(numbers[0], numbers[1], numbers[2])
        }
    }
}

/** What the host app publishes about releases. Versions are kept as text so a bad value is detectable. */
data class UpdateManifest(
    val latestVersion: String,
    val minSupportedVersion: String,
    val releaseNotes: String = "",
)

enum class UpdateKind { NONE, OPTIONAL, MANDATORY }

data class UpdateDecision(
    val kind: UpdateKind,
    val currentVersion: AppVersion?,
    val targetVersion: AppVersion?,
    val releaseNotes: String,
) {
    val isPromptable: Boolean get() = kind != UpdateKind.NONE
}

object UpdatePolicy {

    /**
     * Rules, in order:
     * 1. Unparseable current version or manifest -> NONE (never block on bad data).
     * 2. Current below the minimum supported version -> MANDATORY.
     * 3. Current below the latest version -> OPTIONAL.
     * 4. Otherwise -> NONE.
     * The target is the higher of latest and minimum, so a minimum above latest still gets a target.
     */
    fun decide(currentVersionName: String?, manifest: UpdateManifest): UpdateDecision {
        val current = AppVersion.parse(currentVersionName)
        val latest = AppVersion.parse(manifest.latestVersion)
        val minimum = AppVersion.parse(manifest.minSupportedVersion)
        if (current == null || latest == null || minimum == null) {
            return UpdateDecision(UpdateKind.NONE, current, null, "")
        }
        val target = maxOf(latest, minimum)
        val kind = when {
            current < minimum -> UpdateKind.MANDATORY
            current < target -> UpdateKind.OPTIONAL
            else -> UpdateKind.NONE
        }
        val notes = if (kind == UpdateKind.NONE) "" else manifest.releaseNotes
        return UpdateDecision(kind, current, target, notes)
    }

    /**
     * Whether to show a prompt now. Mandatory updates always show. An optional update stays
     * hidden for [snoozeMillis] after the person dismissed it. A clock that went backwards
     * (now before the dismissal) counts as still snoozed, so a clock change cannot spam prompts,
     * but only by up to one snooze period: a dismissal stamped further in the future (a clock
     * that was wrong when it was saved, or damaged storage) is ignored so it cannot hide the
     * update for good. Extreme values never overflow.
     */
    fun shouldPrompt(
        decision: UpdateDecision,
        lastDismissedAtMillis: Long?,
        nowMillis: Long,
        snoozeMillis: Long = DEFAULT_SNOOZE_MILLIS,
    ): Boolean {
        require(snoozeMillis >= 0) { "snoozeMillis must not be negative" }
        return when (decision.kind) {
            UpdateKind.NONE -> false
            UpdateKind.MANDATORY -> true
            UpdateKind.OPTIONAL -> {
                val dismissedAt = lastDismissedAtMillis ?: return true
                if (nowMillis < dismissedAt) return distance(dismissedAt, nowMillis) >= snoozeMillis
                distance(nowMillis, dismissedAt) >= snoozeMillis
            }
        }
    }

    /** [later] - [earlier] for later >= earlier, saturating at Long.MAX_VALUE instead of wrapping. */
    private fun distance(later: Long, earlier: Long): Long = try {
        Math.subtractExact(later, earlier)
    } catch (_: ArithmeticException) {
        Long.MAX_VALUE
    }

    const val DEFAULT_SNOOZE_MILLIS: Long = 24L * 60 * 60 * 1000
}
