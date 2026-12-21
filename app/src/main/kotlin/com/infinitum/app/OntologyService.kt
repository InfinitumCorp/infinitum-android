package com.infinitum.app

import com.infinitum.crypto.EncryptedRecordStore
import com.infinitum.ontology.persist.DomainPersistence
import com.infinitum.ontology.persist.OntologyStorage
import com.infinitum.ontology.seed.InfinitumDomain

/**
 * App-side owner of the ontology domain: loads it from, and saves it to, the encrypted record
 * store under the reserved purpose [PURPOSE]. Snapshots hold metadata only, never keys or
 * record contents. Callers decide when to [save] (e.g. after a batch of governed actions).
 */
class OntologyService(records: EncryptedRecordStore) {
    companion object {
        /** Purpose namespace reserved for ontology snapshots. */
        const val PURPOSE = "ontology"
    }

    private val persistence = DomainPersistence(
        OntologyStorage.of({ records.get(PURPOSE, it) }, { n, b -> records.put(PURPOSE, n, b) }),
    )

    /** The restored domain, or a fresh one. Throws if stored data is damaged or tampered with. */
    fun load(): InfinitumDomain = persistence.load()

    fun save(domain: InfinitumDomain) = persistence.save(domain)
}
