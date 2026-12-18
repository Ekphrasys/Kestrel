package app.kestrel.core.tools

import app.kestrel.core.SelectorConfig
import java.io.File

/**
 * Transforme une capture du mode debug en écran de test versionnable : garde les identifiants
 * de vues et les libellés d'interface connus, remplace tout autre texte (messages privés, noms
 * de comptes, légendes) par un jeton stable `t1`, `t2`… Retire la date et le modèle d'appareil.
 *
 * Lancement : `./gradlew -q :core:anonymiser --args="<capture> <écran de test>"`.
 * Relire le résultat avant de le commiter : un libellé inconnu devient un jeton, jamais l'inverse.
 */
object Anonymiser {
    /** Libellés d'Instagram sans valeur personnelle, en français et en anglais. */
    private val INTERFACE = setOf(
        "Pour vous", "For you", "Suivi(e)", "Following", "Favoris", "Favorites",
        "Reels", "Ami(e)s", "Friends", "Accueil", "Home", "Rechercher et explorer", "Search and explore",
        "Rechercher", "Search", "Barre de recherche", "Search bar", "Retour", "Back", "Profil", "Profile",
        "Notifications", "Créer", "Create", "J’aime", "J'aime", "Like", "Commentaire", "Comment",
        "Partager", "Share", "Plus", "More", "Suivre", "Follow",
        "Suggestions de reels", "Suggested reels", "Titre du contenu suggéré", "Suggested content title",
        "Fermer", "Close", "Effacer le texte", "Clear text", "Ajoutez un commentaire…", "Add a comment…",
        "Activer le son", "Unmute", "Enregistrements", "Saved", "Appel vidéo", "Video call",
        "STORY", "Ajouter aux enregistrements", "Save",
    )

    private val FIELD = Regex("""\b(text|desc|hint)="((?:[^"\\]|\\.)*)"""")

    fun anonymise(lines: List<String>, keep: Set<String> = defaultKeep()): List<String> {
        val tokens = LinkedHashMap<String, String>()
        return lines
            .filterNot { it.startsWith("# date:") || it.startsWith("# appareil:") }
            .map { line ->
                if (line.startsWith("#")) line
                else FIELD.replace(line) { m ->
                    val (key, value) = m.destructured
                    if (value in keep) m.value
                    else "$key=\"${tokens.getOrPut(value) { "t${tokens.size + 1}" }}\""
                }
            }
    }

    /** Libellés d'interface + tous les textes cherchés par `selectors.json`. */
    fun defaultKeep(): Set<String> = INTERFACE + SelectorConfig.loadEmbedded().groups.values
        .flatten().flatMap { it.text + it.desc + it.label }
}

fun main(args: Array<String>) {
    require(args.size == 2) { "Usage : anonymiser <capture> <écran de test>" }
    val (src, dst) = args.map(::File)
    val out = Anonymiser.anonymise(src.readLines(Charsets.UTF_8))
    dst.parentFile?.mkdirs()
    dst.writeText(out.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
    println("$dst écrit (${out.size} lignes). Relire avant de commiter.")
}
