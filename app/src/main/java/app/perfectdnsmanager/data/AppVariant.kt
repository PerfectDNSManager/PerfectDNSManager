package app.perfectdnsmanager.data

/** Immutable application identity. Changing channel means installing another package. */
data class AppVariant(val edition: String, val channel: String, val legacyBeta: Boolean = false) {
    init { require(edition in listOf("lite", "advanced")); require(channel in listOf("stable", "beta")); require(!legacyBeta || edition == "lite" && channel == "beta") }
    val beta get() = channel == "beta"
    val policy get() = EditionUpdatePolicy(edition)
    val tag get() = if (legacyBeta) "latest-beta" else policy.tag(beta)
    val asset get() = if (legacyBeta) "PerfectDNSManager-latest-beta.apk" else policy.asset(beta)
    fun packageName(debug: Boolean = false) = "app.perfectdnsmanager" +
        (if (edition == "advanced") ".advanced" else "") +
        (if (beta && !legacyBeta) ".beta" else "") + (if (debug) ".design" else "")
    fun accepts(packageName: String, edition: String?, channel: String?, debug: Boolean = false) =
        packageName == packageName(debug) && edition == this.edition && channel == this.channel
}
