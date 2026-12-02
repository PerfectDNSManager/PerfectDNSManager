# Quatre applications PDM indépendantes — 2 décembre 2026

La version classique devient Lite stable, sans changement de son package de production. Les autres variantes s’installent à côté :

| Application | Package de production | Pointeur de mise à jour |
| --- | --- | --- |
| Lite stable | `app.perfectdnsmanager` | `latest-lite` |
| Lite bêta | `app.perfectdnsmanager.beta` | `latest-lite-beta` |
| Advanced stable | `app.perfectdnsmanager.advanced` | `latest-advanced` |
| Advanced bêta | `app.perfectdnsmanager.advanced.beta` | `latest-advanced-beta` |

Le namespace Kotlin/JNI reste `app.perfectdnsmanager` : les classes et méthodes natives ne changent pas de nom. Le FileProvider utilise l’applicationId propre à chaque APK. Chaque package a ses propres préférences, clés ADB et permissions. Les identifiants Debug ajoutent `.design` ; aucune nouvelle application signée avec la clé de publication n’a été distribuée.

## Comportement

Les paramètres / À propos présentent les quatre variantes, avec la variante courante désactivée et identifiée. Une confirmation explique l’installation séparée et l’indépendance des réglages. Le téléchargement conserve sa progression, son annulation et la vérification de signature. Le choix d’une autre variante ne modifie jamais le canal de la version courante. L’ancienne préférence `beta_updates_enabled` est supprimée et ignorée par l’updater.

Une mise à jour automatique exige le package, l’édition et le canal courants. Une installation explicitement demandée peut accepter un autre des quatre packages, mais exige son édition/canal exacts et un certificat compatible avec celui de l’application courante. Un APK ne correspondant pas au canal demandé, ou signé avec une clé inconnue, est refusé. Un pointeur absent affiche un message d’indisponibilité pour les demandes manuelles ; aucun repli sur le premier APK ou le canal historique commun.

L’ancien parcours de retour à une stable plus ancienne (exporter l’APK en stockage public puis désinstaller) et sa permission WRITE_EXTERNAL_STORAGE sont retirés. L’export/import de configuration existant est conservé. Pour reprendre la stable déjà installée, on peut simplement ouvrir son application. Android n’autorise qu’un VPN actif à la fois, et le DNS privé natif reste partagé au niveau du système.

Navigation télécommande adaptée pour sauter la variante courante et parcourir les trois autres boutons. Noms des variantes dans le lanceur et la notification/session VPN. L’aide ADB Firestick affiche le package réellement installé. Les huit nouveaux textes sont présents dans les douze langues ; les noms de marques restent communs.

## Validation

- Quatre compilations APK Debug et APK de tests réussies : Lite stable/bêta et Advanced stable/bêta. Builds de chaque édition : 50 + 63 = **113 tests unitaires**, zéro échec/erreur.
- Lint complet : zéro erreur, 340 avertissements Lite / 346 Advanced. Les avertissements conservés incluent des textes/modernisations et ressources historiques ; aucune suppression globale des contrôles.
- Contrôle des traductions : 509 ressources × 12 langues Lite, 527 × 12 Advanced. Alignement ELF/ZIP 16 Kio et présence des quatre ABI validés sur chacun des quatre APK. minSdk reste 21 ; pas de nouvelle matrice matérielle ARM ou Android 5 dans ce passage.
- Les **quatre APK sont installés simultanément** sur l’AVD API 36 à pages de 16 Kio, sans collision de package ou FileProvider.
- **26 tests Android réussis** : 6 Lite stable, 6 Lite bêta, 7 Advanced stable et 7 Advanced bêta. Ils couvrent l’identité des quatre APK, les vérifications des installations explicites et automatiques, le refus d’une clé de test différente, les boutons des paramètres et le parcours de focus, l’ancienne préférence bêta sans effet sur le canal, la commande ADB, la progression/annulation/refus d’APK invalide, Argon2 et le chargement du JNI Unbound sur Advanced.
- Un premier essai du téléchargeur a été bloqué par une fenêtre ANR de **com.android.systemui** dans l’émulateur. Après fermeture du dialogue système, les mêmes tests, sans assouplissement des assertions, passent pour les quatre applications.

Les sorties, empreintes et contrôles natifs sont conservés dans `2026-12-02-four-applications.json`. Les APK locaux signés avec la clé Debug sont dans `audit-pdm/four-variants/` du workspace ; ils ne sont pas des releases à distribuer.

## Publication et migration restant à préparer

Aucun APK public, tag ni release modifié. Le workflow reste limité aux builds manuels sans publication ; son sélecteur de canal construit le package correspondant. Voir `EDITIONS.md` pour les noms exacts d’actifs et métadonnées des pointeurs.

Les anciennes bêtas déjà distribuées partagent encore le package historique. Elles ne deviennent pas des applications indépendantes par cette seule modification du code. Pour la prochaine publication, il faudra attribuer une versionCode Lite stable supérieure aux anciennes versions installées, préparer les quatre pointeurs et les liens publics, et expliquer l’export/import vers les nouvelles applications. Les anciens liens de téléchargement classiques doivent continuer de viser Lite stable exclusivement. Aucun code de production permettant de publier n’a été réactivé.
