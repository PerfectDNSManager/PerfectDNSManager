# Lite et Advanced

Découpage validé le 2 décembre 2026. Aucune publication ne fait partie de cette séparation.

| Fonction | Lite | Advanced |
| --- | --- | --- |
| Fournisseurs DNS, profils personnels, DoH / DoT / DoQ | Oui | Oui |
| Diagnostics, dons, rapports chiffrés, mises à jour | Oui | Oui |
| Profils adblock des fournisseurs | Option | Option |
| Préfiltre local et listes embarquées | Non | Oui |
| Unbound autonome ou avec fournisseur DoT | Non | Oui |
| ByeDPI local | Non | Oui |
| Android 5 / API 21 et quatre architectures | Conservés | Conservés |

Branches : `codex/pdm-lite` et `codex/pdm-advanced`.

Lite part de la stable 2.4.11, avec les correctifs communs reportés : bootstrap DNS sur le réseau physique, détection IPv6 sans connexion périmée, prise en compte des changements IPv6 en direct/importés, fermeture du TUN sur anciens noyaux, cache des profils, arrêt du testeur de domaines et benchmark des profils personnels. DNSForge et DNS4EU restent dans le catalogue. Le paramètre adblock des fournisseurs reste dans les paramètres DNS avancés : il ne nécessite pas de préfiltre local.

Advanced conserve la bêta 2.4.15 et les correctifs de l’audit du 30 novembre.

## Maintenance et publication

Reporter les correctifs communs dans les deux branches ; garder les fonctionnalités supplémentaires sur Advanced. Ne pas fusionner Advanced intégralement dans Lite.

Ces branches sont des sources de développement, pas de nouvelles versions publiées. Le package Android historique est conservé ; elles ne sont pas installables côte à côte.

Depuis l’audit du 2 décembre, les mises à jour sont isolées :

| Édition | Pointeur stable | Pointeur bêta | Actifs APK attendus |
| --- | --- | --- | --- |
| Lite | `latest-lite` | `latest-lite-beta` | `PerfectDNSManager-Lite-latest.apk` / `PerfectDNSManager-Lite-latest-beta.apk` |
| Advanced | `latest-advanced` | `latest-advanced-beta` | `PerfectDNSManager-Advanced-latest.apk` / `PerfectDNSManager-Advanced-latest-beta.apk` |

Chaque pointeur doit porter `Build actuel : vX.Y.Z` (ou `vX.Y.Z-beta.N`) dans sa description. La stable ne doit pas être une prerelease. L’APK doit porter la métadonnée signée `app.perfectdnsmanager.EDITION` correspondant à l’édition installée, ainsi que le bon package et certificat. Aucun repli vers les anciens canaux ou un autre APK n’est autorisé. Un canal absent ne propose donc aucune mise à jour.

**Avant distribution** : attribuer les versions, adapter le workflow de publication aux deux éditions, préparer les pointeurs et la migration explicite depuis l’ancienne application. Le workflow reste limité aux builds manuels sans publication. Cet audit ne crée aucun canal ni aucune release.
