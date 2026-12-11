package com.infinitum.eidetic

/**
 * Personal data scopes. Every scope is OFF until the person explicitly turns it on.
 * Eidetic never reads a scope's data without a recorded "yes" for that scope.
 */
enum class ConsentScope(val label: String, val explanation: String) {
    Camera(
        label = "Camera",
        explanation = "Face check: a still image you take in the app, compared on this device only.",
    ),
    Contacts(
        label = "Contacts",
        explanation = "Contact match: check names in your address book against your identity facts.",
    ),
    IdentityDocuments(
        label = "Identity documents",
        explanation = "Document checklist: record which ID documents you hold. Nothing is uploaded.",
    ),
    Location(
        label = "Location",
        explanation = "Place check: note where a fact was last confirmed. Coarse location only.",
    ),
}

/** Identity tools. Each one names the consent it needs, or null when it reads no personal data. */
enum class IdentityTool(val label: String, val requires: ConsentScope?, val blurb: String) {
    ProfileSummary(
        label = "Profile summary",
        requires = null,
        blurb = "Shows the account you signed in with. Reads no personal data beyond that.",
    ),
    FaceCheck(
        label = "Face check",
        requires = ConsentScope.Camera,
        blurb = "Compares a photo you take now with a reference you chose. Stub in this build.",
    ),
    ContactMatch(
        label = "Contact match",
        requires = ConsentScope.Contacts,
        blurb = "Matches address-book names to your identity facts. Stub in this build.",
    ),
    DocumentChecklist(
        label = "Document checklist",
        requires = ConsentScope.IdentityDocuments,
        blurb = "Lists the ID documents you hold and which ones have expired. Stub in this build.",
    ),
}

/** Consent answers for every scope that has been decided. Absent keys are undecided. */
typealias Answers = Map<ConsentScope, Boolean>

/** One identity fact the person keeps. Values are always shown masked. */
data class IdentityFact(
    val id: String,
    val label: String,
    val value: String,
    val verified: Boolean,
)

/**
 * Pure rules for Eidetic. No Android or network code, so every rule is unit-tested on the JVM.
 *
 * Consent is stored as explicit answers: a scope is absent (not decided), true (allowed) or false
 * (refused). The app is "decided" only when every scope has an answer.
 */
object EideticRules {

    fun isDecided(answers: Answers): Boolean = ConsentScope.entries.all { answers.containsKey(it) }

    fun isAllowed(scope: ConsentScope, answers: Answers): Boolean = answers[scope] == true

    /** Whether a tool may run now. A tool with no required scope is always allowed. */
    fun canRun(tool: IdentityTool, answers: Answers): Boolean {
        val needed = tool.requires ?: return true
        return isAllowed(needed, answers)
    }

    /** The scope that blocks a tool, or null when the tool may run. Used for the on-screen reason. */
    fun blockingScope(tool: IdentityTool, answers: Answers): ConsentScope? {
        val needed = tool.requires ?: return null
        return if (isAllowed(needed, answers)) null else needed
    }

    /** Scopes allowed right now, in declaration order. */
    fun allowedScopes(answers: Answers): List<ConsentScope> =
        ConsentScope.entries.filter { isAllowed(it, answers) }

    /** Sets one scope's answer and keeps every other answer as it was. */
    fun withAnswer(answers: Answers, scope: ConsentScope, allowed: Boolean): Answers =
        answers.toMutableMap().apply { put(scope, allowed) }

    /** Records an answer for every scope at once, e.g. from the first-run consent screen. */
    fun fromDraft(draft: Map<ConsentScope, Boolean>): Answers =
        ConsentScope.entries.associateWith { draft[it] ?: false }

    /** Refuses every scope. Used by "Turn off all" in Settings. */
    fun revokeAll(): Answers = ConsentScope.entries.associateWith { false }

    /**
     * Masks an email address for display: first letter, then stars, then the domain.
     * "jane@example.com" -> "j***@example.com". Blank input returns an empty string.
     */
    fun maskEmail(email: String?): String {
        val value = email?.trim().orEmpty()
        if (value.isEmpty()) return ""
        // The domain starts after the LAST '@': a quoted local part may contain '@' itself
        // ("john@doe"@example.com), and splitting at the first one would show part of it.
        val at = value.lastIndexOf('@')
        if (at <= 0) return "***"
        // Keep the whole first code point, so an emoji or other astral character is not cut in half.
        val firstEnd = value.offsetByCodePoints(0, 1)
        if (firstEnd > at) return "***${value.substring(at)}"
        return "${value.substring(0, firstEnd)}***${value.substring(at)}"
    }

    /**
     * Masks a phone-like or identifier-like value, keeping at most the last four characters and
     * never more than a third of the value, so a short code or PIN is not mostly revealed.
     */
    fun maskTail(value: String): String {
        val clean = value.trim()
        val keep = minOf(4, clean.length / 3)
        if (keep == 0 || clean.length <= 4) return "****"
        return "****${clean.takeLast(keep)}"
    }

    /** The value a fact shows on screen: emails keep the domain, every other value keeps four characters. */
    fun maskedFactValue(fact: IdentityFact): String =
        if (fact.value.contains('@')) maskEmail(fact.value) else maskTail(fact.value)
}
