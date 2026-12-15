# Lite et Advanced

Les deux éditions partagent la branche `codex/pdm-common`.

| Fonction | Lite | Advanced |
| --- | --- | --- |
| Fournisseurs DNS, profils personnels, DoH / DoT / DoQ | Oui | Oui |
| Diagnostics, dons, rapports chiffrés, mises à jour | Oui | Oui |
| Profils adblock des fournisseurs | Option | Option |
| Préfiltre local et listes embarquées | Non | Oui |
| Unbound autonome ou avec fournisseur DoT | Non | Oui |
| ByeDPI local | Non | Oui |
| Android 5 / API 21 et quatre architectures | Conservés | Conservés |

## Maintenance et publication

Les corrections communes se font dans `app/src/main`. Les fichiers et moteurs spécifiques à Advanced restent dans `app/src/advanced`. Voir le [guide de compilation](docs/BUILD-VARIANTS.md).

Les deux éditions conservent leurs identifiants. La Lite classique propose une mise à jour bêta dans le même package. La Lite bêta séparée et Advanced bêta installent chacune leur propre application.

| Application | Package Android | Canal de mise à jour | Actif APK |
| --- | --- | --- | --- |
| Lite stable (classique) | `app.perfectdnsmanager` | `latest-lite` | `PerfectDNSManager-Lite-latest.apk` |
| Lite classique bêta | `app.perfectdnsmanager` | `latest-beta` | `PerfectDNSManager-latest-beta.apk` |
| Lite bêta | `app.perfectdnsmanager.beta` | `latest-lite-beta` | `PerfectDNSManager-Lite-latest-beta.apk` |
| Advanced stable | `app.perfectdnsmanager.advanced` | `latest-advanced` | `PerfectDNSManager-Advanced-latest.apk` |
| Advanced bêta | `app.perfectdnsmanager.advanced.beta` | `latest-advanced-beta` | `PerfectDNSManager-Advanced-latest-beta.apk` |

Le workflow de compilation signée accepte uniquement les canaux `beta` et `legacy-beta`. Le second est réservé à la Lite classique. La mise en ligne des APK vérifiés et des notes de version est une opération distincte. Un pointeur bêta reste une préversion GitHub, avec la mention `Build actuel : **vX.Y.Z-beta.N**` dans sa description.

Seule une mise à jour du même package conserve directement les profils et les préférences. Pour une installation séparée, utiliser l’export puis l’import. Android autorise un seul VPN actif à la fois et le DNS privé est partagé au niveau du système.
