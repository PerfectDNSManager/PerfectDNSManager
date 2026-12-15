# Retour à une seule application PDM

La version 2.4.21 bêta réunit les fonctions de Lite et d’Advanced. DoH reste le choix par défaut. Unbound, le préfiltre local et ByeDPI sont désactivés à la première installation. Ils se règlent dans les paramètres DNS avancés.

## Si vous utilisez PDM classique

La mise à jour remplace l’application existante et conserve ses données. Cela vaut aussi pour la bêta Lite installée directement depuis PDM classique. Le nom de paquet est `app.perfectdnsmanager`.

Dans **Paramètres → À propos**, activez **Recevoir les mises à jour bêta** pour inclure les préversions. Décochez cette option pour attendre la prochaine stable plus récente que votre version. Vous pouvez continuer à utiliser l’application entre-temps.

## Si vous avez installé une bêta séparée

Les anciennes applications `app.perfectdnsmanager.beta` et `app.perfectdnsmanager.advanced.beta` ont leur propre stockage. Android ne transfère pas leurs données au paquet classique.

1. Exportez votre configuration depuis l’ancienne application. Si vous avez aussi une configuration dans PDM classique, sauvegardez-la avant l’import.
2. Désactivez la connexion DNS et le démarrage automatique dans l’ancienne bêta pour éviter les conflits.
3. Installez ou mettez à jour PDM classique vers la version unifiée. Importez la configuration souhaitée et vérifiez les profils et les options avancées.
4. Testez la connexion dans PDM. Supprimez ensuite l’ancienne application si vous le souhaitez.

Le choix du canal de mise à jour et les autorisations Android se règlent séparément dans PDM.

[Compilation et canaux](docs/BUILD-VARIANTS.md)
