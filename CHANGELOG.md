# Changelog

## 2.4.18-beta.1 — 11 décembre 2026

- Gcore : le speedtest DoH/DoT utilise désormais les racines TLS complémentaires sur Android 5–7 ; correction absente des bêtas précédemment publiées. Vérification des noms de serveur conservée.

- Audit : corrections de sécurité Conscrypt 2.9.0, Bouncy Castle 1.87 et Kwik 0.12.5 ; compatibilité Android 5 conservée.
- Partage chiffré : liens reconstruits sur l’origine PDM autorisée et redirections HTTP désactivées pour protéger le jeton d’envoi.
- DoH3/DoQ : files et délais mieux bornés, suppression immédiate des minuteries annulées ; réglage DoH3 désormais exporté et restauré.
- Diagnostic de fuite DNS : une liste partiellement commune avec les résolveurs du FAI ne s’affiche plus comme un test sans fuite.
- TLS : les racines complémentaires sont réservées à Android 5–7 ; les appareils récents utilisent leur magasin de confiance.
- Nettoyage de cinq anciens textes de paramètres inutilisés dans les 12 langues ; correction des noms DNS de longueur maximale.
- Moniteur DoT : arrêt du pool de sondes protégé contre une vérification qui démarre simultanément.

- DoH3 (DNS sur HTTP/3/QUIC) dans Lite et Advanced : option dans les paramètres DNS avancés, profil Cloudflare, profils personnels `h3://` et mesure dans le speedtest. DoH reste affiché par défaut.
- Connexions chiffrées validées, sockets protégés du VPN, délais et tailles de réponses bornés, conservation des identifiants DNS et des chemins personnels encodés. Aucun repli silencieux vers DoH/HTTP2.
- Compatibilité Android 5/API 21 conservée : groupe cryptographique P-256 et adaptation des API Java du client HTTP/3. Aucun nouveau binaire natif.
- Correction TLS des anciennes box : ajout de trois racines publiques contrôlées par empreinte, sans désactiver la validation des certificats ni des noms de serveur.
- UncensoredDNS ajouté en DoH et DoT. Ses profils DoQ/DoH3 restent différés : les tests QUIC échouent depuis le réseau de validation, y compris avec un client indépendant.

## 2.4.17-beta.1 — 10 décembre 2026

- Bêta de transition Lite pour l’application historique : même package et même signature, mise à jour directe depuis 2.4.15-beta.1 sans désinstallation ni perte des préférences et profils enregistrés.
- Le canal historique `latest-beta` reste utilisé par cette variante ; les APK Lite bêta et Advanced bêta séparés conservent leurs propres canaux.
- Inclut Gcore, le speedtest des DNS personnels et les correctifs de sécurité de 2.4.16-beta.1. Les moteurs Advanced (Unbound, ByeDPI, préfiltre) restent réservés à l’APK Advanced ; un ancien profil Unbound est conservé pour récupération mais ne peut pas être activé dans Lite.
- Publication bêta uniquement : stable 2.4.11 inchangée.

## 2.4.16-beta.1 — 10 décembre 2026

Publication bêta uniquement ; stable 2.4.11 inchangée. Les APK Lite bêta et Advanced bêta sont indépendants : exportez/importez votre configuration pour changer d’application.

### audit sécurité et robustesse

- Speedtest DNS : tous les profils personnels pris en charge restent testés et affichés sous leur nom, même avec la même adresse qu’un preset ou les filtres de presets désactivés.
- DNS/VPN : rejet des fragments IPv4, longueurs incohérentes, paquets trop volumineux et réponses présentées comme requêtes avant allocation et mise en file amont.
- Mises à jour : contrôle de tous les signataires d’un APK multisigné ; rotation vers une nouvelle clé autorisée uniquement si sa chaîne inclut la clé actuellement installée, sans accepter un simple ancêtre commun.
- Import : conservation du caractère personnel des profils et des adresses IPv6 modifiées, pour éviter leur remplacement silencieux par un preset.
- Partage chiffré : réduction des copies mémoire lors de l’encodage et du déchiffrement, sans modifier le format ni le chiffrement.
- CI de compilation : jeton GitHub limité à la lecture et permissions restreintes sur le keystore temporaire.

### Gcore Public DNS

- Ajout de Gcore au catalogue, en DoH (`https://gcoredns.com/dns-query`), DoT (`gcoredns.com`) et DNS classique avec ses deux adresses IPv4 et ses deux adresses IPv6 officielles. Profils chiffrés vérifiés avec validation TLS, réponses A/AAAA et rejet DNSSEC invalide. Aucun DoQ non confirmé.
- Ordre Cloudflare, Control D, dns.sb conservé. Aucun changement de fournisseur par défaut.

