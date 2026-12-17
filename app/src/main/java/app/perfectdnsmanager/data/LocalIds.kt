package app.perfectdnsmanager.data

/** Keep valid IDs, including those later in the input, when repairing an old backup. */
internal class LocalIds(ids: Iterable<Long>, reserved: Set<Long> = emptySet()) {
    private val assigned = reserved.toMutableSet()
    private val unavailable = ids.toMutableSet().also { it.addAll(reserved) }
    private var next = 1_000_000L

    fun claim(id: Long): Long {
        if (id > 0 && assigned.add(id)) return id
        while (next in unavailable) next++
        return (next++).also { assigned.add(it) }
    }
}

internal fun List<DnsProfile>.repairProfileIds(reserved: Set<Long>): List<DnsProfile> {
    val ids = LocalIds(map { it.id }, reserved)
    return map { original ->
        val id = ids.claim(original.id)
        if (id == original.id) original else original.copy(id = id)
    }
}

/** A matching endpoint takes precedence over an old, possibly shared identifier. */
internal fun DnsProfile.savedCopyIn(profiles: List<DnsProfile>): DnsProfile? {
    val matches = profiles.filter {
        it.isCustom && it.type == type && it.primary == primary && it.secondary == secondary &&
            it.primaryV6 == primaryV6 && it.secondaryV6 == secondaryV6
    }
    val named = matches.filter { it.providerName == providerName && it.name == name }
    return named.singleOrNull() ?: named.firstOrNull { it.id == id } ?:
        matches.singleOrNull() ?: matches.firstOrNull { it.id == id }
}
