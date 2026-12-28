package com.infinitum.ontology.action

import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import org.junit.Test
import org.junit.Assert.assertEquals

class AuditLogConcurrencyTest {
    @Test
    fun concurrentAppendsKeepAGapFreeVerifiedChainThatSurvivesRoundTrip() {
        val log = AuditLog()
        val threads = 8
        val per = 50
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val futures = (0 until threads).map { t ->
            pool.submit {
                start.await()
                repeat(per) { i ->
                    log.append(Instant.ofEpochMilli(1_000L + i), "actor$t", "act", "obj$i", mapOf("i" to i), ActionStatus.COMMITTED, "ok")
                }
            }
        }
        start.countDown()
        futures.forEach { it.get() }
        pool.shutdown()
        assertEquals(threads * per, log.size())
        log.verify()
        assertEquals((1..threads * per).map { it.toLong() }, log.entries().map { it.seq })
        val restored = AuditLog.fromJson(log.toJson())
        assertEquals(log.head(), restored.head())
    }
}