### validation AVD et compatibilité TLS

- Android 5 à 6 : un certificat DoQ non approuvé est refusé proprement, sans crash de la bibliothèque TLS lors de l’analyse de l’erreur. La validation des certificats et des noms reste obligatoire.
- Tests : préparation du consentement VPN sur ancien Android, vérification des routes IPv6 effectives et liaison des sondes DoQ au réseau VPN pour éviter les courses de publication réseau.

### quatre applications indépendantes

- Lite stable conserve le package historique de la version classique. Lite bêta, Advanced stable et Advanced bêta ont chacune leur propre package et leurs propres données.
- Les paramètres proposent les quatre APK ; le canal de mise à jour est fixé par l’application installée. Une bêta ne remplace plus automatiquement la stable.
- Vérification du package, de l’édition, du canal et de la signature avant installation. Progression et annulation conservées.
- Navigation TV entre les variantes, noms distincts dans le lanceur et la notification VPN, commande ADB adaptée au package courant ; textes ajoutés dans les 12 langues.
- Suppression du parcours de désinstallation/export d’APK pour revenir à la stable et de sa permission de stockage public. L’export/import de configuration reste disponible.

### séparation Lite / Advanced

- Création de la branche Lite depuis la version classique ; fournisseurs et correctifs communs conservés, sans Unbound, ByeDPI ni préfiltre local.
- Noms de l’application et des APK identifiant l’édition.

## À publier

- Déplacement de « Autoriser les profils Adblock » dans les paramètres DNS avancés, avec navigation à la télécommande ajustée et conservation du choix enregistré.

## 2.4.11 — 6 novembre 2026

Version stable regroupant les améliorations testées dans les bêtas 2.4.1 à 2.4.10.

- Détection et affichage du DNS privé DoT configuré par Android/ADB ; activation et désactivation depuis PDM. Le DoT est présenté comme géré par Android.
- Fournisseur Digitale Gesellschaft, ordre des fournisseurs et navigation à la télécommande améliorés. DoH par défaut, autres protocoles activables dans les paramètres.
- Progression du téléchargement et de la vérification des mises à jour ; choix du canal bêta et parcours de retour à la stable clarifiés.
- Dons SideShift : montant libre dans les limites du prestataire, choix crypto/réseau dans les deux sens, recherche et favoris, interface adaptée aux box. Réception en USDT0/Polygon ; traitement de repli affiché avant le don.
- Rapports sécurisés : versions Android et noyau dans la rubrique appareil optionnelle, respect des sections choisies et textes localisés.
- Secrets de partage aléatoires de 20 caractères ; anciens partages toujours lisibles. Règles DNS indexées et interrupteurs corrigés.
- Bibliothèques natives reconstruites et contrôlées, dépendances compatibles modernisées, réduction du code et des ressources de l’APK.
- Relecture des 12 langues de l’application et des pages de présentation du site ; guides, traductions manquantes et descriptions des fonctions corrigés.
- Android 5/API 21 minimum, quatre architectures et pages mémoire de 16 Ko conservés. IPv6 reste autorisé par défaut.
- Numéro interne 20411 : mise à jour possible depuis la stable 2.4.0 et la bêta 2.4.10 sans désinstallation.

## 2.4.10-beta.1 — 5 novembre 2026

- Relecture des 12 langues : terminologie DNS/VPN, instructions ADB et Fire TV, pluriels, ponctuation et messages de diagnostic corrigés.
- Rapports, tests de débit et aperçus d’import traduits ; contrôles automatiques des clés et paramètres de traduction avant publication.
- Nouveaux partages sécurisés : secrets aléatoires de 20 caractères ; lecture des anciens partages conservée.
- Règles DNS : recherche indexée et correction des interrupteurs lors du recyclage des lignes.
- Rapports : génération isolée de l’écran, à partir d’un instantané des résultats et des rubriques sélectionnées.
- Dons : pause du suivi en arrière-plan, reprise au retour et cycle de vie WebView respecté.
- Bibliothèque ADB reconstruite depuis des sources épinglées pour les quatre architectures ; contrôles JNI renforcés et fermeture répétée sans double libération.
- Réduction du code et des ressources de l’APK, avec règles de conservation pour les sauvegardes et les appels natifs.
- Dépendances réseau/QUIC, coroutines et outils de compilation modernisés avec versions compatibles Android 5 ; catalogue des dépendances centralisé.
- Champs de saisie des profils corrigés ; métadonnées RSA compatibles API 21.
- Android 5 minimum et alignement 16 Ko conservés ; protection ciblée contre une incompatibilité R8 de l’écran principal sur Android 5 et contrôles de publication maintenus.

