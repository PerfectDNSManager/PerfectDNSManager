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

Les quatre applications sont désormais distinctes. Le namespace Kotlin/JNI reste commun, mais chaque package possède ses propres données, FileProvider et mises à jour.

| Application | Package Android | Canal de mise à jour | Actif APK |
| --- | --- | --- | --- |
| Lite stable (classique) | `app.perfectdnsmanager` | `latest-lite` | `PerfectDNSManager-Lite-latest.apk` |
| Lite bêta | `app.perfectdnsmanager.beta` | `latest-lite-beta` | `PerfectDNSManager-Lite-latest-beta.apk` |
| Advanced stable | `app.perfectdnsmanager.advanced` | `latest-advanced` | `PerfectDNSManager-Advanced-latest.apk` |
| Advanced bêta | `app.perfectdnsmanager.advanced.beta` | `latest-advanced-beta` | `PerfectDNSManager-Advanced-latest-beta.apk` |

Compilation depuis la branche de l’édition : `bash ./gradlew :app:assembleRelease -PpdmChannel=stable` ou `-PpdmChannel=beta`. Les builds Debug ajoutent `.design` au package de chaque variante. Le canal explicite détermine aussi le nom affiché, le suffixe de version et le backend stable/bêta. Sans propriété, le suffixe du fichier `version.properties` choisit le canal. Une bêta sans suffixe configuré utilise `beta.0`, à remplacer par le numéro de publication avant distribution.

Les paramètres proposent les quatre APK ; la variante courante est indiquée. Installer une autre variante ne remplace pas l’application courante. L’ancienne préférence bêta est supprimée et ne peut plus rediriger les mises à jour. Les configurations restent séparées : utiliser l’export/import existant pour les transférer. Android n’autorise qu’un VPN actif à la fois ; le DNS privé natif demeure un réglage système partagé.

Chaque pointeur doit porter `Build actuel : vX.Y.Z` (ou `vX.Y.Z-beta.N`) dans sa description. La stable ne doit pas être une prerelease. L’APK doit porter les métadonnées signées `app.perfectdnsmanager.EDITION` et `app.perfectdnsmanager.CHANNEL`, le package exact et une signature compatible avec l’application courante. Une mise à jour automatique vérifie exclusivement la variante courante. Seule une installation explicitement demandée dans les paramètres peut viser une autre variante. Aucun repli vers les anciens canaux ou un autre APK. Un canal absent affiche un message d’indisponibilité lors d’une demande manuelle.

**Avant distribution** : attribuer les numéros de version, adapter et valider la publication des quatre pointeurs et prévoir la migration des anciennes bêtas. Les anciennes bêtas déjà distribuées partagent encore le package historique ; elles ne deviennent pas magiquement des APK indépendants. La future Lite stable devra avoir un versionCode supérieur aux versions historiques pour permettre une mise à jour sans désinstallation. Les nouvelles bêtas et Advanced s’installent à côté, avec leurs propres données. Les liens historiques du site/Downloader doivent continuer de viser Lite stable exclusivement.

Le workflow permet de choisir le canal pour un build manuel, mais la publication reste bloquée. Aucun pointeur, APK public ou release n’est créé par cette modification.
