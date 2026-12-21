# Changelog

## 2.4.35-beta.1 — 21 décembre 2026

- Gcore et les autres profils DoT intégrés. Quand le VPN de PDM est actif, le test de vitesse peut retrouver les adresses du fournisseur via le DNS du réseau sous-jacent, même si le DNS actif ne répond pas pour ce nom.
- Si la première connexion échoue, PDM réutilise une autre adresse déjà trouvée quand elle est disponible. La deuxième tentative évite ainsi une nouvelle recherche du nom.
- Les profils DoT personnels conservent le résolveur choisi. Le filtrage des applications, le réglage IPv6 et la vérification des certificats restent inchangés.

## 2.4.34-beta.1 — 20 décembre 2026

- Gcore et test de vitesse. Si la première mesure DoT échoue, PDM essaie une autre adresse du même serveur quand elle est disponible. La sonde DoT évite de repasser par le VPN de PDM.
- Quand plusieurs fournisseurs répondent en IPv4 et qu’aucun ne répond en IPv6 en DNS classique, un message l’indique à la fin du test. Le détail par adresse reste visible.
- Quand les options avancées sont désactivées, une restauration met en pause le préfiltre local et le transport facultatif. Vos listes sont conservées.
- PDM reconnaît mieux les profils personnels après restauration, même si une IPv6 est écrite différemment, si la casse d’un nom DoT change ou si le champ du serveur secondaire est vide. La sélection suit aussi les modifications et suppressions du profil correspondant.
- Si la liste locale des profils est endommagée, PDM récupère les lignes complètes et garde une copie privée du contenu d’origine avant la première modification.
- En cas d’échec de connexion DoQ ou DoH3, PDM peut essayer une autre adresse du même fournisseur. Le test de vitesse tient compte des adresses alternatives et de votre réglage IPv6.
- Les requêtes DoQ en cours résistent mieux à la fermeture d’un autre flux. Sur les appareils compatibles, deux requêtes DoH3 peuvent partager la connexion en parallèle.
- En cas de surcharge, PDM signale les demandes refusées et évite de transmettre les demandes périmées. Unbound limite les réveils au repos et réutilise ses fichiers intégrés lors des reconnexions.
- Les tailles de mise à jour s’affichent dans la langue choisie. La réinitialisation des DNS indique plus clairement ce qu’elle effacera. Android 5 et les quatre architectures restent pris en charge.

## 2.4.33-beta.1 — 18 décembre 2026

- Restauration des profils. Si une sauvegarde contient des doublons de fournisseurs intégrés et que tous ses profils personnels sont refusés, PDM conserve vos profils locaux. Vous pouvez toujours les effacer en restaurant une liste explicitement vide.
- Sélection DNS. Si l’import renumérote un profil, PDM retrouve votre sélection grâce au protocole et aux adresses DNS. En cas de correspondance ambiguë, PDM évite de choisir un autre profil à votre place.
- Profils indépendants. Modifier ou supprimer un profil local ne change plus une sélection importée qui utilise le même identifiant pour une adresse différente.
- Bilan de restauration. Le compteur indique les profils personnels effectivement enregistrés, sans ajouter les fournisseurs intégrés.
- Unbound autonome. L’amorçage démarre en arrière-plan dès l’ouverture du moteur. PDM limite les recherches anticipées de serveurs de noms pour accélérer la première réponse. DNSSEC reste activé et le relais DoT reste inchangé.
- Compatibilité. Les tests de suivi du VPN et de consentement Android utilisent les API récentes quand elles sont disponibles. Android 5 et les quatre architectures restent pris en charge.

## 2.4.32-beta.1 — 17 décembre 2026

