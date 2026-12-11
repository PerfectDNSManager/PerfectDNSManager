package app.perfectdnsmanager.data

enum class DnsType {
    DEFAULT,
    DOH, // DNS over HTTPS
    DOT, // DNS over TLS
    DOQ, // DNS over QUIC
    DOH3 // DNS over HTTPS over QUIC (HTTP/3)
}