## 2.4.9-beta.1 — 2 novembre 2026

- Compatibilité mémoire 16 Ko : Conscrypt 2.8.0 et Argon2kt 1.6.0, sans hausse du minimum Android 5/API 21 et avec conservation des quatre architectures.
- Vérification automatique des bibliothèques natives et de l’alignement APK avant publication.
- Retrait des dépendances et ressources inutilisées ; mise à jour Gson/dnsjava.
- Bornes des messages DNS renforcées, import des profils indexé et protection des dialogues après destruction de l’écran.
- Contrôle SHA-256 du téléchargement Gradle. Rapport détaillé dans docs/audit/2026-11-02-maintenance-audit.md.

## 2.4.8-beta.1 — 2 novembre 2026

- Rapport sécurisé : version du noyau Linux dans la rubrique optionnelle Informations appareil, aux côtés d’Android, du niveau d’API, du modèle et de la version de PDM.

- Mise à jour : fenêtre persistante avec connexion, progression en pourcentage et volume téléchargé, vérification de signature et ouverture de l’installateur Android. Annulation réelle du téléchargement et erreurs visibles.
- Dons : écran TV compact, suppression du montant à saisir et de l’adresse de remboursement personnelle ; montant libre dans les limites SideShift.
- Recherche de blockchain et de crypto, sélection dans les deux sens, favoris locaux et couples courants proposés en premier.
- En cas d’échec de conversion, transfert vers le wallet PDM compatible dans la crypto d’origine, indiqué avant le don. Les réseaux sans wallet PDM configuré sont exclus.

## 2.4.7-beta.1 — 2 novembre 2026

- Dons : crypto et réseau au choix via SideShift, réception en USDT0 sur Polygon, minimum/maximum et estimation affichés avant création.
- Page de dons commune au site bêta et à l’application, avec QR pour continuer sur téléphone depuis une TV.
- Adresse de remboursement et mémo si nécessaire ; suivi du dépôt, expiration des adresses et protection contre les doubles créations.
- Conservation de la reconnaissance du DoT Android/ADB et de la réactivation en un clic de la 2.4.6-beta.1.

## 2.4.6-beta.1 — 2 novembre 2026

- Écran principal : reconnaissance du DNS privé DoT configuré dans Android ou via ADB, avec affichage du fournisseur et du profil réellement utilisés.
- Profil conservé après désactivation pour réactiver le même serveur en un clic, avec les autorisations Android/ADB habituelles.
- Les hôtes DoT inconnus sont ajoutés aux profils personnels ; la sélection est actualisée au retour dans PDM si le DNS Android a changé.
- Protection contre l’écrasement du profil pendant un changement ou une activation en cours.

## 2.4.5-beta.1 — 2 novembre 2026

- Paramètres : lorsqu’un DNS privé DoT est configuré, l’interrupteur de démarrage est remplacé par « DoT géré automatiquement par Android ». Son adresse reste affichée.
- L’interrupteur réapparaît si le DoT système est retiré, avec le choix précédent conservé. Navigation TV adaptée et traductions mises à jour dans les 12 langues.

## 2.4.4-beta.1 — 26 octobre 2026

- Télécommande : haut/bas reste dans la même colonne de la liste des fournisseurs DNS, y compris pendant le défilement. Gauche/droite permet de passer entre le fournisseur et ses profils.

## 2.4.3-beta.1 — 26 octobre 2026

- Ajout de Digitale Gesellschaft (Société Numérique, Suisse) : DoH, DoT et DoQ, sans filtrage ni profil DNS classique.
- Correction de la compatibilité DoQ avec les signatures TLS RSA-PSS sur Android (configuration Agent15), sans désactiver la validation des certificats.
- DoH visible par défaut ; DoT et DoQ selon les réglages existants. Ajout automatique aux catalogues déjà enregistrés, profils personnels conservés.

## 2.4.2-beta.2 — 26 octobre 2026

- Retour aux couleurs et à la présentation d’origine, abandon de la refonte graphique.
- Suppression du sélecteur à cases : DoH par défaut ; DoT, DoQ et DNS classique activables dans les paramètres, puis affichés dans les profils. Catalogue et profils personnels conservés.
- Conservation de toutes les corrections de la bêta précédente : IPv6, concurrence DoQ, erreurs DNS, DoT système dans les paramètres et au démarrage, sécurité, partage et optimisations réseau.
- Canal bêta désactivable, choix conservé au redémarrage ; bouton de retour à la stable avec vérification de signature, sauvegarde et export de l’APK lorsque Android impose une réinstallation.
- Cette bêta remplace 2.4.1-beta.design.1 ; la stable reste inchangée.