- Sauvegardes. Une liste de profils ou de comptes NextDNS entièrement incompatible laisse vos données locales intactes. L’aperçu signale les refus avant confirmation. Les profils archivés sur la box survivent à la restauration.
- Sélection DNS. Une sauvegarde complète sans DNS sélectionné efface le choix dans PDM. Si la sélection a été exclue de la sauvegarde, le choix actuel est conservé tant qu’il reste disponible. Une sélection incompatible est signalée.
- Profils personnels. Les anciens noms sur plusieurs lignes sont remis sur une ligne pour permettre l’export. Les nouvelles saisies refusent les caractères de contrôle.
- Réécritures. Les règles importées restent en pause si les paramètres DNS avancés sont désactivés.
- NextDNS. La confirmation indique combien de variantes seront supprimées et prévient si une adresse restera disponible. La liste des variantes est réutilisée tant que les profils, les comptes et la langue restent identiques.
- Unbound autonome. Les deux serveurs racine testés pour chaque famille réseau sont interrogés en parallèle. Le cache du résolveur actif est amorcé en arrière-plan. DNSSEC reste activé et le mode autonome reste indépendant des fournisseurs.
- VPN. Réordonner la liste des applications exclues ne relance plus le tunnel. Moins de copies en mémoire lors de la réécriture des requêtes DNS.
- Compatibilité. Suivi des réseaux physiques et découverte locale ADB adaptés aux versions récentes d’Android. Les anciens chemins restent disponibles à partir d’Android 5 pour le DNS et d’Android 11 pour l’appairage sans fil. Les quatre architectures sont conservées.

## 2.4.31-beta.1 — 17 décembre 2026

- Profils et réécritures. PDM corrige les identifiants absents ou en double à la restauration. Supprimer une entrée conserve les autres et leur sélection. Les règles reconnaissent aussi les noms avec un point final, quelle que soit la casse.
- Démarrage. Après le passage du DoT système au DoH, une ancienne configuration ADB ne bloque plus la reconnexion. Si un DNS privé strict est actif, Android garde la main.
- Sauvegardes. Une liste vide efface les anciennes exclusions ou les anciens domaines. Les rubriques absentes restent inchangées. PDM signale les limites avant un nouvel ajout et accepte les anciennes listes trop longues dans les limites du nouveau format.
- Préfiltre. Avant la restauration, le résumé indique si le filtre et la liste intégrée sont actifs, avec le nombre de domaines bloqués et autorisés.
- NextDNS. Si vous exportez le DNS sélectionné sans le compte, son adresse réapparaît seule dans la liste. La confirmation de suppression précise quel compte et quelles variantes seront supprimés.
- Diagnostics. Une IPv6 devenue indisponible disparaît du statut. Désactiver tous les domaines de test évite toute requête de blocage. Le rapport partagé reprend les mesures de tous les domaines actifs et demande un nouveau test si le réseau ou le DNS a changé.
- VPN. Lors du changement de réglage IPv6, PDM garde l’ancienne interface le temps qu’Android établisse la nouvelle. Cela évite de perdre les routes du DNS classique pendant la transition sur Android 16.
- DoQ et DoH/3. Pour joindre le fournisseur, PDM peut utiliser une adresse IPv6 en l’absence d’IPv4, si le blocage IPv6 est désactivé.
- Performances. Les modifications de profils passent en arrière-plan et ne réécrivent plus le catalogue intégré. Le comparatif DNS signale les protocoles des profils personnels inclus dans le test.
- Compatibilité maintenue à partir d’Android 5.0, y compris les box 32 bits. Cette mise à jour est réservée au canal bêta.

## 2.4.30-beta.1 — 17 décembre 2026

- Restauration. Les interrupteurs, notamment le blocage IPv6 et la reconnexion, reflètent immédiatement les réglages importés. Les exclusions d’applications sont appliquées au VPN en cours, sans reconnexion manuelle.
- Préfiltre. Les longues listes de domaines accentués restent lisibles en entier et ne bloquent plus le démarrage du VPN. La liste intégrée est triée avant l’installation. Les changements simultanés sont regroupés.
- Sauvegardes. Seuls les profils personnels sont exportés avec vos réglages. Le catalogue intégré est reconstitué à la restauration. Les anciennes sauvegardes mixtes restent acceptées, y compris au-delà de 512 entrées lorsque les profils intégrés font dépasser ce seuil.
- Profils. NextDNS, Control D et l’ajout manuel respectent les protocoles activés. Les identifiants NextDNS invalides sont signalés et les doublons ne sont comptés qu’une fois.
- Test de vitesse DNS. Le classement tient compte du temps de connexion pour tous les protocoles. Le détail affiche séparément la première requête et la suivante. Une croix indique une tentative sans réponse valide.
- Mises à jour. La vérification des canaux stable et bêta se fait en parallèle. Si un canal est indisponible, PDM ne confirme plus à tort que l’application est à jour.
- Compatibilité maintenue à partir d’Android 5.0, avec les quatre architectures et les pages mémoire de 16 Ko.

