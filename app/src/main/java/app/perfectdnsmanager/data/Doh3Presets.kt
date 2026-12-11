package app.perfectdnsmanager.data

/** Exact endpoints validated with strict HTTP/3 on Android; never infer support from DoH alone. */
internal object Doh3Presets {
    private val verifiedEndpoints = setOf(
        "https://dns.adguard-dns.com/dns-query",
        "https://dns.digitale-gesellschaft.ch/dns-query",
        "https://dns.google/dns-query",
        "https://dns.nextdns.io",
        "https://dns.xdp.es/dns-query",
        "https://doh.dns.sb/dns-query",
        "https://family.adguard-dns.com/dns-query",
        "https://freedns.controld.com/family",
        "https://freedns.controld.com/p0",
        "https://freedns.controld.com/p1",
        "https://freedns.controld.com/p2",
        "https://freedns.controld.com/x-1hosts-lite",
        "https://freedns.controld.com/x-1hosts-pro",
        "https://freedns.controld.com/x-1hosts-xtra",
        "https://freedns.controld.com/x-adguard",
        "https://freedns.controld.com/x-hagezi-light",
        "https://freedns.controld.com/x-hagezi-normal",
        "https://freedns.controld.com/x-hagezi-pro",
        "https://freedns.controld.com/x-hagezi-proplus",
        "https://freedns.controld.com/x-hagezi-ultimate",
        "https://freedns.controld.com/x-oisd",
        "https://freedns.controld.com/x-oisd-basic",
        "https://freedns.controld.com/x-stevenblack",
        "https://lite.xdp.es/dns-query",
        "https://unfiltered.adguard-dns.com/dns-query"
    )

    fun from(profiles: List<DnsProfile>): List<DnsProfile> = profiles.filter {
        it.type == DnsType.DOH && it.primary in verifiedEndpoints
    }.map {
        it.copy(id = it.id + 200000L, type = DnsType.DOH3,
            primary = it.primary.replaceFirst("https://", "h3://"),
            secondary = it.secondary?.takeIf(verifiedEndpoints::contains)?.replaceFirst("https://", "h3://"))
    }
}