## 2.4.1-beta.design.1 — 26 octobre 2026

- Refonte graphique et filtres DoH / DoT / DoQ / UDP ; profils Adblock sur activation explicite.
- Cloudflare, Control D, dns.sb en tête ; retrait des presets Quad9, Surfshark et Mullvad.
- FDN : DNS classique réservé aux réseaux FDN/FFDN, DoH et DoT publics conservés.
- Correction des requêtes DoQ simultanées au démarrage ; erreurs DNS explicites en cas de panne amont.
- IPv6 autorisé par défaut, interrupteur vérifié en connexion active.
- Paramètres : détection du DNS privé DoT posé via ADB ou Android, même sans profil PDM enregistré. Explication de sa conservation par Android après redémarrage ; un ancien profil VPN ne remplace plus ce DoT automatiquement.
- Durcissement des liens de partage, des lectures réseau et des journaux ; mise à jour Bouncy Castle.

Validation : tests JVM et Android TV, matrice de 89 profils + contrôle négatif, site en 12 langues. Les tests physiques Firestick/Formuler restent à confirmer.

## 2.4.0 — 14 octobre 2026

### Fournisseurs et profils
- Ajout de **xdp.es Standard**, avec les protocoles DoH, DoT, DoQ et DNS classique.
- Ajout de **profils personnels Control D**, à partir du Resolver ID ou de l’adresse du résolveur, avec un nom d’appareil facultatif.
- Nouveau réglage **« Autoriser les profils Adblock »** : affiche les variantes antipublicité disponibles chez les fournisseurs du catalogue. Désactivé sur une nouvelle installation ; les utilisateurs qui affichaient déjà ces variantes conservent leur accès.
- Correction et migration des anciennes adresses DoQ NextDNS et Control D.

### Connexion et IPv6
- Correction de la perte de résolution DNS en DoH introduite dans la bêta 6 et signalée sur Fire Stick : le socket est initialisé avant sa protection par le VPN.
- **IPv6 est autorisé par défaut.** L’option « Désactiver IPv6 / Forcer IPv4 » contrôle réellement le blocage du trafic IPv6.
- À la première mise à jour, l’ancien blocage IPv6 est désactivé une seule fois, même s’il avait été activé manuellement : les anciennes préférences ne permettaient pas de distinguer ce choix de l’activation automatique. Il peut être réactivé ensuite et ce choix sera conservé.
- L’écran distingue désormais IPv6 indisponible et blocage activé dans PDM. L’autorisation IPv6 ne fournit pas de connectivité IPv6 à un réseau qui en est dépourvu.
- L’adresse IP reste affichée pendant les rafraîchissements, y compris sur une connexion lente.
- Meilleure gestion des changements de réseau, des sessions VPN et des connexions DoT.

### Sauvegardes, partage et mises à jour
- Imports plus tolérants : les profils invalides sont signalés sans rejeter toute la sauvegarde ; les profils personnels existants ne sont plus supprimés par la nouvelle validation.
- Modifier un profil prédéfini crée une copie personnelle. Les exports et la conservation des réglages sont corrigés.
- Copie des liens de partage uniquement sur demande, sans lecture automatique du presse-papiers ; compatibilité des codes de partage entre stable et bêta.
- Téléchargements de mises à jour et tests de débit plus fiables sur les connexions lentes ; nettoyage des anciens APK en cache.
- Correction de l’affichage de certains résultats des tests DNS et de blocage, et de l’ouverture de l’application depuis les notifications.

### Sécurité et compatibilité
- Validation renforcée des réponses DNS, des profils, des imports et des règles de réécriture.
- Vérification des redirections, du paquet et de la signature des mises à jour ; limites sur les données réseau reçues.
- Renforcement des contrôles TLS, des échanges ADB et du cycle de vie du VPN ; mise à jour de BouncyCastle.
- Corrections de compatibilité Android 5 et de traductions.

### Validation
- 22 tests JVM et lint Android réussis sur la version candidate.
- Tests sur émulateurs Android 13 et Android TV 12 : DNS/HTTPS, migrations et passage IPv6 avec blocage OFF → ON → OFF.
- La validation sur Fire Stick physique et sur les modèles Formuler de l’issue #2 reste à confirmer.

Installation stable : [APK](https://github.com/PerfectDNSManager/PerfectDNSManager/releases/latest/download/PerfectDNSManager-latest.apk) ou code Downloader **9909387** (ancien code **2759555** toujours disponible).

Les notes détaillées des étapes de validation sont conservées dans les fichiers `BETA-2.4.0*.md` et `docs/audit/`.