## 2.4.29-beta.1 — 17 décembre 2026

- PDM cible désormais Android 16 (API 36). L’installation reste possible à partir d’Android 5.0 (API 21), y compris sur les anciennes box.
- Sur Android 15 et 16, les écrans de PDM tiennent compte des barres système, des découpes de l’écran et du clavier pour garder les boutons et les champs accessibles.
- Les tests Android vérifient que le VPN utilise bien la route de PDM avant de mesurer les réponses DNS. Cette correction concerne les mesures automatisées et conserve les délais de connexion de l’application.

## 2.4.28-beta.1 — 16 décembre 2026

- Unbound autonome peut désormais récupérer une première recherche DNS si Android refuse brièvement les envois au démarrage. En cas de réponse SERVFAIL vide reçue en une seconde ou moins, PDM attend 350 ms et réessaie une seule fois avec le même résolveur.
- Le VPN initialise les clients DoH et DoQ uniquement si le profil sélectionné en a besoin. Les autres profils évitent ce travail au démarrage.
- La validation DNSSEC, le choix du fournisseur, le réglage IPv6 et la prise en charge d’Android 5 sont conservés.

## 2.4.27-beta.1 — 16 décembre 2026

- Unbound autonome vérifie au démarrage si les serveurs racine répondent en IPv6. Si la box annonce une connexion IPv6 inutilisable et que le DNS fonctionne en IPv4, Unbound utilise IPv4 pour joindre les serveurs.
- Les recherches d’adresses IPv4 et IPv6 restent disponibles. Le réglage « Bloquer l’IPv6 », les profils Unbound avec fournisseur DoT et la compatibilité avec Android 5 sont conservés.

## 2.4.26-beta.1 — 16 décembre 2026

- Correction des échecs intermittents de DNS sur QUIC (DoQ) avec Digitale Gesellschaft et les profils Standard, Normal, Clean et Hard de DNSForge.
- Le VPN de PDM et le test de vitesse envoient désormais la fin de la requête avec les données. Cela évite les attentes de cinq secondes observées lors des recherches d’adresses IPv4 et IPv6, y compris lorsque plusieurs requêtes partent en même temps.
- Vos profils et vos réglages sont conservés. PDM continue d’utiliser le serveur choisi en DoQ sans changer de protocole.

## 2.4.25-beta.1 — 16 décembre 2026

- Anciennes box. Les réglages DNS et l’aide ADB utilisent des icônes intégrées. Les indications d’état, les actions Supprimer et Arrêter et le classement du test de vitesse restent lisibles sur Android 5 dans les 12 langues.
- Langues. Si la box ne sait pas afficher un drapeau, PDM affiche le code de la langue. Le menu conserve le nom de la langue et propose son nom en anglais si la police ne prend pas en charge son alphabet.
- Android TV. Les deux options de restauration des DNS s’affichent sur des lignes séparées. La suppression des profils personnels demande toujours confirmation. Dans la section de configuration, la télécommande sélectionne d’abord l’export.
- Connexions chiffrées. PDM contrôle plus précisément les certificats des résolveurs et conserve les certificats racines complémentaires nécessaires sur Android 5 à 7. Le client ADB intégré limite ses connexions à l’appareil local.
- DNS sur QUIC. Si un flux se ferme prématurément, PDM retente la requête une seule fois sur le même serveur. Ce problème a été observé avec DNSForge.
- Performances. Les sections Configuration et À propos se chargent à l’ouverture. L’APK contient moins de ressources graphiques. Android 5, les quatre architectures et la prise en charge des pages mémoire de 16 Ko sont conservés.

