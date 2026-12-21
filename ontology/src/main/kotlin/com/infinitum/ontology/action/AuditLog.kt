package com.infinitum.ontology.action

import com.infinitum.ontology.persist.Json
import java.security.MessageDigest
import java.time.Instant

/** What happened to an action request. */
enum class ActionStatus { COMMITTED, DRY_RUN, DENIED, INVALID }

/**
 * One immutable audit record. [hash] = SHA-256 over the canonical JSON of every other
 * field including [prevHash], so editing, dropping or reordering any entry breaks the chain.
 */
class AuditEntry internal constructor(
    val seq: Long,
    val at: Instant,
    val actor: String,
    val actionId: String,
    val target: String?,
    params: Map<String, Any?>,
    val status: ActionStatus,
    val detail: String,
    val prevHash: String,
    val hash: String,
) {
    /** Parameters as recorded (canonical: Instants become epoch milliseconds). Read-only. */
    val params: Map<String, Any?> = java.util.Collections.unmodifiableMap(LinkedHashMap(params))

    internal fun body(): Map<String, Any?> = linkedMapOf(
        "seq" to seq,
        "at" to at.toEpochMilli(),
        "actor" to actor,
        "actionId" to actionId,
        "target" to target,
        "params" to params,
        "status" to status.name,
        "detail" to detail,
        "prevHash" to prevHash,
    )

    override fun toString() = "AuditEntry(#$seq $status $actionId by $actor target=$target hash=${hash.take(12)})"
}

/** Thrown when a stored audit log does not verify. */
class AuditIntegrityException(message: String) : IllegalStateException(message)

/**
 * Append-only, SHA-256 hash-chained audit log for governed actions. There is no API to
 * modify or remove entries; [verify] recomputes the chain and [fromJson] refuses logs that
 * do not verify. Thread-safe.
 */
class AuditLog {
    private val entries = ArrayList<AuditEntry>()

    @Synchronized
    fun append(
        at: Instant,
        actor: String,
        actionId: String,
        target: String?,
        params: Map<String, Any?>,
        status: ActionStatus,
        detail: String,
    ): AuditEntry {
        val prev = entries.lastOrNull()?.hash ?: GENESIS
        val seq = entries.size.toLong() + 1
        val canon = canonical(params)
        val draft = AuditEntry(seq, at, actor, actionId, target, canon, status, detail, prev, "")
        val e = AuditEntry(seq, at, actor, actionId, target, canon, status, detail, prev, hashOf(draft.body()))
        entries.add(e)
        return e
    }

    @Synchronized
    fun entries(): List<AuditEntry> = entries.toList()

    @Synchronized
    fun size(): Int = entries.size

    /** Hash of the newest entry, or [GENESIS] when empty. Pin it elsewhere to detect truncation. */
    @Synchronized
    fun head(): String = entries.lastOrNull()?.hash ?: GENESIS

    /** Recomputes the whole chain. Throws [AuditIntegrityException] at the first bad entry. */
    @Synchronized
    fun verify() = verifyChain(entries)

    @Synchronized
    fun toJson(): String = Json.write(
        linkedMapOf(
            "format" to FORMAT,
            "entries" to entries.map { it.body() + ("hash" to it.hash) },
        )
    )

    companion object {
        const val FORMAT = "infinitum-ontology-audit/1"
        val GENESIS = "0".repeat(64)

        /** Loads a log and verifies the chain; throws on any tampering or malformed entry. */
        fun fromJson(text: String): AuditLog {
            val doc = Json.parse(text) as? Map<*, *> ?: throw AuditIntegrityException("audit log is not an object")
            if (doc["format"] != FORMAT) throw AuditIntegrityException("unknown audit format ${doc["format"]}")
            val raw = doc["entries"] as? List<*> ?: throw AuditIntegrityException("audit log has no entries list")
            val out = ArrayList<AuditEntry>()
            for (r in raw) {
                val m = r as? Map<*, *> ?: throw AuditIntegrityException("audit entry is not an object")
                try {
                    @Suppress("UNCHECKED_CAST")
                    out.add(
                        AuditEntry(
                            seq = m["seq"] as Long,
                            at = Instant.ofEpochMilli(m["at"] as Long),
                            actor = m["actor"] as String,
                            actionId = m["actionId"] as String,
                            target = m["target"] as String?,
                            params = m["params"] as Map<String, Any?>,
                            status = ActionStatus.valueOf(m["status"] as String),
                            detail = m["detail"] as String,
                            prevHash = m["prevHash"] as String,
                            hash = m["hash"] as String,
                        )
                    )
                } catch (e: RuntimeException) {
                    if (e is AuditIntegrityException) throw e
                    throw AuditIntegrityException("malformed audit entry: ${e.message}")
                }
            }
            verifyChain(out)
            return AuditLog().also { it.entries.addAll(out) }
        }

        private fun verifyChain(list: List<AuditEntry>) {
            var prev = GENESIS
            list.forEachIndexed { i, e ->
                if (e.seq != i.toLong() + 1) throw AuditIntegrityException("entry ${i + 1} has seq ${e.seq}")
                if (e.prevHash != prev) throw AuditIntegrityException("entry #${e.seq} does not link to its predecessor")
                if (hashOf(e.body()) != e.hash) throw AuditIntegrityException("entry #${e.seq} was altered")
                prev = e.hash
            }
        }

        private fun hashOf(body: Map<String, Any?>): String =
            MessageDigest.getInstance("SHA-256").digest(Json.write(body).toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        /** JSON-safe, deterministic copy: keys sorted, Instants as epoch ms, Floats widened, non-finite numbers as strings. */
        internal fun canonical(params: Map<String, Any?>): Map<String, Any?> =
            params.keys.sorted().associateWithTo(LinkedHashMap()) { k ->
                when (val v = params[k]) {
                    is Instant -> v.toEpochMilli()
                    is Float -> if (v.isFinite()) v.toDouble() else v.toString()
                    is Double -> if (v.isFinite()) v else v.toString()
                    null, is String, is Boolean, is Int, is Long -> if (v is Int) v.toLong() else v
                    else -> v.toString()
                }
            }
    }
}
