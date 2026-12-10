package com.infinitum.hrvst

/**
 * Capture scopes. Every scope is OFF until the person explicitly turns it on.
 * HRVST never starts a capture, records audio or tags a place without a recorded "yes" for that scope.
 */
enum class CaptureScope(val label: String, val explanation: String) {
    GlassesCamera(
        label = "Glasses camera",
        explanation = "Clips and photos from paired camera glasses. Stub in this build: no glasses are connected.",
    ),
    Microphone(
        label = "Microphone",
        explanation = "Audio saved with a clip. Stub in this build: nothing is recorded.",
    ),
    Location(
        label = "Location",
        explanation = "Coarse place tag on each capture. Off means captures carry no place.",
    ),
}

enum class CaptureKind(val label: String) {
    Photo("Photo"),
    Clip("Clip"),
}

/** Review decision for one capture. New means nobody has looked at it yet. */
enum class ReviewStatus(val label: String) {
    New("New"),
    Keep("Keep"),
    Discard("Discard"),
}

/** Review filter shown above the list. All shows every capture. */
enum class ReviewFilter(val label: String) {
    All("All"),
    New("New"),
    Keep("Keep"),
    Discard("Discard"),
}

/** One capture waiting for review. Place is coarse and only set when Location was allowed. */
data class Capture(
    val id: String,
    val kind: CaptureKind,
    val title: String,
    val capturedAt: String,
    val durationSeconds: Int?,
    val place: String?,
    val status: ReviewStatus,
)

/** Consent answers. Absent keys are undecided, true is allowed, false is refused. */
typealias HrvstAnswers = Map<CaptureScope, Boolean>

/**
 * Pure rules for HRVST. No Android or network code, so every rule is unit-tested on the JVM.
 * HRVST has no analytics: nothing about captures or consent is sent anywhere.
 */
object HrvstRules {

    fun isDecided(answers: HrvstAnswers): Boolean = CaptureScope.entries.all { answers.containsKey(it) }

    fun isAllowed(scope: CaptureScope, answers: HrvstAnswers): Boolean = answers[scope] == true

    /** Starting a glasses capture needs the glasses camera scope. */
    fun canCapture(answers: HrvstAnswers): Boolean = isAllowed(CaptureScope.GlassesCamera, answers)

    /** The scope that blocks capture, or null when capture may start. Used for the on-screen reason. */
    fun captureBlocker(answers: HrvstAnswers): CaptureScope? =
        if (canCapture(answers)) null else CaptureScope.GlassesCamera

    /** Place text for a capture: never shown when Location is not allowed. */
    fun placeFor(place: String?, answers: HrvstAnswers): String? =
        if (isAllowed(CaptureScope.Location, answers)) place?.trim()?.ifBlank { null } else null

    /** Sets one scope's answer and keeps every other answer as it was. */
    fun withAnswer(answers: HrvstAnswers, scope: CaptureScope, allowed: Boolean): HrvstAnswers =
        answers.toMutableMap().apply { put(scope, allowed) }

    /** Records an answer for every scope at once, e.g. from the first-run consent screen. */
    fun fromDraft(draft: Map<CaptureScope, Boolean>): HrvstAnswers =
        CaptureScope.entries.associateWith { draft[it] ?: false }

    /** Refuses every scope. Used by "Turn off all" in Settings. */
    fun revokeAll(): HrvstAnswers = CaptureScope.entries.associateWith { false }

    /** Sets the review status of one capture. Unknown ids leave the list unchanged. */
    fun withStatus(captures: List<Capture>, id: String, status: ReviewStatus): List<Capture> =
        captures.map { if (it.id == id) it.copy(status = status) else it }

    /** Captures shown for a filter, newest order kept as given. */
    fun visible(captures: List<Capture>, filter: ReviewFilter): List<Capture> = when (filter) {
        ReviewFilter.All -> captures
        ReviewFilter.New -> captures.filter { it.status == ReviewStatus.New }
        ReviewFilter.Keep -> captures.filter { it.status == ReviewStatus.Keep }
        ReviewFilter.Discard -> captures.filter { it.status == ReviewStatus.Discard }
    }

    /** Count per review status, for the summary line. */
    fun counts(captures: List<Capture>): Map<ReviewStatus, Int> =
        ReviewStatus.entries.associateWith { status -> captures.count { it.status == status } }

    /**
     * The line under a capture's title: kind, time, duration and place. The place goes through
     * [placeFor], so a capture's stored place is never shown while Location is not allowed.
     */
    fun detailLine(capture: Capture, answers: HrvstAnswers): String =
        listOfNotNull(
            capture.kind.label,
            capture.capturedAt,
            formatDuration(capture.durationSeconds).ifBlank { null },
            placeFor(capture.place, answers),
        ).joinToString(" · ")

    /** Human duration: 42 -> "0:42", 125 -> "2:05". Null or negative input gives an empty string. */
    fun formatDuration(seconds: Int?): String {
        if (seconds == null || seconds < 0) return ""
        val minutes = seconds / 60
        val rest = seconds % 60
        return "$minutes:${rest.toString().padStart(2, '0')}"
    }
}