## 2.4.24-beta.1 — 16 décembre 2026

- DNS classique. Vous pouvez modifier les deux adresses IPv6. Changer ou effacer une IPv4 efface l’ancienne IPv6 associée, sauf si vous l’avez renseignée vous-même pendant la modification. Un simple changement de nom conserve vos adresses.
- Profils personnels. Supprimer le profil sélectionné ou réinitialiser les profils efface la sélection et arrête le VPN de PDM. Le DNS privé géré par Android reste inchangé.
- NextDNS. Les profils ajoutés depuis la fiche du fournisseur sont aussi testés en DoH, DoH3, DoQ et DoT. Leurs variantes restent regroupées sous le même identifiant dans les sauvegardes.
- Restauration. Le catalogue et les descriptions des profils intégrés sont à jour dès l’import. Vous pouvez modifier un profil intégré pour créer une copie personnelle. Seuls les profils personnels peuvent être supprimés.
- Android TV. Le test de vitesse réutilise les lignes déjà affichées et conserve le focus de la télécommande. La préparation des sauvegardes et de l’aperçu d’import passe en arrière-plan.
- Optimisations du traitement des requêtes DNS et de la lecture des réponses DoH3. Unbound occupe moins de place dans l’APK. Android 5, les quatre architectures et les pages mémoire de 16 Ko restent pris en charge.

## 2.4.23-beta.1 — 15 décembre 2026

- FDN propose uniquement les serveurs ns0 et ns1 en DoH et en DoT.
- Les anciens profils prédéfinis FDN en DNS classique et en Unbound disparaissent du catalogue, même si les DNS opérateurs sont activés. Le test de vitesse exclut les anciens profils classiques.
- La mise à jour et la restauration d’une sauvegarde conservent les profils personnels. Si vous utilisiez un profil FDN retiré, sélectionnez à nouveau ns0 ou ns1 en DoH ou en DoT.

## 2.4.22-beta.1 — 15 décembre 2026

- Pour les DNS classiques, PDM utilise les adresses IPv6 principales et secondaires du profil lorsque le blocage IPv6 est désactivé. En cas d’absence de réponse, il réessaie en IPv4 sur le même profil. Le réglage reste désactivé par défaut.
- Le test de vitesse distingue les adresses IPv4 et IPv6 accessibles, y compris celles des profils personnels. Chaque mesure correspond à l’adresse indiquée.
- La réinitialisation complète efface les données locales de PDM, y compris les règles de réécriture, les profils et les appairages. Après confirmation, Android ferme PDM. Rouvrez l’application pour repartir de zéro.
- Modifier les règles de réécriture ne démarre plus le service VPN à l’arrêt. Les changements s’appliquent à la connexion active sans redémarrage.
- Les erreurs de mise à jour distinguent les fichiers illisibles, les versions différentes ou plus anciennes, les erreurs de canal et les problèmes de signature. Les messages sont disponibles dans les 12 langues.
- Android 5 minimum, quatre architectures et compatibilité avec les pages mémoire de 16 Ko conservés.

## 2.4.21-beta.1 — 15 décembre 2026

