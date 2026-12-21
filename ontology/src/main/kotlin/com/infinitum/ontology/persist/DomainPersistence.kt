package com.infinitum.ontology.persist

import com.infinitum.ontology.action.AuditIntegrityException
import com.infinitum.ontology.action.AuditLog
import com.infinitum.ontology.seed.InfinitumDomain
import java.time.Clock

/**
 * Saves and restores an [InfinitumDomain]: the object store snapshot and the hash-chained
 * audit log, each under its own name in [storage] (on Android, the encrypted record store).
 * Metrics, actions, policies and lineage are code-defined and rebuilt on load; the audit chain
 * is verified on load, so a tampered log refuses to open rather than being silently trusted.
 */
class DomainPersistence(
    private val storage: OntologyStorage,
    private val storeName: String = "domain-objects",
    private val auditName: String = "domain-audit",
) {
    init {
        OntologyStorage.checkName(storeName)
        OntologyStorage.checkName(auditName)
        require(storeName != auditName) { "store and audit names must differ" }
    }

    /** Writes the audit log first so a crash between the two writes never loses audited changes. */
    fun save(domain: InfinitumDomain) {
        storage.write(auditName, domain.executor.audit.toJson().toByteArray(Charsets.UTF_8))
        storage.write(storeName, OntologySnapshot.encode(domain.store))
    }

    /**
     * The restored domain, or a fresh one if nothing was saved. Damage throws
     * [OntologyPersistenceException] or [AuditIntegrityException].
     */
    fun load(clock: Clock = Clock.systemUTC()): InfinitumDomain {
        val audit = storage.read(auditName)?.let { AuditLog.fromJson(String(it, Charsets.UTF_8)) } ?: AuditLog()
        val store = storage.read(storeName)?.let { OntologySnapshot.decode(it, clock) }
        return InfinitumDomain.create(audit, store)
    }
}
