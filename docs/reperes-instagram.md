# Repères d'écran Instagram

Relevés lors de la session de capture du 18/12/2026.
Instagram 459.1.0.56.68 (458.0.0.58.163 pour l'onglet Reels, capturé le 15/12), en français, sur Samsung SM-S911B (Android 17).

Les identifiants de vues sont donnés sans le préfixe `com.instagram.android:id/`.
Ce document sert de base à `selectors.json` (étape 2) et aux réparations après une mise à jour.

## Barre d'onglets du bas

Conteneur : `tab_bar`. L'onglet actif porte l'état `selected`.

| Onglet | id | Description (FR) |
|---|---|---|
| Accueil | `feed_tab` | « Home » (non traduit) |
| Reels | `clips_tab` | « Reels » |
| Messages | `direct_tab` | « Envoyer un message, … » |
| Explorer | `search_tab` | « Rechercher et explorer » |
| Profil | `profile_tab` | « Profil » |

La barre est **absente** dans les lecteurs de reels ouverts depuis le fil, un profil, un MP
ou le carrousel. Elle est **présente** dans l'onglet Reels.

## Écrans

| Écran | Repères distinctifs |
|---|---|
| Fil d'accueil | `feed_tab` sélectionné ; titre `title_text` = « Pour vous » (fil algorithmique, menu vers « Abonnements ») ; publications `row_feed_profile_header` (« X a publié un(e) video / carousel ») |
| Onglet Reels (F1) | `clips_tab` sélectionné + lecteur `clips_viewer_view_pager` |
| Explorer, grille (F2) | `search_tab` sélectionné ; `explore_action_bar` ; cases `grid_card_layout_container` (« Reel par … à la ligne 3, colonne 1 ») ; `action_bar_search_edit_text` est un **Button** |
| Recherche en cours | `action_bar_search_edit_text` est un **EditText** modifiable avec le focus ; résultats `row_search_user_container` ; aucune case de grille ; pas de barre d'onglets |
| Conversation MP | `thread_view_root`, `direct_thread_header`, `row_thread_composer_edittext`. Les messages sont en Compose : la bulle d'un reel n'a ni texte ni description |
| Carrousel « Suggestions de reels » (F6b) | `clips_container` ; titre `clips_header_title` = « Suggestions de reels » ; vignettes cliquables `preview_container` dans `clips_items_view` |
| Publication d'un compte non suivi | bouton `inline_follow_button` = « Suivre » |
| « Vous êtes à jour » | **n'existe plus** : aucun des deux fils n'a de fin (voir décision F6) |
| Menu du titre du fil | fenêtre séparée ; `context_menu_item` « Suivi(e) » et « Favoris » |
| Fil « Suivi(e) » | `action_bar_title` = « Suivi(e) » ; « Retour » ; pas de barre d'onglets |

## Décision F2 (18/12/2026) : la loupe ouvre la recherche

Renvoyer à l'accueil dès que la grille Explorer s'affiche rendrait la recherche de comptes
inaccessible (T2). Comportement retenu, validé sur le téléphone :

- grille Explorer affichée → Kestrel clique sur la barre de recherche (`search_bar`) ;
- grille réaffichée plus de 1,5 s après ce clic (« Retour » depuis la recherche) → clic sur
  l'onglet Accueil ;
- fil d'accueil affiché (`feed_tab` sélectionné) → remise à zéro.

Signaux écartés après essai : le tap sur la loupe (Instagram le signale parfois *après*
l'affichage de la grille) et l'écran de recherche lui-même (statique, il ne produit presque
aucun événement et n'est donc presque jamais évalué).

## F3 à F5 : un reel par entrée (18/12/2026)

Une entrée va de l'ouverture du lecteur (`clips_viewer_view_pager` visible) à sa fermeture.
Trois signaux de changement de reel, n'importe lequel suffit :

- auteur (`clips_author_username`) différent de celui relevé à l'ouverture ;
- événement de défilement du lecteur avec un déplacement vertical ≥ 300 px ;
- position (index) du lecteur différente de la première relevée.

Sur le téléphone, c'est le plus souvent le changement d'auteur qui déclenche en premier :
Instagram met l'écran à jour avant d'envoyer l'événement de défilement. Action : « Retour »,
relancé toutes les 0,7 s tant que le lecteur reste affiché. Validé avec T3 à T7.

## Décision F6 (18/12/2026) : règle abandonnée

Le fil d'accueil s'ouvre en mode « Pour vous », qui mêle sans fin des publications
suggérées. Le fil « Suivi(e) » est chronologique et charge d'anciennes publications sans fin
(plus de 1600 parcourues pendant la capture) : « Vous êtes à jour » n'apparaît dans aucun des
deux, et F6 telle que décrite n'a plus d'objet.

Une variante a été essayée : basculer automatiquement « Pour vous » vers « Suivi(e) » (titre du
fil `title_text`, puis entrée `context_menu_item` « Suivi(e) » du menu). Retirée après essai :
le fil « Suivi(e) » est un écran séparé sans barre d'onglets, et le chargement du fil à
l'ouverture d'Instagram déclenchait la bascule à chaque lancement. **Le fil d'accueil reste en
mode « Pour vous » ; seule F6b (reels suggérés) est appliquée.** Le scénario T8 est sans objet.

Repères relevés pour mémoire :

- Menu du titre : petite fenêtre séparée, entrées `context_menu_item` « Suivi(e) » et « Favoris ».
- Fil « Suivi(e) » : bouton `action_bar_button_back` « Retour », titre `action_bar_title` =
  « Suivi(e) », pas de barre d'onglets.

## Lecteur de reels plein écran

Commun à toutes les origines :

- pager `clips_viewer_view_pager` (événement de défilement avec l'index du reel affiché) ;
- `clips_media_component`, description « Reel de <auteur>. Appuyez deux fois… » ;
- auteur `clips_author_username`, légende `clips_caption_component` (identifiant F3) ;
- actions `like_button`, `comment_button`, `direct_share_button`, `clips_ufi_more_button_component`.

| Origine | Fenêtre | En haut | En bas |
|---|---|---|---|
| Onglet Reels | `InstagramMainActivity` | onglets « Pour vous / Reels » | barre d'onglets, `clips_tab` sélectionné |
| MP | `ModalActivity` → `TransparentModalActivity` | `sender_username_or_fullname` (expéditeur) | `reel_viewer_message_composer` |
| Fil (compte suivi) | `InstagramMainActivity` | « Retour » + `action_bar_tab_layout` « Reels / Ami(e)s » | `comment_composer_text_view` |
| Profil | à confirmer | « Retour » + `clips_viewer_action_bar_title` = « Reels » | `comment_composer_text_view` |
| Carrousel suggéré | `ModalActivity` | « Retour » + « Reels / Ami(e)s » (identique au fil) | `comment_composer_text_view` |

Le lecteur d'un reel suggéré est **identique** à celui d'un reel du fil : F6b doit
s'appuyer sur le clic qui précède l'ouverture (vignette `preview_container`), pas sur le
lecteur lui-même.

## Performances observées

Copier l'arbre complet prend de 30 à 350 ms (220 à 330 nœuds), davantage quand une vidéo
joue dans le fil. Le service de blocage doit interroger des vues précises
(`findAccessibilityNodeInfosByViewId`) plutôt que copier tout l'arbre.

## A4 : pages des Réglages de Kestrel (18/12/2026)

Sur le Samsung SM-S911B (One UI, Android 17), les deux pages protégées sont dans
`com.android.settings` (et non `com.samsung.accessibility`, écouté par précaution) :

| Page | Activité | Repères (`selectors.json`) |
|------|----------|----------------------------|
| Accessibilité → Kestrel | `SubSettings` | `settings_service_description` : description du service (« Kestrel observe… », tirée de `strings.xml`) ou ligne « Raccourci vers Kestrel » |
| Infos de l'appli | `InstalledAppDetails` | `settings_app_name` (titre « Kestrel ») **et** `settings_force_stop` (« Forcer l'arrêt ») |

La liste des services d'accessibilité (où figure aussi « Kestrel ») reste libre : on peut
toujours y couper le service, ce qui déclenche l'alerte A6. Si la description du service
change dans `strings.xml`, mettre à jour `settings_service_description`.

Écrans de test : `reglages_kestrel_accessibilite`, `reglages_kestrel_infos`,
`reglages_liste_accessibilite`.

## F10 : plages libres et heure

Les plages sont jugées sur l'heure réseau quand Android la connaît
(`SystemClock.currentNetworkTimeClock`, sans permission Internet), sinon sur l'heure du
téléphone, dans le fuseau horaire du téléphone. Limite connue : changer de fuseau horaire
décale les plages, comme pour un réveil.


## F8 : Instagram en anglais (18/12/2026)

Recette en anglais : T1 à T7 validés. Les repères reposent surtout sur des identifiants de
vues, identiques dans les deux langues ; le carrousel s'intitule « Suggested reels »
(écran de test `fil_carrousel_suggeres_en`).

**T9 reste ouvert.** Un reel du carrousel s'est lu en anglais : Android n'a pas transmis la
vue touchée (clic sans source), et le signal de secours exigeait d'avoir vu le carrousel
moins de 4 s avant le tap, alors qu'Instagram n'envoie plus d'événement quand on reste
immobile. Le secours retient désormais l'état du dernier écran à onglets (60 s au plus),
mais un second essai a échoué avant qu'on ait pu le diagnostiquer. Le service journalise
maintenant les lignes « F6b : … » (carrousel visible ou non, origine supposée du lecteur) :
les relever au prochain carrousel rencontré.
