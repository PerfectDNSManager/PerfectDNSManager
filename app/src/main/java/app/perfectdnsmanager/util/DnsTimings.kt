package app.perfectdnsmanager.util

/** Rank the first successful query, including setup. The repeat is displayed separately. */
internal data class DnsTimings(val first: Long?, val next: Long?) {
    val score: Long? get() = first ?: next

    companion object {
        val failed = DnsTimings(null, null)

        /** Do not lose a valid first result if a resolver closes the connection after replying. */
        fun sample(again: () -> Boolean, request: () -> Long?): DnsTimings {
            val first = request() ?: return failed
            val next = if (again()) try { request() } catch (_: Exception) { null } else null
            return DnsTimings(first, next)
        }
    }
}
