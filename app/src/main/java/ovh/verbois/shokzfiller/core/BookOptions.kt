package ovh.verbois.shokzfiller.core

/** A Piper voice. [code] is what the settings store, as on the desktop: never rename one. */
data class Voice(val code: String, val label: String, val model: String, val archiveSize: Long, val sha256: String) {
    val sample: String
        get() =
            when (model.substringBefore('_')) {
                "fr" -> "Voici un aperçu de la voix pour vos livres audio."
                "de" -> "Dies ist eine Hörprobe der Stimme für Ihre Hörbücher."
                "nl" -> "Dit is een voorbeeld van de stem voor uw luisterboeken."
                "es" -> "Esta es una muestra de la voz para sus audiolibros."
                else -> "This is a preview of the voice for your audiobooks."
            }
}

object Voices {
    val all =
        listOf(
            Voice("fr", "Tom — homme, français", "fr_FR-tom-medium", 67202955,
                "3d8258ef8466b5d5f2cc46c06e1415d3d01c9cbaeed8b6d5b3d152073672472c"),
            Voice("fr-siwis", "Siwis — femme, français", "fr_FR-siwis-medium", 67207459,
                "375909aa30842b3a4efa10b1beb1d761af792960ae6873b4d53889f96c66195b"),
            Voice("en-us", "John — male, English (US)", "en_US-john-medium", 67249181,
                "d90362cfa48e429d3096f644785184446145b6e38216f2eaf4c0601b8aad5a36"),
            Voice("en-us-kristin", "Kristin — female, English (US)", "en_US-kristin-medium", 67259230,
                "c2206f572df2956c50b1ae3367eebce3853c663e890cba8048cd62b1e4dbe6c7"),
            Voice("en-gb-cori", "Cori — female, English (UK)", "en_GB-cori-medium", 67257412,
                "49c9a5361bbdd95d7ca9687c4de11e5908481f65e7c7c368960df79949fdac2b"),
            Voice("de-thorsten", "Thorsten — Mann, Deutsch", "de_DE-thorsten-medium", 67214254,
                "50487d9c95fdf2191f31d2588569381063ba1591dcd4c7d4bdd30f12b2191714"),
            Voice("nl-pim", "Pim — man, Nederlands", "nl_NL-pim-medium", 67240538,
                "e78ed301bf6fc66561a04c110754cd6928d772630a3b80b09a83f89410130171"),
            Voice("es-davefx", "Davefx — hombre, español", "es_ES-davefx-medium", 67184952,
                "a3f6beb54a9cb893279f72978a22f807a4d9fc9c7848157b524d5cc7b7f58b22"),
        )

    fun of(code: String): Voice = all.firstOrNull { it.code == code } ?: all.first()
}

/** Spoken lead-ins, as the desktop `book_export.py`. */
data class BookOptions(
    val announce: Boolean = true,
    val template: String = DEFAULT_ANNOUNCEMENT,
    val voice: String = "fr",
    val rate: Int = 100,
    val announceChapters: Boolean = true,
    val chapterTemplate: String = DEFAULT_CHAPTER,
) {
    fun validate() {
        require(voice in Voices.all.map { it.code }) { "Choose one of the Piper voices" }
        require(rate in 60..120) { "Speech speed must be between 60% and 120%" }
        if (announce) validate(template)
        if (announceChapters) validate(chapterTemplate)
    }

    /** Spoken lead-in of file [part], or "" when that file starts directly. */
    fun text(part: Int, book: String, author: String, chapter: String = ""): String {
        val source =
            when {
                part == 1 && announce -> template
                announceChapters -> chapterTemplate
                else -> return ""
            }
        validate(source)
        val values =
            mapOf(
                "book_name" to book.ifEmpty { "Livre sans titre" },
                "author_name" to author.ifEmpty { "auteur inconnu" },
                "chapter_number" to part.toString(),
                "chapter_title" to chapter,
            )
        val result =
            placeholder.replace(source) { match ->
                if (match.value == "$$") "$" else values.getValue(match.groupValues[1].ifEmpty { match.groupValues[2] })
            }
        require(result.isNotBlank() && result.length <= MAX_TEXT) {
            "The rendered announcement must contain between 1 and 2000 characters"
        }
        return result
    }

    companion object {
        const val DEFAULT_ANNOUNCEMENT = "\$book_name, de \$author_name. Chapitre \$chapter_number."
        const val DEFAULT_CHAPTER = "Chapitre \$chapter_number."
        const val MAX_TEXT = 2000
        val variables = listOf("book_name", "author_name", "chapter_number", "chapter_title")
        private val placeholder = Regex("\\$\\$|\\$(?:\\{([A-Za-z_][A-Za-z0-9_]*)\\}|([A-Za-z_][A-Za-z0-9_]*))")

        fun validate(text: String) {
            require(text.isNotBlank() && text.length <= MAX_TEXT && '\u0000' !in text) {
                "Enter an announcement between 1 and 2000 characters"
            }
            require('$' !in placeholder.replace(text, "")) {
                "Invalid variable syntax. Use \$book_name or \$\$ for a dollar sign"
            }
            val unknown =
                placeholder.findAll(text).filter { it.value != "$$" }
                    .map { it.groupValues[1].ifEmpty { it.groupValues[2] } }
                    .filter { it !in variables }.toSortedSet()
            require(unknown.isEmpty()) { "Unknown variable(s): " + unknown.joinToString(", ") }
        }
    }
}
