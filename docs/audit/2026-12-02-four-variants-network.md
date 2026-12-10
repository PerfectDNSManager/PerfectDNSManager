# Validation réseau des quatre variantes PDM — 2 décembre 2026

Travail local uniquement : aucun push, tag, APK public ou publication de release. Les APK testés sont des builds debug avec suffixe `.design`, pas des releases destinées à l'installation publique.

## Correctif applicatif

Dans les deux éditions, `TlsTrust` conserve le rejet d'un certificat serveur non approuvé sur Android 5/6 sans transmettre à agent15 4.0 une cause `CertPathValidatorException` que cette bibliothèque inspecte avec `getReason()` (API 24+). Avant correction, une véritable connexion DoQ rejetée sur Android 5 faisait planter le processus. Un test avec certificat auto-signé reproduit l'erreur sur l'ancien APK et passe sur les quatre variantes corrigées, sur API 21 et 36. La validation de la chaîne, du nom et de l'usage serveur demeure obligatoire. Aucun certificat de test n'est ajouté à l'application.

Dans Advanced, le profil généré Unbound + Yandex Family a été retiré : une vérification DoT authentifiée montre que ce serveur réécrit la requête DS de `com` en CNAME/SOA, ce qui empêche Unbound de valider DNSSEC. Les profils Family DoH et DoT restent disponibles ; les profils Unbound Basic/Safe restent disponibles. Les derniers APK ont été retestés sur les deux AVD, dans les deux canaux. Aucun assouplissement de DNSSEC.

## Matrice et protocole

- Lite stable : `app.perfectdnsmanager.design`.
- Lite bêta : `app.perfectdnsmanager.beta.design`.
- Advanced stable : `app.perfectdnsmanager.advanced.design`.
- Advanced bêta : `app.perfectdnsmanager.advanced.beta.design`.
- AVD propres à cette tâche : Android 5.0.2/API 21/x86 et Android 16/API 36/x86_64 avec pages de 16 384 octets. L'émulateur d'une autre tâche n'a pas été utilisé.
- 50 tests JVM Lite et 63 Advanced : aucun échec ; tâches Gradle exécutées pour stable et bêta.
- DoH Cloudflare et Control D ; DoQ : trois démarrages à froid et huit requêtes A/AAAA concurrentes à chaque démarrage, pour les huit combinaisons variante/AVD.
- DoT système : détection externe, sélection affichée, boutons de désactivation/réactivation et reprise sur les quatre variantes API 36. Le résolveur Android a authentifié Cloudflare et Control D. Le DNS privé Android n'existe pas sur API 21.
- IPv6 : préférence désactivée par défaut, migrations et choix explicite ; trafic autorisé avec Cloudflare/Control D dans les huit combinaisons. Bascule du trafic DNS-only via les paramètres vérifiée sur API 36. Avec ByeDPI, activation/désactivation du blocage vérifiée aussi sur API 21.
- Advanced sur les deux AVD : préfiltre, exceptions/rechargement/import, deux fournisseurs DoH, Unbound DoT avec DNSSEC et A/AAAA ; transport ByeDPI vérifié depuis une autre application/UID (TCP, réponse HTTP de 64 Kio, TLS/SNI, UDP, DNS), activation/désactivation, changement de fournisseur et arrêt du processus privé sans faux état connecté.
- Lite : les bibliothèques Unbound, ByeDPI et hev-socks5-tunnel sont absentes des deux APK. Elles sont présentes dans les deux Advanced.

## Unbound autonome : résultats et limite réseau

Les tests natifs vérifient la résolution A/AAAA, DNSSEC, le rejet d'un domaine DNSSEC invalide, les combinaisons de modes interdites et la fermeture pendant des requêtes en cours. Les deux Advanced passent ces tests sur API 21.

La récursion publique a expiré lors de passages sur le Wi-Fi virtuel API 36. Advanced stable passe après réinitialisation de la préparation ; Advanced bêta passe après passage sur eth0. L'accès IPv6 à l'hôte reste disponible sur eth0 : le blocage IPv6 de PDM n'a pas été activé pour ce changement d'interface. Le serveur DNS IPv6 virtuel `fec0::3` était signalé BROKEN par le résolveur Android. Cette corrélation ne prouve pas à elle seule la cause de chaque délai.

Le réseau hôte répond à une requête DNS envoyée à `192.0.2.254`, en UDP **et** TCP : le port 53 est intercepté. Une réussite publique dans cet environnement ne démontre donc pas une communication directe avec les racines Internet. Pour les deux Advanced API 36, un test isolé vérifie une racine contrôlée, le repli TCP, la délégation à un serveur faisant autorité distinct et ses réponses A/AAAA. Les règles NAT sont limitées à l'UID de la variante dans l'émulateur puis supprimées ; aucun pare-feu hôte n'est modifié. La table NAT manque dans l'image API 21, donc cette preuve contrôlée n'y est pas revendiquée. Les tests DNSSEC utilisent séparément les ancres de production.

