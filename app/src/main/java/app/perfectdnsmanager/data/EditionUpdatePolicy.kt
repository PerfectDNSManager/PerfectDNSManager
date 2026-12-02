package app.perfectdnsmanager.data

/** Each edition owns both stable/beta pointers; missing channels fail closed. */
class EditionUpdatePolicy(private val edition: String) {
    init { require(edition == "lite" || edition == "advanced") }
    fun tag(beta: Boolean): String = "latest-$edition" + if (beta) "-beta" else ""
    fun asset(beta: Boolean): String = "PerfectDNSManager-${if (edition == "lite") "Lite" else "Advanced"}-latest" +
        (if (beta) "-beta" else "") + ".apk"
    fun acceptEdition(value: String?): Boolean = value == edition
    fun acceptVersion(value: String): Boolean = Regex("""\d+\.\d+\.\d+(?:-[A-Za-z0-9.]+)?""").matches(value)
}
