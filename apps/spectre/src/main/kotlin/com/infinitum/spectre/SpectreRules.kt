package com.infinitum.spectre

import java.util.Locale
import java.util.UUID

/** Pipeline stages in order. Won and Lost are closed; the rest are open. */
enum class Stage(val label: String, val open: Boolean) {
    New("New", true),
    Contacted("Contacted", true),
    Qualified("Qualified", true),
    Proposal("Proposal", true),
    Won("Won", false),
    Lost("Lost", false);

    companion object {
        val openStages: List<Stage> = entries.filter { it.open }
        val closedStages: List<Stage> = entries.filter { !it.open }
    }
}

/** A sales lead or contact in the pipeline. Money is kept in cents to avoid float drift. */
data class Lead(
    val id: String,
    val name: String,
    val company: String,
    val email: String,
    val stage: Stage,
    val valueCents: Long,
    val note: String = "",
)

/** Raw form input before it is checked. */
data class NewLeadInput(
    val name: String,
    val company: String,
    val email: String,
    val valueText: String,
    val note: String = "",
)

sealed interface LeadCheck {
    data class Ok(val draft: Lead) : LeadCheck
    data class Invalid(val reason: String) : LeadCheck
}

sealed interface MoveResult {
    data class Moved(val lead: Lead) : MoveResult
    data class Refused(val reason: String) : MoveResult
}

/** Pure CRM rules. No network, no storage, no analytics. */
object SpectreRules {

    const val MAX_NAME_LENGTH = 80
    const val MAX_COMPANY_LENGTH = 80
    const val MAX_EMAIL_LENGTH = 254
    const val MAX_NOTE_LENGTH = 500

    /** Upper bound for one deal: 100,000,000.00 in cents. Keeps the demo honest and the math safe. */
    const val MAX_VALUE_CENTS = 10_000_000_000L

    // Domain labels must be non-empty, so "a@b..c", "a@.b.c" and "a@b.c." are refused.
    private val emailPattern = Regex("^[^@\\s]+@(?:[^@\\s.]+\\.)+[^@\\s.]+$")

    /**
     * Unicode spaces (a no-break space) slip past the pattern's ASCII `\s`, and invisible format
     * characters (a right-to-left override, a zero-width space) make the stored address read as
     * another one, which also defeats the duplicate-email check. Both are refused, like Cumulus Mail.
     */
    fun isPlausibleEmail(raw: String): Boolean {
        val email = raw.trim()
        return email.length in 3..MAX_EMAIL_LENGTH &&
            email.none {
                it.isISOControl() || it.isWhitespace() || Character.isSpaceChar(it) ||
                    Character.getType(it) == Character.FORMAT.toInt()
            } &&
            emailPattern.matches(email)
    }

    /**
     * Parses a dollar amount such as "1200", "1200.5" or "1,200.50". Returns null when the text is
     * blank, negative, has more than two decimals, or is above [MAX_VALUE_CENTS].
     */
    private val groupedAmount = Regex("^\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?$")

    fun parseValueCents(raw: String): Long? {
        val trimmed = raw.trim()
        // Commas are only thousands separators: "1,200" is fine, "1,20" or "1,2,3" is a typo, not $120 or $123.
        if (trimmed.contains(',') && !groupedAmount.matches(trimmed)) return null
        val text = trimmed.replace(",", "")
        if (text.isEmpty()) return null
        val match = Regex("^(\\d{1,9})(?:\\.(\\d{1,2}))?$").matchEntire(text) ?: return null
        val dollars = match.groupValues[1].toLongOrNull() ?: return null
        val cents = match.groupValues[2].padEnd(2, '0').toLong()
        val total = dollars * 100 + cents
        return total.takeIf { it in 0..MAX_VALUE_CENTS }
    }

    fun formatCents(cents: Long): String =
        String.format(Locale.US, "$%,.2f", cents / 100.0)

    fun isDuplicateEmail(existing: List<Lead>, email: String, ignoreId: String? = null): Boolean {
        val wanted = email.trim().lowercase(Locale.US)
        return existing.any { it.id != ignoreId && it.email.trim().lowercase(Locale.US) == wanted }
    }