- PDM réunit Lite et Advanced dans une seule application. Unbound, le préfiltre local et ByeDPI restent facultatifs et désactivés par défaut.
- Dans Paramètres → À propos, un interrupteur permet de recevoir les bêtas ou d’attendre la prochaine mise à jour stable. Le paquet classique conserve les réglages existants.
- Si vous avez installé une bêta séparée, consultez le [guide de transfert des réglages](EDITIONS.md) avant de la supprimer.
- La liste des fournisseurs applique vos préférences en une seule passe. Ouvrir ou fermer un groupe de profils conserve le focus de la télécommande sur son en-tête.
- Désactiver les fonctions avancées désactive toutes les règles de réécriture en une seule sauvegarde. Les listes et les profils personnels sont conservés.
- PDM contrôle la taille du téléchargement puis la version de l’APK en plus du canal, du paquet et de la signature. Un téléchargement incomplet affiche une erreur de téléchargement.
- Les boutons utilisent le même mécanisme de focus sur les anciennes box et les appareils récents. Les panneaux d’état et de rapport sur TV sont allégés et la fenêtre d’ajout de profil conserve un fond opaque.
- Le sélecteur d’exclusions VPN regroupe les applications lançables sur mobile et sur TV sans doublons. Les exclusions déjà enregistrées restent modifiables.
- Correction des compteurs anglais et de l’affichage d’une adresse IP indisponible dans les 12 langues. Nettoyage des icônes dupliquées et ajustement de la densité de la bannière TV.
- Android 5 minimum, quatre architectures et compatibilité avec les pages mémoire de 16 Ko conservés.

## 2.4.20-beta.1 — 15 décembre 2026

- Le classement DNS écarte les réponses en erreur, vides ou tronquées. Les profils personnels restent identifiables et un test arrêté conserve ses résultats partiels.
- Le VPN et le test DoH vérifient les réponses de la même façon. Les serveurs DoH personnalisés doivent renvoyer le type application/dns-message. La lecture des trames HTTP/3 a été corrigée.
- Les tests de débit utilisent HTTPS, consomment moins de mémoire lors des envois et libèrent les connexions à l’arrêt. Les serveurs uniquement HTTP ne sont plus proposés.
- Au démarrage, PDM vérifie à nouveau le profil et les préférences avant de relancer le VPN. Les diagnostics cherchent un réseau physique disposant de DNS.
- Affichage et traductions corrigés dans les 12 langues. Kotlin passe à 2.3.21 et SLF4J à 2.0.20. Android 5 minimum, quatre architectures et prise en charge des pages de 16 Ko conservés.
- UncensoredDNS reste disponible en DoH et DoT. Son profil DoH3 reste en attente de résultats fiables.

## 2.4.19-beta.1 — 11 décembre 2026

- Lite et Advanced sont désormais construits depuis une seule base de code. Les corrections, traductions, fournisseurs et dépendances sont communs ; chaque modification déclenche les contrôles des deux éditions.
- Les APK et identifiants existants sont conservés, y compris la bêta installable par-dessus l’application classique. Unbound, ByeDPI et les données du préfiltre restent exclusivement dans l’APK Advanced ; Lite ignore leurs réglages importés.
- DoH3 : catalogue étendu aux adresses vérifiées de Control D, NextDNS, AdGuard, DNS.SB, Google, Digitale Gesellschaft et xdp.es, en plus de Cloudflare. DoH reste le choix par défaut ; DoH3 et les profils Adblock restent activables séparément dans les paramètres.
- Profils personnels : choix DoH3 dans les assistants NextDNS et Control D ; chemins et noms d’appareils Control D conservés. Les libellés de protocole NextDNS utilisent les traductions existantes. Formulaires défilants et suppression correcte des profils NextDNS DoH3.
- Aucun profil DoH3 ajouté pour un fournisseur dont les essais n’ont pas abouti. UncensoredDNS annonce ce protocole, mais n’a pas pu être validé depuis le réseau de test.
- Publication réservée au canal bêta. Version stable inchangée.

## 2.4.18-beta.1 — 11 décembre 2026

- Gcore : le speedtest DoH/DoT utilise désormais les racines TLS complémentaires sur Android 5–7 ; correction absente des bêtas précédemment publiées. Vérification des noms de serveur conservée.

