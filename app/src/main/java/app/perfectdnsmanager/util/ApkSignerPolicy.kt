package app.perfectdnsmanager.util

/** Trust the installed current signer, not any shared historical certificate. */
internal object ApkSignerPolicy {
    fun accepts(installed: Set<String>, downloaded: Set<String>, downloadedHistory: Set<String>): Boolean {
        if (installed.isEmpty() || downloaded.isEmpty()) return false
        if (installed.size > 1 || downloaded.size > 1) return installed == downloaded
        // Android verifies the proof-of-rotation when parsing signingInfo.
        // Forward rotation is allowed; reverting to an old key is not.
        return installed == downloaded || installed.single() in downloadedHistory
    }
}