    /**
     * Checks a new lead. Name, company and email are required and trimmed. Email must be plausible
     * and unique (case-insensitive). The value must parse. Every new lead starts in [Stage.New].
     */
    fun checkNewLead(input: NewLeadInput, existing: List<Lead>, newId: String): LeadCheck {
        val name = input.name.trim()
        val company = input.company.trim()
        val email = input.email.trim()
        val note = input.note.trim()

        if (name.isEmpty()) return LeadCheck.Invalid("Enter a name.")
        if (name.length > MAX_NAME_LENGTH) return LeadCheck.Invalid("Name must be $MAX_NAME_LENGTH characters or fewer.")
        if (company.isEmpty()) return LeadCheck.Invalid("Enter a company.")
        if (company.length > MAX_COMPANY_LENGTH) return LeadCheck.Invalid("Company must be $MAX_COMPANY_LENGTH characters or fewer.")
        if (!isPlausibleEmail(email)) return LeadCheck.Invalid("Enter a valid email address.")
        if (isDuplicateEmail(existing, email)) return LeadCheck.Invalid("A lead with this email already exists.")
        if (note.length > MAX_NOTE_LENGTH) return LeadCheck.Invalid("Note must be $MAX_NOTE_LENGTH characters or fewer.")
        val value = parseValueCents(input.valueText)
            ?: return LeadCheck.Invalid("Enter a value from $0.00 to $100,000,000.00.")

        return LeadCheck.Ok(
            Lead(
                id = newId,
                name = name,
                company = company,
                email = email,
                stage = Stage.New,
                valueCents = value,
                note = note,
            ),
        )
    }

    /** The next open stage for a lead, or null when it is already at the last open stage or closed. */
    fun nextStage(stage: Stage): Stage? {
        if (!stage.open) return null
        val open = Stage.openStages
        val index = open.indexOf(stage)
        return open.getOrNull(index + 1)
    }

    /**
     * Moves a lead to [target].
     * - Moving to the same stage is refused.
     * - Open leads may move to any other open stage, or be closed as Won or Lost.
     * - Closed leads can only be reopened, and only to [Stage.Contacted], so a closed deal is never
     *   silently pushed back into Proposal.
     */
    fun move(lead: Lead, target: Stage): MoveResult {
        if (lead.stage == target) return MoveResult.Refused("Already in ${target.label}.")
        if (!lead.stage.open) {
            return if (target == Stage.Contacted) {
                MoveResult.Moved(lead.copy(stage = Stage.Contacted))
            } else {
                MoveResult.Refused("Reopen this lead to Contacted first.")
            }
        }
        return MoveResult.Moved(lead.copy(stage = target))
    }

    /** Sum of values for leads in open stages only. Won and Lost do not count as pipeline. */
    fun openPipelineCents(leads: List<Lead>): Long =
        leads.filter { it.stage.open }.sumOf { it.valueCents }

    fun wonCents(leads: List<Lead>): Long =
        leads.filter { it.stage == Stage.Won }.sumOf { it.valueCents }

    /**
     * Win rate over closed deals only (Won and Lost), rounded to the nearest whole percent.
     * Returns null when nothing has closed yet, so the screen can show a dash instead of a fake 0%.
     */
    fun winRatePercent(leads: List<Lead>): Int? {
        val won = leads.count { it.stage == Stage.Won }
        val closed = leads.count { !it.stage.open }
        if (closed == 0) return null
        return ((won * 100L * 2 + closed) / (closed * 2L)).toInt()
    }

    /** Case-insensitive match on name, company or email. A blank query matches everything. */
    fun matchesQuery(lead: Lead, query: String): Boolean {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return true
        return listOf(lead.name, lead.company, lead.email).any { it.lowercase(Locale.US).contains(q) }
    }

    /**
     * Number of leads in each stage, with every stage present (zero when empty), in pipeline order.
     * Used for a pipeline summary; the screen is not wired to it in this round.
     */
    fun stageCounts(leads: List<Lead>): Map<Stage, Int> {
        val counts = leads.groupingBy { it.stage }.eachCount()
        return Stage.entries.associateWith { counts[it] ?: 0 }
    }

    /** Count of leads still in an open stage. Won and Lost leads are not counted. */
    fun openLeadCount(leads: List<Lead>): Int = leads.count { it.stage.open }

    /**
     * A fresh lead id. Random rather than clock-based, so two leads saved in the same millisecond
     * (double tap, fast entry) never share an id and an update to one can never overwrite the other.
     */
    fun newLeadId(): String = "lead-" + UUID.randomUUID().toString()

    /** Stable display order: pipeline stage first, then name. */
    fun sortForDisplay(leads: List<Lead>): List<Lead> =
        leads.sortedWith(compareBy<Lead> { it.stage.ordinal }.thenBy { it.name.lowercase(Locale.US) })
}
