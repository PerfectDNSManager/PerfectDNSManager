package app.perfectdnsmanager.service

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Bound both the backlog and the time a packet can wait before reaching a resolver. */
internal class DnsQueryExecutor(workers: Int, private val now: () -> Long = System::nanoTime) {
    private val pool = ThreadPoolExecutor(
        workers, workers * 2, 30, TimeUnit.SECONDS, ArrayBlockingQueue(workers * 8),
        ThreadPoolExecutor.AbortPolicy()
    ).apply { allowCoreThreadTimeOut(true) }

    fun submit(unavailable: () -> Unit, run: (Long) -> Unit) {
        val received = now()
        try {
            pool.execute {
                if (now() - received >= MAX_WAIT_NS) unavailable() else run(received)
            }
        } catch (_: RejectedExecutionException) {
            // The TUN is nonblocking. Reply locally, never run upstream I/O on the reader.
            unavailable()
        }
    }

    fun shutdownNow() { pool.shutdownNow() }

    private companion object {
        const val MAX_WAIT_NS = 2_000_000_000L
    }
}