- Audit : corrections de sécurité Conscrypt 2.9.0, Bouncy Castle 1.87 et Kwik 0.12.5 ; compatibilité Android 5 conservée.
- Partage chiffré : liens reconstruits sur l’origine PDM autorisée et redirections HTTP désactivées pour protéger le jeton d’envoi.
- DoH3/DoQ : files et délais mieux bornés, suppression immédiate des minuteries annulées ; réglage DoH3 désormais exporté et restauré.
- Diagnostic de fuite DNS : une liste partiellement commune avec les résolveurs du FAI ne s’affiche plus comme un test sans fuite.
- TLS : les racines complémentaires sont réservées à Android 5–7 ; les appareils récents utilisent leur magasin de confiance.
- Nettoyage de cinq anciens textes de paramètres inutilisés dans les 12 langues ; correction des noms DNS de longueur maximale.
- Moniteur DoT : arrêt du pool de sondes protégé contre une vérification qui démarre simultanément.
- Advanced : Unbound 1.26.3 et OpenSSL 3.5.10, correctifs de sécurité et cache de compilation native lié aux versions/options/NDK.
- Advanced : hev-socks5-tunnel 2.21.0 et ses sous-modules, corrections des sessions UDP/TCP, de l’arrêt et de la consommation mémoire sur pages 16 Ko.

- DoH3 (DNS sur HTTP/3/QUIC) dans Lite et Advanced : option dans les paramètres DNS avancés, profil Cloudflare, profils personnels `h3://` et mesure dans le speedtest. DoH reste affiché par défaut.
- Connexions chiffrées validées, sockets protégés du VPN, délais et tailles de réponses bornés, conservation des identifiants DNS et des chemins personnels encodés. Aucun repli silencieux vers DoH/HTTP2.
- Compatibilité Android 5/API 21 conservée : groupe cryptographique P-256 et adaptation des API Java du client HTTP/3. Aucun nouveau binaire natif.
- Correction TLS des anciennes box : ajout de trois racines publiques contrôlées par empreinte, sans désactiver la validation des certificats ni des noms de serveur.
- UncensoredDNS ajouté en DoH et DoT. Ses profils DoQ/DoH3 restent différés : les tests QUIC échouent depuis le réseau de validation, y compris avec un client indépendant.

## 2.4.16-beta.1 — 10 décembre 2026

Publication bêta uniquement ; stable 2.4.11 inchangée. Les APK Lite bêta et Advanced bêta sont indépendants : exportez/importez votre configuration pour changer d’application.

### audit sécurité et robustesse

- Speedtest DNS : tous les profils personnels pris en charge restent testés et affichés sous leur nom, même avec la même adresse qu’un preset ou les filtres de presets désactivés.
- DNS/VPN : rejet des fragments IPv4, longueurs incohérentes, paquets trop volumineux et réponses présentées comme requêtes avant allocation et mise en file amont.
- Mises à jour : contrôle de tous les signataires d’un APK multisigné ; rotation vers une nouvelle clé autorisée uniquement si sa chaîne inclut la clé actuellement installée, sans accepter un simple ancêtre commun.
- Import : conservation du caractère personnel des profils et des adresses IPv6 modifiées, pour éviter leur remplacement silencieux par un preset.
- Partage chiffré : réduction des copies mémoire lors de l’encodage et du déchiffrement, sans modifier le format ni le chiffrement.
- CI de compilation : jeton GitHub limité à la lecture et permissions restreintes sur le keystore temporaire.
- Advanced : retrait effectif du preset Unbound/Yandex Family déjà sauvegardé, y compris comme sélection précédente ; profils personnels conservés.

### Gcore Public DNS

- Ajout de Gcore au catalogue, en DoH (`https://gcoredns.com/dns-query`), DoT (`gcoredns.com`) et DNS classique avec ses deux adresses IPv4 et ses deux adresses IPv6 officielles. Profils chiffrés vérifiés avec validation TLS, réponses A/AAAA et rejet DNSSEC invalide. Aucun DoQ non confirmé.
- Ordre Cloudflare, Control D, dns.sb conservé. Aucun changement de fournisseur par défaut.

### validation AVD et compatibilité TLS

