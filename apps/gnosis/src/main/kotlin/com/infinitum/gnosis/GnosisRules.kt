package com.infinitum.gnosis

/** How bad a finding is if left open. Weights feed the exposure score. */
enum class Severity(val label: String, val weight: Int) {
    Low("Low", 2),
    Medium("Medium", 5),
    High("High", 10),
    Critical("Critical", 20),
}

/** Where a finding comes from. Gnosis only checks the signed-in person's own accounts and devices. */
enum class Area(val label: String) {
    Accounts("Accounts"),
    Devices("Devices"),
    Breaches("Breach exposure"),
    Sharing("Sharing"),
}

enum class FindingStatus(val label: String, val open: Boolean) {
    Open("Open", true),
    InProgress("In progress", true),
    Resolved("Resolved", false),
    Accepted("Risk accepted", false),
}

data class Finding(
    val id: String,
    val title: String,
    val area: Area,
    val severity: Severity,
    val status: FindingStatus,
    val advice: String,
)

/** Tier shown on the overview. Bands are fixed so the score means the same thing everywhere. */
enum class ExposureTier(val label: String) {
    Strong("Strong"),
    Fair("Fair"),
    Exposed("Exposed"),
}

/**
 * Pure rules for Gnosis. No Android or network code, so every rule is unit-tested on the JVM.
 *
 * Score: starts at 100 and loses each open finding's severity weight. Resolved and risk-accepted
 * findings cost nothing. The result is clamped to 0..100.
 */
object GnosisRules {

    const val STRONG_FLOOR = 80
    const val FAIR_FLOOR = 50

    fun score(findings: List<Finding>): Int {
        val penalty = findings.filter { it.status.open }.sumOf { it.severity.weight }
        return (100 - penalty).coerceIn(0, 100)
    }

    fun tier(score: Int): ExposureTier = when {
        score >= STRONG_FLOOR -> ExposureTier.Strong
        score >= FAIR_FLOOR -> ExposureTier.Fair
        else -> ExposureTier.Exposed
    }

    /** Open-finding counts per severity, highest severity first. Zero counts are kept. */
    fun openBySeverity(findings: List<Finding>): List<Pair<Severity, Int>> =
        Severity.entries.reversed().map { sev ->
            sev to findings.count { it.status.open && it.severity == sev }
        }

    /** Open findings, most severe first, then by title so the order is stable. */
    fun openQueue(findings: List<Finding>): List<Finding> =
        findings
            .filter { it.status.open }
            .sortedWith(compareByDescending<Finding> { it.severity.weight }.thenBy { it.title })

    /**
     * Next status when the person taps the action button on a finding.
     * Open -> In progress -> Resolved. Resolved and accepted findings reopen to Open.
     */
    fun nextStatus(current: FindingStatus): FindingStatus = when (current) {
        FindingStatus.Open -> FindingStatus.InProgress
        FindingStatus.InProgress -> FindingStatus.Resolved
        FindingStatus.Resolved -> FindingStatus.Open
        FindingStatus.Accepted -> FindingStatus.Open
    }

    fun actionLabel(current: FindingStatus): String = when (current) {
        FindingStatus.Open -> "Start"
        FindingStatus.InProgress -> "Mark resolved"
        FindingStatus.Resolved, FindingStatus.Accepted -> "Reopen"
    }

    /**
     * Breach lookups send an email address to a third-party index, so they need explicit consent.
     * Local checks (device, sharing) never need it.
     */
    fun canRunBreachLookup(consentGranted: Boolean, signedIn: Boolean): Boolean =
        consentGranted && signedIn
}
