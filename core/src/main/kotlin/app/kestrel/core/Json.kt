package app.kestrel.core

/**
 * Lecteur JSON minimal (objets, tableaux, chaînes, nombres, booléens, null).
 *
 * Le cahier des charges n'autorise que AndroidX et Compose : pas de bibliothèque JSON tierce,
 * et `org.json` n'existe pas hors d'Android (tests unitaires). Les objets deviennent des
 * `Map<String, Any?>`, les tableaux des `List<Any?>`, les nombres des `Double`.
 */
object Json {
    fun parse(text: String): Any? {
        val reader = Reader(text)
        val value = reader.readValue()
        reader.skipSpaces()
        reader.check(reader.atEnd()) { "contenu inattendu après la valeur" }
        return value
    }

    private class Reader(private val s: String) {
        private var i = 0

        fun atEnd() = i >= s.length

        fun check(ok: Boolean, message: () -> String) {
            if (!ok) throw IllegalArgumentException("JSON invalide (position $i) : ${message()}")
        }

        fun skipSpaces() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun readValue(): Any? {
            skipSpaces()
            check(!atEnd()) { "valeur attendue" }
            return when (val c = s[i]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                else -> {
                    check(c == '-' || c.isDigit()) { "caractère inattendu '$c'" }
                    readNumber()
                }
            }
        }

        private fun readLiteral(word: String, value: Any?): Any? {
            check(s.startsWith(word, i)) { "« $word » attendu" }
            i += word.length
            return value
        }

        private fun readNumber(): Double {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(start, i).toDoubleOrNull() ?: run {
                check(false) { "nombre invalide" }
                0.0
            }
        }

        private fun readString(): String {
            i++ // guillemet ouvrant
            val sb = StringBuilder()
            while (true) {
                check(!atEnd()) { "chaîne non fermée" }
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        check(!atEnd()) { "échappement incomplet" }
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'n' -> sb.append('\n')
                            't' -> sb.append('\t')
                            'r' -> sb.append('\r')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                check(i + 4 <= s.length) { "\\u incomplet" }
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> check(false) { "échappement inconnu \\$e" }
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun readArray(): List<Any?> {
            i++
            val list = mutableListOf<Any?>()
            skipSpaces()
            if (!atEnd() && s[i] == ']') { i++; return list }
            while (true) {
                list += readValue()
                skipSpaces()
                check(!atEnd()) { "tableau non fermé" }
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return list
                    else -> check(false) { "« , » ou « ] » attendu" }
                }
            }
        }

        private fun readObject(): Map<String, Any?> {
            i++
            val map = linkedMapOf<String, Any?>()
            skipSpaces()
            if (!atEnd() && s[i] == '}') { i++; return map }
            while (true) {
                skipSpaces()
                check(!atEnd() && s[i] == '"') { "clé attendue" }
                val key = readString()
                skipSpaces()
                check(!atEnd() && s[i] == ':') { "« : » attendu" }
                i++
                map[key] = readValue()
                skipSpaces()
                check(!atEnd()) { "objet non fermé" }
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return map
                    else -> check(false) { "« , » ou « } » attendu" }
                }
            }
        }
    }
}