Le catalogue VPN avec Unbound autonome et IPv6 autorisé par défaut présente encore des SERVFAIL/délais A/AAAA dans cet environnement. Les tests natifs autonomes réussis imposent explicitement IPv4 pour le transport amont. Le fonctionnement complet du mode autonome par défaut sur Internet reste donc **non validé** ici ; le succès du test contrôlé ne lève pas cette limite. Aucun changement spéculatif de routage IPv6 n'a été conservé.

## Magasin de certificats de l'ancien Android

Le test de départ avec le magasin d'origine API 21 échoue en DoH avec `SSLHandshakeException`. Des racines publiques actuelles, dont les racines Sectigo utilisées par Control D, ont été ajoutées uniquement au système de l'AVD jetable. Leur liste et leurs empreintes sont conservées dans `api21-added-public-roots.json`. Aucun contournement TLS ni ajout de racine à PDM. Les résultats réseau API 21 avec cette préparation ne garantissent pas la connexion de tous les fournisseurs sur une box dont le magasin système n'a jamais été mis à jour.

## Fiabilisation des tests

Le changement d'identifiant `Network` n'est pas une preuve obligatoire de reconstruction du VPN : Android peut le réutiliser. Le test vérifie les routes effectives et le trafic IPv6. Les sondes attendent la publication des routes par UID ; sur API 22+, elles lient explicitement leurs sockets DNS au VPN. Sans cette attente, une sonde pouvait être perdue ou recevoir une réponse du réseau hôte interceptant le port 53. Le catalogue comporte un contrôle négatif DoH local inaccessible qui doit répondre SERVFAIL, tout en laissant passer IPv6. Les journaux des premiers échecs restent conservés ; ils ne sont pas remplacés par des comptes rendus affirmant un premier passage sans erreur.

## Graphify et confidentialité

Graphify 0.9.124, commit `d249de367088771edfe9acbc9613583899cafc89`, installé dans un environnement Python isolé, sans installation de hooks. Extraction des sources principales Kotlin/Java/C/C++/AIDL avec `--code-only --no-cluster`, puis regroupement `--no-label`. Les deux étapes tournent dans un espace réseau isolé (`unshare -Urn`), environnement vidé des clés API, journal de requêtes désactivé. Aucun modèle IA appelé. Les graphes HTML utilisent une bibliothèque JavaScript locale avec empreinte vérifiée et une CSP interdisant les connexions réseau ; ouverture vérifiée hors réseau.

Graphes et provenance dans `audit-pdm/graphs/` : Lite 1 234 nœuds, Advanced 1 379. Limite du parseur : `DnsVpnService.kt`, `DotMonitorService.kt` et `native/adb/logging.h` sont partiellement extraits. Ce graphe statique ne remplace ni la lecture du code ni les tests de sécurité.

## Preuves locales

- `audit-pdm/network-fixed/` : APK debug, résultats JVM, journaux de tests initiaux/corrigés, matrice IPv6 supplémentaire, certificat de test négatif avant correction, validation DoT système, contrôle de récursion et inventaire SHA-256.
- `audit-pdm/network-catalogue/` : passage final du catalogue avec sondes liées au VPN quand l'API le permet.
- `audit-pdm/network-matrix/` : premiers essais, anciens APK de test et preuve du crash initial.
- `audit-pdm/graphs/index.html` : ouverture des deux graphes locaux ; `provenance.json` contient les empreintes des fichiers analysés.

Ces contrôles couvrent les scénarios décrits, pas tous les appareils ou toutes les conditions réseau. Les appareils ARM/Fire TV physiques n'ont pas été utilisés pendant cette passe.

## Catalogue final

- API 21 : advanced-stable (154 profils + contrôle négatif), advanced-beta (154 profils + contrôle négatif), lite-stable (113 profils + contrôle négatif), lite-beta (113 profils + contrôle négatif)
- API 36 : lite-stable (113 profils + contrôle négatif), lite-beta (113 profils + contrôle négatif), advanced-stable (154 profils + contrôle négatif), advanced-beta (154 profils + contrôle négatif)

Le catalogue complet précède le retrait du seul profil Unbound Yandex Family ; les huit profils Yandex restants ont ensuite été retestés dans les quatre combinaisons Advanced/AVD avec les APK finaux. Le passage Lite stable API 21 a enregistré un délai de démarrage VPN pour Control D ; le contrôle ciblé suivant passe. Les échecs initiaux restent dans les preuves. DNSForge passe au contrôle ciblé. Une commande de contrôle Digitale Gesellschaft était mal échappée : son résultat ne décrit pas le fournisseur ; la commande correctement échappée passe ensuite, avec réponses A/AAAA et IPv6 fonctionnel. Voir le journal corrected-command et son diagnostic séparé.

13 lignes avec réponse upstream absente/incomplète dans les diagnostics ; voir `network-summary.json`. Les résultats du DNS non chiffré restent affectés par l'interception du port 53.
