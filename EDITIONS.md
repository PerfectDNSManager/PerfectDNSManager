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

Ces branches sont des sources de développement, pas de nouvelles versions publiées. Avant toute distribution, attribuer les numéros de version et définir les identifiants/actifs/canaux de mise à jour distincts : le mécanisme historique `latest-beta` est encore commun. Le workflow de ces branches est limité aux builds manuels sans publication tant que ces canaux ne sont pas séparés. Le package Android historique est conservé à ce stade ; les deux branches ne sont pas encore des applications installables côte à côte.
