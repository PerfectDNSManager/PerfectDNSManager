package app.perfectdnsmanager.util

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request

object SpeedTester {

    private const val TAG = "SpeedTester"

    data class SpeedResult(
        val downloadMbps: Double,
        val uploadMbps: Double,
        val pingMs: Long
    )

    private fun createClient(timeoutSec: Long): OkHttpClient {
        return Http.forSpeedTest(timeoutSec)
    }

    /**
     * Run full internet speed test (download + upload + ping).
     * Uses Cloudflare speed test endpoints. Fallback to OVHcloud for download.
     * Must be called from a background thread.
     */
    fun runFullTest(onProgress: ((Int) -> Unit)? = null): SpeedResult {
        // 1. Ping test (3x HTTP HEAD, take median)
        onProgress?.invoke(app.perfectdnsmanager.R.string.speed_ping_label)
        val pingMs = measurePing()

        // 2. Download test
        onProgress?.invoke(app.perfectdnsmanager.R.string.speed_download_label)
        val downloadMbps = measureDownload()

        // 3. Upload test
        onProgress?.invoke(app.perfectdnsmanager.R.string.speed_upload_label)
        val uploadMbps = measureUpload()

        return SpeedResult(downloadMbps, uploadMbps, pingMs)
    }

    private fun measurePing(): Long {
        val client = createClient(5)
        val pings = mutableListOf<Long>()

        for (i in 0 until 3) {
            try {
                val request = Request.Builder()
                    .url("https://speed.cloudflare.com/__down?bytes=0")
                    .head()
                    .build()
                val start = System.nanoTime()
                client.newCall(request).execute().use { response ->
                    val elapsed = (System.nanoTime() - start) / 1_000_000
                    if (response.isSuccessful) pings.add(elapsed)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Ping attempt $i failed", e)
            }
        }


        return if (pings.isNotEmpty()) pings.sorted()[pings.size / 2] else -1
    }

    private fun measureDownload(): Double {
        val client = createClient(30)
        val buffer = ByteArray(8192)
        for ((url, limit) in listOf(
            "https://speed.cloudflare.com/__down?bytes=5000000" to 5_000_000L,
            "https://proof.ovh.net/files/1Mb.dat" to 1_048_576L
        )) {
            try {
                val request = Request.Builder().url(url).header("Accept-Encoding", "identity").build()
                val start = System.nanoTime()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val input = response.body.byteStream()
                    var total = 0L
                    while (total < limit) {
                        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), limit - total).toInt())
                        if (count < 0) break
                        total += count
                    }
                    val elapsed = (System.nanoTime() - start) / 1e9
                    if (elapsed > 0 && total > 0) return total * 8.0 / (elapsed * 1e6)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Download measurement failed: ${e.javaClass.simpleName}")
            }
        }
        return 0.0
    }

    private fun measureUpload(): Double {
        val client = createClient(30)
        val uploadSize = 2_000_000 // 2 MB

        try {
            val body = SpeedUpload(uploadSize)
            val request = Request.Builder()
                .url("https://speed.cloudflare.com/__up")
                .post(body)
                .build()
            val start = System.nanoTime()
            client.newCall(request).execute().use { response ->
                val elapsed = (System.nanoTime() - start) / 1_000_000_000.0
                if (elapsed > 0 && response.isSuccessful) {
                    return (uploadSize * 8.0) / (elapsed * 1_000_000)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Upload test failed", e)
        }

        return 0.0
    }
}