- Le catalogue Unbound ne propose plus Yandex Family : ce serveur altère la chaîne DNSSEC. Les profils Yandex Family DoH et DoT sont conservés et la validation DNSSEC d’Unbound reste obligatoire.
- Android 5 à 6 : un certificat DoQ non approuvé est refusé proprement, sans crash de la bibliothèque TLS lors de l’analyse de l’erreur. La validation des certificats et des noms reste obligatoire.
- Tests : préparation du consentement VPN sur ancien Android, vérification des routes IPv6 effectives et liaison des sondes DoQ au réseau VPN pour éviter les courses de publication réseau.

### quatre applications indépendantes

- Lite stable conserve le package historique de la version classique. Lite bêta, Advanced stable et Advanced bêta ont chacune leur propre package et leurs propres données.
- Les paramètres proposent les quatre APK ; le canal de mise à jour est fixé par l’application installée. Une bêta ne remplace plus automatiquement la stable.
- Vérification du package, de l’édition, du canal et de la signature avant installation. Progression et annulation conservées.
- Navigation TV entre les variantes, noms distincts dans le lanceur et la notification VPN, commande ADB adaptée au package courant ; textes ajoutés dans les 12 langues.
- Suppression du parcours de désinstallation/export d’APK pour revenir à la stable et de sa permission de stockage public. L’export/import de configuration reste disponible.

### séparation Lite / Advanced

- Création de la branche Advanced conservant Unbound, ByeDPI, le préfiltre local et les correctifs communs.
- Noms de l’application et des APK identifiant l’édition.

## 2.4.15-beta.1 — 28 novembre 2026

- Anti-DPI local expérimental dans les paramètres DNS avancés, désactivé par défaut : moteurs ByeDPI et HEV, fragmentation TCP SNI/Host, sans deuxième VPN ni serveur extérieur.
- Conservation du fournisseur DNS choisi et du préfiltre dans le VPN PDM ; compatible avec les profils VPN, dont Unbound avec DoT. Le DoT système Android/ADB reste indépendant et ne lance pas ce moteur.
- IPv6 reste autorisé par défaut ; le moteur suit le réglage explicite de blocage. Le trafic TCP/UDP des autres applications est transmis localement, sans masquer l’IP ni ajouter de chiffrement. L’efficacité dépend du réseau et du type de blocage.
- Moteur chargé à la demande dans un processus privé, limites de sessions et de buffers, arrêt au changement de mode et détection de panne. Android 5, les quatre architectures et l’alignement 16 Ko sont conservés.
- Déconnexion fiable sur les anciens noyaux Android : lecture du tunnel non bloquante. Amorçage du fournisseur Unbound limité aux adresses routables sur le réseau physique, sans modifier les réponses AAAA ni le réglage IPv6.
- Traces de trafic des moteurs tiers désactivées pour ne pas inscrire les destinations visitées dans les journaux Android.
- Option sauvegardée dans les configurations et textes ajoutés dans les douze langues.

Publication bêta uniquement ; stable 2.4.11 inchangée.

## 2.4.14-beta.1 — 28 novembre 2026

- Unbound autonome en option : nouvelle entrée Unbound → Autonome, avec résolution récursive directe depuis les racines DNS, cache local et validation DNSSEC, sans fournisseur intermédiaire. Le réseau doit autoriser le DNS non chiffré en UDP/TCP 53.
- Choix conservé des profils Unbound avec fournisseur DoT chiffré. Les deux modes utilisent le VPN et le préfiltre éventuel ; démarrage uniquement à l’activation du profil, arrêt au changement ou à la déconnexion. Aucun repli automatique du DoT vers le mode autonome.
- Descriptions et réglages adaptés dans les 12 langues ; profils autonomes cachés tant que les profils Unbound ne sont pas autorisés. Les profils DoT existants restent inchangés.
- IPv6 toujours autorisé par défaut. Lorsque son blocage est choisi, les échanges Unbound passent en IPv4, sans supprimer les réponses AAAA.
- Bibliothèques natives reconstruites pour les quatre architectures, Android 5 minimum et alignement 16 Ko conservés. Ressources du résolveur bornées et protection contre les boucles vers les DNS virtuels du VPN.

Publication bêta uniquement ; stable 2.4.11 inchangée.

## 2.4.13-beta.1 — 27 novembre 2026

