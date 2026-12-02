package app.perfectdnsmanager.data

/** Immutable application identity. Changing channel means installing another package. */
data class AppVariant(val edition: String, val channel: String) {
    init { require(edition in listOf("lite", "advanced")); require(channel in listOf("stable", "beta")) }
    val beta get() = channel == "beta"
    val policy get() = EditionUpdatePolicy(edition)
    val tag get() = policy.tag(beta)
    val asset get() = policy.asset(beta)
    fun packageName(debug: Boolean = false) = "app.perfectdnsmanager" +
        (if (edition == "advanced") ".advanced" else "") +
        (if (beta) ".beta" else "") + (if (debug) ".design" else "")
    fun accepts(packageName: String, edition: String?, channel: String?, debug: Boolean = false) =
        packageName == packageName(debug) && edition == this.edition && channel == this.channel
}
