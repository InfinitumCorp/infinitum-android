package com.infinitum.metatron

import com.infinitum.core.ai.AiClient
import com.infinitum.core.ai.AiReply
import com.infinitum.core.ai.ChatMessage
import kotlinx.coroutines.CancellationException

/** A command the user runs from the Metatron dashboard. Demo data only in this build. */
data class MetatronCommand(
    val id: String,
    val title: String,
    val subtitle: String,
    val running: Boolean,
)

/**
 * Pure logic for Metatron, kept free of Compose and Android so it can be unit tested on the JVM.
 * Commercial consumer dashboard only: no military or defense commands belong here.
 */
object MetatronRules {

    /** Demo command catalog shown on the Commands tab. */
    val demoCommands: List<MetatronCommand> = listOf(
        MetatronCommand("sync", "Sync workspace", "Pull the latest Cumulus Drive changes", running = true),
        MetatronCommand("digest", "Morning digest", "Summarise mail and calendar before 09:00", running = true),
        MetatronCommand("prices", "Price watch", "Alert when a tracked token moves 5%", running = false),
        MetatronCommand("backup", "Nightly backup", "Snapshot notes to encrypted storage", running = false),
    )

    /**
     * Returns a copy of [commands] where only the command with [id] has its running flag flipped.
     * An unknown id returns the list unchanged, so a stale tap cannot corrupt the list.
     */
    fun toggleRunning(commands: List<MetatronCommand>, id: String): List<MetatronCommand> =
        commands.map { if (it.id == id) it.copy(running = !it.running) else it }

    /** Label for the state button: a running command offers Pause, a paused one offers Run. */
    fun actionLabel(command: MetatronCommand): String = if (command.running) "Pause" else "Run"

    /** Status text shown on the right of a command row. */
    fun statusLabel(command: MetatronCommand): String = if (command.running) "Running" else "Paused"

    /**
     * Commands whose title or subtitle contains every word of [query] (case-insensitive).
     * A blank query returns the whole list. Not wired to a screen yet: a search field
     * would change the existing Commands layout, which this round does not touch.
     */
    fun filterCommands(commands: List<MetatronCommand>, query: String): List<MetatronCommand> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return commands
        return commands.filter { command ->
            val text = "${command.title} ${command.subtitle}".lowercase()
            words.all { text.contains(it) }
        }
    }

    /**
     * Asks [assistant] for a reply. Any failure (network, parsing, a provider error) returns null
     * instead of crashing the app; cancellation (the screen closed) is passed on as usual.
     */
    suspend fun safeReply(assistant: AiClient, history: List<ChatMessage>): AiReply? = try {
        assistant.reply(history)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
