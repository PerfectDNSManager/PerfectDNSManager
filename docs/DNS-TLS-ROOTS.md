# Supplemental public TLS roots

DnsTls supplements Android 5–7 (API 21–25) only when a listed root is absent.
Android 8+ uses its platform store alone so a removed CA is not reintroduced. It validates
the full chain and expiry, and all encrypted DNS clients still validate the endpoint
hostname. No server leaf is trusted directly and no network request downloads roots.
The embedded DER SHA-256 fingerprints are checked before loading the certificates.

| Root | SHA-256 | Provenance |
| --- | --- | --- |
| ISRG Root X1 | `96bcec06264976f37460779acf28c5a7cfe8a3c0aae11a8ffcee05c0bddf08c6` | https://letsencrypt.org/certs/isrgrootx1.pem |
| USERTrust ECC Certification Authority | `4ff460d54b9c86dabfbcfc5712e0400d2bed3fbc4d4fbdaa86e06adcd2a9ad7a` | Debian ca-certificates/Mozilla store; issuer: https://support.sectigo.com/Com_KnowledgeDetailPage?Id=kA03l000000c4KV |
| SSL.com Root Certification Authority ECC | `3417bb06cc6007da1b961c920b8ab4ce3fad820e4aa30b9acbc4a74ebdcebc65` | Debian ca-certificates/Mozilla store, `/etc/ssl/certs/SSL.com_Root_Certification_Authority_ECC.pem` |

These anchors fix reproduced TLS failures on Android 5 for Gcore/UncensoredDNS
(ISRG), Control D (USERTrust), and Cloudflare (SSL.com). Review issuer/store distrust
announcements when updating the app. Roots removed for security reasons must also
be removed here; this is a deliberate trust-store supplement, not automatic trust.
