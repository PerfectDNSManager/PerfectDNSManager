package app.perfectdnsmanager

import app.perfectdnsmanager.util.DnsTester

// Single-shot probes share the exact same connections as the paired benchmark.
internal fun DnsTester.measureDoh3Latency(url: String, domain: String = "google.com") =
    measureDoh3(url, domain) { false }.first

internal fun DnsTester.measureDoqLatency(url: String, domain: String = "google.com") =
    measureDoq(url, domain) { false }.first

internal fun DnsTester.measureDotLatency(hostname: String, domain: String = "google.com") =
    measureDot(hostname, domain) { false }.first