- Amorçage DoH par le DNS du réseau physique, avec conservation des adresses IPv4/IPv6 et des adresses alternatives ; les DNS publics UDP restent un dernier recours. Évite la dépendance exclusive à UDP/53 public pour joindre le fournisseur DoH.
- Redémarrage Unbound : amorçage sur le réseau physique pour éviter de résoudre le fournisseur via un ancien VPN en cours de fermeture, notamment sur Android 5.
- Réglage du blocage IPv6 appliqué au VPN actif même après un import de configuration ; le service conserve le fournisseur réellement connecté. IPv6 toujours autorisé par défaut.
- Mesures IPv4/IPv6 avec une nouvelle connexion, sans réutiliser une connexion datant du précédent état du VPN.
- Benchmark DNS : inclusion des profils personnels/importés et des variantes à adresses distinctes ; suppression des doublons par endpoint, respect des restrictions Adblock/opérateur/DoT, aucun démarrage implicite d’Unbound.
- Outil de conversion explicite des entrées DoH compatibles de YogaDNS et DNSCrypt vers un import PDM, avec préservation des profils sauvegardés. Pins non représentables et relais exclus. Aucune ingestion automatique de catalogue dans l’application.
- Revue des quatre issues GitHub : aucune lecture du presse-papiers trouvée, copie uniquement sur action explicite. Les signalements Formuler et IPv6 restent à confirmer sur les appareils et réseaux concernés.

Validation : 53 tests unitaires, lint Android, 12 langues, APK optimisé sur Android 5 et Android 11, bascules des routes IPv6, DoH avec les anciens bootstraps UDP bloqués, alignement natif 16 Ko. La connectivité Internet IPv6 native et les appareils Formuler restent à confirmer.

Bêta uniquement ; stable 2.4.11 inchangée. Les fonctions de la bêta précédente sont conservées.

## 2.4.12-beta.1 — 27 novembre 2026

- DNSForge et DNS4EU : profils sans filtre par défaut, variantes filtrées selon les paramètres, DoH/DoT et DNS classique ; DoQ pour DNSForge. Profils Unbound correspondants disponibles avec l’option expérimentale.
- Conservation du code xdp et préparation d’un Worker DoH privé de secours, désactivé et non déployé, avec réécritures temporaires explicites sans suppression d’IPv6.

- Option expérimentale Unbound local : cache et validation DNSSEC, transmission exclusivement en DoT authentifié au fournisseur sélectionné ; moteur démarré uniquement pour ce profil. Désactivée par défaut, compatible avec le préfiltre local.

- Préfiltre DNS local optionnel dans les paramètres avancés : liste HaGeZi Light incluse, domaines personnels et exceptions prioritaires, sans changer le fournisseur DNS choisi.
- Filtrage avant envoi au fournisseur, pour les connexions passant par le VPN PDM (DoH, DoQ, Unbound/DoT et DNS standard). Les règles s’appliquent aussi aux sous-domaines et aux destinations réécrites ; le DoT Android et les applications exclues restent hors de ce filtre.
- Modifications des règles à chaud, sauvegarde/restauration avec les paramètres, écran traduit dans les 12 langues. Liste intégrée mise à jour avec l’application, sans téléchargement automatique.

- Déplacement de « Autoriser les profils Adblock » dans les paramètres DNS avancés, avec navigation à la télécommande ajustée et conservation du choix enregistré.

Validation : compilation, 48 tests unitaires, traductions dans les 12 langues, tests réseau DNSForge/DNS4EU, tests Unbound/préfiltre sur Android 5 et Android 16 avec pages mémoire de 16 Ko. Quatre architectures conservées, IPv6 autorisé par défaut. La connectivité directe IPv6 des nouveaux fournisseurs et les performances sur les box physiques restent à confirmer.

Le secours Worker est du code préparé et testé localement, non déployé et absent du catalogue public. Aucun moteur anti-DPI de type ByeByeDPI n’est activé. Cette version est une bêta ; la stable 2.4.11 reste inchangée.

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
