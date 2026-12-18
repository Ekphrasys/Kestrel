# Repères d'écran Instagram

Relevés lors de la session de capture du 18/12/2026.
Instagram 458.0.0.58.163, en français, sur Samsung SM-S911B (Android 17).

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

## Décision F6 (18/12/2026) : forcer le fil « Abonnements »

Le fil d'accueil s'ouvre en mode « Pour vous », qui mêle sans fin des publications
suggérées. Le fil « Suivi(e) » est chronologique et charge d'anciennes publications sans fin
(plus de 1600 parcourues pendant la capture) : « Vous êtes à jour » n'apparaît dans aucun des
deux. F6 devient donc :

**F6 : pas de fil « Pour vous ».** Si le fil d'accueil affiche le titre « Pour vous »
(`title_text` dans `action_bar_title_view`), Kestrel touche ce titre puis l'entrée
« Suivi(e) » du menu (`context_menu_item`, libellé `context_menu_item_label`).

- Menu du titre : petite fenêtre séparée, entrées « Suivi(e) » et « Favoris ».
- Fil « Suivi(e) » : écran séparé, bouton `action_bar_button_back` « Retour », titre
  `action_bar_title` = « Suivi(e) », **pas de barre d'onglets**.
- Revenir du fil « Suivi(e) » ramène sur « Pour vous », que F6 rebascule : c'est voulu, le
  fil d'accueil n'est plus consultable qu'en mode « Suivi(e) ».

F6 ajoute une action automatique (deux clics de navigation) à celles prévues par le cahier
des charges (« Retour » et clic sur Accueil). Cela reste de la navigation, sans action
sociale. F6 reste désactivable seulement via le délai A1. Le scénario T8 devient :
« Ouvrir le fil d'accueil bascule sur le fil Suivi(e) ».

À vérifier en anglais (F8) : libellés « For you » et « Following » probables.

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
