package app.perfectdnsmanager.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Keep an unreachable feed distinct from a valid response with no newer build. */
internal data class ReleaseLookup<T>(val candidate: T?, val complete: Boolean) {
    companion object {
        suspend fun <T : Any> check(
            beta: Boolean, read: (UpdateChannel) -> T?, compare: (T, T) -> Int
        ): ReleaseLookup<T> = coroutineScope {
            val stableRequest = async(Dispatchers.IO) { read(UpdateChannel.STABLE) }
            val betaRequest = if (beta) async(Dispatchers.IO) { read(UpdateChannel.BETA) } else null
            val stable = stableRequest.await()
            val preview = betaRequest?.await()
            val best = if (preview != null && (stable == null || compare(preview, stable) > 0)) preview else stable
            ReleaseLookup(best, stable != null && (!beta || preview != null))
        }
    }
}
