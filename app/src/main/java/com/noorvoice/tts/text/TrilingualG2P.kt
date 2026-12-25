package com.noorvoice.tts.text

/**
 * User editable word -> IPA overrides. Format, one entry per line:
 *
 *     নূর = nuːr
 *     hello = həˈloʊ
 *     السلام عليكم = asːalaːmu ʕalajkum
 *
 * Both "=" and tab are accepted. Surrounding slashes are removed.
 */
class PronunciationDictionary(private val entries: Map<String, String>) {

    val size: Int get() = entries.size

    fun lookup(word: String): String? {
        if (entries.isEmpty()) return null
        val key = word.trim()
        if (key.isEmpty()) return null
        entries[key]?.let { return it }
        entries[key.lowercase()]?.let { return it }
        val bare = key.trim(' ', '\t', '.', ',', '!', '?', '؟', '،', '।', ';', ':', '"', '\'', '«', '»')
        if (bare.isNotEmpty() && bare != key) {
            entries[bare]?.let { return it }
            entries[bare.lowercase()]?.let { return it }
        }
        return null
    }

    fun entries(): Map<String, String> = entries

    companion object {
        val EMPTY = PronunciationDictionary(emptyMap())

        fun parse(text: String): PronunciationDictionary {
            val map = LinkedHashMap<String, String>()
            for (rawLine in text.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val separator = when {
                    line.contains('=') -> '='
                    line.contains('\t') -> '\t'
                    else -> continue
                }
                val index = line.indexOf(separator)
                val word = line.substring(0, index).trim()
                var ipa = line.substring(index + 1).trim()
                if (ipa.startsWith("/") && ipa.endsWith("/") && ipa.length > 2) {
                    ipa = ipa.substring(1, ipa.length - 1)
                }
                if (word.isEmpty() || ipa.isEmpty()) continue
                map[word] = ipa
                map[word.lowercase()] = ipa
            }
            return PronunciationDictionary(map)
        }
    }
}

/** A run of text in one script. */
data class ScriptSegment(val language: String, val text: String)

/** A run of text in one script together with its IPA transcription. */
data class PhoneSegment(val language: String, val text: String, val ipa: String)

/**
 * Unified IPA G2P for Bengali, Arabic and English.
 *
 * The text is split inline by Unicode script, so a mixed sentence is spoken in
 * one breath. Every word is checked against the custom dictionary first, then
 * the built in lexicon, then the rule engine of its script.
 */
object TrilingualG2P {

    const val LANG_BN = "bn"
    const val LANG_AR = "ar"
    const val LANG_EN = "en"

    private val WORD_TOKEN = Regex("[\\p{L}\\p{M}]+(?:[\\u200C\\u200D][\\p{L}\\p{M}]+)*")

    fun segment(text: String): List<ScriptSegment> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<ScriptSegment>(4)
        val buffer = StringBuilder()
        var current: String? = null

        fun flush() {
            if (buffer.isNotEmpty() && current != null) {
                out.add(ScriptSegment(current!!, buffer.toString()))
            }
            buffer.setLength(0)
        }

        for (c in text) {
            val script = scriptOf(c)
            if (script == null) {
                buffer.append(c)
                continue
            }
            if (current != null && current != script) {
                val pending = buffer.toString().trim()
                if (pending.isNotEmpty()) {
                    out.add(ScriptSegment(current!!, pending))
                }
                buffer.setLength(0)
                buffer.append(c)
            } else {
                buffer.append(c)
            }
            current = script
        }
        if (buffer.isNotEmpty() && current != null) {
            val pending = buffer.toString().trim()
            if (pending.isNotEmpty()) out.add(ScriptSegment(current!!, pending))
        }
        return out
    }

    fun phonemize(
        text: String,
        dictionary: PronunciationDictionary = PronunciationDictionary.EMPTY
    ): List<PhoneSegment> {
        val result = ArrayList<PhoneSegment>(4)
        for (segment in segment(text)) {
            val ipa = phonemizeSegment(segment.language, segment.text, dictionary)
            if (ipa.isNotEmpty()) {
                result.add(PhoneSegment(segment.language, segment.text, ipa))
            }
        }
        return result
    }

    /** One flat IPA string, used when a model takes phoneme codepoints. */
    fun toIpa(
        text: String,
        dictionary: PronunciationDictionary = PronunciationDictionary.EMPTY
    ): String = phonemize(text, dictionary)
        .joinToString(" ") { it.ipa }
        .replace(Regex(" +"), " ")
        .trim()

    fun phonemizeSegment(
        language: String,
        text: String,
        dictionary: PronunciationDictionary
    ): String {
        val parts = ArrayList<String>()
        for (match in WORD_TOKEN.findAll(text)) {
            val word = match.value
            val override = dictionary.lookup(word)
            if (override != null) {
                parts.add(override)
                continue
            }
            val ipa = when (language) {
                LANG_BN -> bengaliWord(word)
                LANG_AR -> arabicWord(word)
                else -> englishWord(word)
            }
            if (ipa.isNotEmpty()) parts.add(ipa)
        }
        return parts.joinToString(" ")
    }

    private fun scriptOf(c: Char): String? = when {
        c in '\u0980'..'\u09FF' -> LANG_BN
        c in '\u0600'..'\u06FF' -> LANG_AR
        c in '\u0750'..'\u077F' -> LANG_AR
        c in '\uFB50'..'\uFDFF' -> LANG_AR
        c in '\uFE70'..'\uFEFF' -> LANG_AR
        c in 'A'..'Z' -> LANG_EN
        c in 'a'..'z' -> LANG_EN
        c in '\u00C0'..'\u024F' -> LANG_EN
        else -> null
    }

    // ------------------------------------------------------------- Bengali

    private val BN_CONSONANTS: Map<Char, String> = mapOf(
        'ক' to "k", 'খ' to "kʰ", 'গ' to "ɡ", 'ঘ' to "ɡʱ", 'ঙ' to "ŋ",
        'চ' to "tʃ", 'ছ' to "tʃʰ", 'জ' to "dʒ", 'ঝ' to "dʒʱ", 'ঞ' to "n",
        'ট' to "ʈ", 'ঠ' to "ʈʰ", 'ড' to "ɖ", 'ঢ' to "ɖʱ", 'ণ' to "n",
        'ত' to "t", 'থ' to "tʰ", 'দ' to "d", 'ধ' to "dʱ", 'ন' to "n",
        'প' to "p", 'ফ' to "pʰ", 'ব' to "b", 'ভ' to "bʱ", 'ম' to "m",
        'য' to "dʒ", 'র' to "r", 'ল' to "l", 'শ' to "ʃ", 'ষ' to "ʃ",
        'স' to "s", 'হ' to "h", '\u09DC' to "ɽ", '\u09DD' to "ɽʱ", '\u09DF' to "j",
        'ৎ' to "t", 'ং' to "ŋ", 'ঁ' to "̃", 'ঃ' to "h"
    )

    private val BN_VOWELS: Map<Char, String> = mapOf(
        'অ' to "ɔ", 'আ' to "a", 'ই' to "i", 'ঈ' to "i", 'উ' to "u",
        'ঊ' to "u", 'ঋ' to "ri", 'এ' to "e", 'ঐ' to "oi", 'ও' to "o",
        'ঔ' to "ou"
    )

    private val BN_MATRAS: Map<Char, String> = mapOf(
        '\u09BE' to "a", '\u09BF' to "i", '\u09C0' to "i", '\u09C1' to "u",
        '\u09C2' to "u", '\u09C3' to "ri", '\u09C7' to "e", '\u09C8' to "oi",
        '\u09CB' to "o", '\u09CC' to "ou", '\u09D7' to "ou"
    )

    private fun isBnConsonant(c: Char): Boolean = BN_CONSONANTS.containsKey(c)
    private fun isBnMatra(c: Char): Boolean = BN_MATRAS.containsKey(c)

    fun bengaliWord(word: String): String {
        val out = StringBuilder()
        var i = 0
        val n = word.length
        while (i < n) {
            var c = word[i]
            // Decomposed nukta letters: য+়, ড+়, ঢ+়
            if (i + 1 < n && word[i + 1] == '\u09BC') {
                c = when (c) {
                    '\u09AF' -> '\u09DF'
                    '\u09A1' -> '\u09DC'
                    '\u09A2' -> '\u09DD'
                    else -> c
                }
            }
            if (isBnConsonant(c) && c != 'ং' && c != 'ঁ' && c != 'ঃ') {
                val nukta = i + 1 < n && word[i + 1] == '\u09BC'
                val clusterStart = out.length
                // Special conjuncts
                if (c == 'ক' && i + 2 < n && word[i + 1] == '\u09CD' && word[i + 2] == 'ষ') {
                    out.append("kkʰ")
                    i += 3
                } else if (c == 'জ' && i + 2 < n && word[i + 1] == '\u09CD' && word[i + 2] == 'ঞ') {
                    out.append("ɡɡɔ")
                    i += 3
                } else if (c == 'হ' && i + 2 < n && word[i + 1] == '\u09CD' && word[i + 2] == 'ম') {
                    out.append("hm")
                    i += 3
                } else {
                    out.append(BN_CONSONANTS.getValue(c))
                    i++
                    if (nukta) i++
                    while (i + 1 < n && word[i] == '\u09CD' && isBnConsonant(word[i + 1])) {
                        out.append(BN_CONSONANTS.getValue(word[i + 1]))
                        i += 2
                    }
                }
                if (i < n && word[i] == '\u09CD') {
                    i++ // trailing hasanta: no vowel
                } else if (i < n && isBnMatra(word[i])) {
                    out.append(BN_MATRAS.getValue(word[i]))
                    i++
                } else if (i < n && (word[i] == 'ঁ' || word[i] == 'ং')) {
                    out.append("ɔ")
                    out.append(BN_CONSONANTS.getValue(word[i]))
                    i++
                } else if (i < n) {
                    out.append("ɔ")
                } else if (out.length == clusterStart) {
                    out.append("ɔ")
                }
                // word final consonant: schwa is silent, so nothing is added
            } else if (BN_VOWELS.containsKey(c)) {
                out.append(BN_VOWELS.getValue(c))
                i++
            } else if (isBnMatra(c)) {
                out.append(BN_MATRAS.getValue(c))
                i++
            } else if (c == '\u09CD') {
                i++
            } else if (c == 'ঁ') {
                out.append("̃")
                i++
            } else if (c == 'ং') {
                out.append("ŋ")
                i++
            } else if (c == 'ঃ') {
                out.append("h")
                i++
            } else {
                i++
            }
        }
        return out.toString()
    }

    // -------------------------------------------------------------- Arabic

    private val AR_LETTERS: Map<Char, String> = mapOf(
        'ا' to "aː", 'أ' to "ʔa", 'إ' to "ʔi", 'آ' to "ʔaː", 'ٱ' to "a",
        'ب' to "b", 'ت' to "t", 'ث' to "θ", 'ج' to "dʒ", 'ح' to "ħ",
        'خ' to "x", 'د' to "d", 'ذ' to "ð", 'ر' to "r", 'ز' to "z",
        'س' to "s", 'ش' to "ʃ", 'ص' to "sˤ", 'ض' to "dˤ", 'ط' to "tˤ",
        'ظ' to "ðˤ", 'ع' to "ʕ", 'غ' to "ɣ", 'ف' to "f", 'ق' to "q",
        'ك' to "k", 'ل' to "l", 'م' to "m", 'ن' to "n",
        'ه' to "h", 'و' to "w", 'ي' to "j", 'ى' to "aː", 'ة' to "a",
        'ء' to "ʔ", 'ؤ' to "ʔ", 'ئ' to "ʔ", 'ﻻ' to "laː"
    )

    private val AR_SUN_LETTERS = "تثدذرزسشصضطظلن".toSet()

    private val AR_COMMON: Map<String, String> = mapOf(
        "السلام" to "asːalaːm", "عليكم" to "ʕalajkum", "مرحبا" to "marħaban",
        "شكرا" to "ʃukran", "الله" to "allaːh", "كتاب" to "kitaːb",
        "اليوم" to "aljawm", "الطقس" to "atˤtˤaqs", "جميل" to "dʒamiːl",
        "نور" to "nuːr", "صوت" to "sˤawt", "صباح" to "sˤabaːħ",
        "مساء" to "masaːʔ", "الخير" to "alxajr", "كيف" to "kajfa",
        "حال" to "ħaːl", "نعم" to "naʕam", "لا" to "laː", "من" to "min",
        "في" to "fiː", "على" to "ʕalaː", "هذا" to "haːðaː", "أنا" to "ʔana",
        "أنت" to "ʔanta", "بخير" to "bixajr", "مرحبتين" to "marħabtajn",
        "بنغلاديش" to "banɣlaːdiːʃ", "العربية" to "alʕarabijːa", "لغة" to "luɣa"
    )

    private val AR_FATHA = '\u064E'
    private val AR_KASRA = '\u0650'
    private val AR_DAMMA = '\u064F'
    private val AR_SUKUN = '\u0652'
    private val AR_SHADDA = '\u0651'
    private val AR_FATHATAN = '\u064B'
    private val AR_KASRATAN = '\u064D'
    private val AR_DAMMATAN = '\u064C'
    private val AR_SUPERSCRIPT_ALIF = '\u0670'

    fun arabicWord(word: String): String {
        val plain = stripArabicDiacritics(word)
        AR_COMMON[plain]?.let { return it }

        val out = StringBuilder()
        var lastConsonant = ""
        var i = 0
        val n = word.length

        // Definite article: assimilate the lam before a sun letter
        if (word.length > 2 && word[0] == 'ا' && word[1] == 'ل') {
            val next = word[2]
            out.append('a')
            if (next in AR_SUN_LETTERS) {
                out.append(AR_LETTERS[next] ?: "")
                i = 3
                // double the sun letter to show the assimilation
                out.append(AR_LETTERS[next] ?: "")
            } else {
                out.append('l')
                i = 2
            }
        }

        while (i < n) {
            val c = word[i]
            when (c) {
                AR_SHADDA -> {
                    if (lastConsonant.isNotEmpty()) {
                        // Geminate the consonant. If a vowel was written under the
                        // shaddah, the doubled consonant goes before that vowel.
                        if (out.isNotEmpty() && out[out.length - 1] in "aiu") {
                            out.insert(out.length - 1, lastConsonant)
                        } else {
                            out.append(lastConsonant)
                        }
                    }
                    i++
                }

                AR_FATHA -> { out.append('a'); i++ }
                AR_KASRA -> { out.append('i'); i++ }
                AR_DAMMA -> { out.append('u'); i++ }
                AR_SUKUN -> i++
                AR_FATHATAN -> { out.append("an"); i++ }
                AR_KASRATAN -> { out.append("in"); i++ }
                AR_DAMMATAN -> { out.append("un"); i++ }
                AR_SUPERSCRIPT_ALIF -> { out.append("aː"); i++ }
                '\u0640' -> i++
                'و' -> {
                    val nextIsVowel = i + 1 < n && word[i + 1] in
                        charArrayOf(AR_FATHA, AR_KASRA, AR_DAMMA)
                    out.append(if (nextIsVowel) "w" else "uː")
                    i++
                }
                'ي' -> {
                    val nextIsVowel = i + 1 < n && word[i + 1] in
                        charArrayOf(AR_FATHA, AR_KASRA, AR_DAMMA)
                    out.append(if (nextIsVowel) "j" else "iː")
                    i++
                }
                else -> {
                    val mapped = AR_LETTERS[c]
                    if (mapped != null) {
                        out.append(mapped)
                        lastConsonant = mapped
                    }
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun stripArabicDiacritics(word: String): String {
        val out = StringBuilder(word.length)
        for (c in word) {
            if (c in '\u064B'..'\u0652' || c == '\u0670' || c == '\u0640') continue
            out.append(c)
        }
        return out.toString()
    }

    // ------------------------------------------------------------- English

    private val EN_LEXICON: Map<String, String> = mapOf(
        "a" to "ə", "an" to "æn", "the" to "ðə", "and" to "ænd", "or" to "ɔːr",
        "hello" to "həˈloʊ", "hi" to "haɪ", "world" to "wɜːrld", "welcome" to "ˈwɛlkəm",
        "to" to "tuː", "of" to "əv", "in" to "ɪn", "is" to "ɪz", "are" to "ɑːr",
        "was" to "wʌz", "were" to "wɜːr", "be" to "biː", "been" to "bɪn",
        "i" to "aɪ", "you" to "juː", "he" to "hiː", "she" to "ʃiː", "it" to "ɪt",
        "we" to "wiː", "they" to "ðeɪ", "my" to "maɪ", "your" to "jɔːr",
        "this" to "ðɪs", "that" to "ðæt", "these" to "ðiːz", "those" to "ðoʊz",
        "good" to "ɡʊd", "morning" to "ˈmɔːrnɪŋ", "evening" to "ˈiːvnɪŋ",
        "night" to "naɪt", "day" to "deɪ", "today" to "təˈdeɪ", "tomorrow" to "təˈmɒroʊ",
        "please" to "pliːz", "thank" to "θæŋk", "thanks" to "θæŋks", "sorry" to "ˈsɒri",
        "yes" to "jɛs", "no" to "noʊ", "not" to "nɒt", "very" to "ˈvɛri",
        "book" to "bʊk", "read" to "riːd", "speak" to "spiːk", "speech" to "spiːtʃ",
        "voice" to "vɔɪs", "sound" to "saʊnd", "language" to "ˈlæŋɡwɪdʒ",
        "english" to "ˈɪŋɡlɪʃ", "bengali" to "bɛŋˈɡɔːli", "arabic" to "ˈærəbɪk",
        "offline" to "ˌɔːfˈlaɪn", "online" to "ˌɒnˈlaɪn", "model" to "ˈmɒdl",
        "test" to "tɛst", "text" to "tɛkst", "word" to "wɜːrd",
        "words" to "wɜːrdz", "custom" to "ˈkʌstəm",
        "settings" to "ˈsɛtɪŋz", "system" to "ˈsɪstəm", "default" to "dɪˈfɔːlt",
        "battery" to "ˈbætəri", "import" to "ˈɪmpɔːrt", "dictionary" to "ˈdɪkʃəneri",
        "call" to "kɔːl", "can" to "kæn", "do" to "duː", "does" to "dʌz",
        "have" to "hæv", "has" to "hæz", "will" to "wɪl", "would" to "wʊd",
        "with" to "wɪð", "for" to "fɔːr", "from" to "frʌm", "about" to "əˈbaʊt",
        "one" to "wʌn", "two" to "tuː", "three" to "θriː", "four" to "fɔːr",
        "five" to "faɪv", "six" to "sɪks", "seven" to "ˈsɛvn", "eight" to "eɪt",
        "nine" to "naɪn", "ten" to "tɛn", "hundred" to "ˈhʌndrəd",
        "thousand" to "ˈθaʊznd", "million" to "ˈmɪljən",
        "noor" to "nuːr", "noorvoice" to "nuːrvɔɪs", "assalamu" to "æsːælæmu"
    )

    private val EN_DIGRAPHS: List<Pair<String, String>> = listOf(
        "tch" to "tʃ", "igh" to "aɪ", "sch" to "sk",
        "ch" to "tʃ", "sh" to "ʃ", "ph" to "f", "th" to "θ", "wh" to "w",
        "ck" to "k", "ng" to "ŋ", "qu" to "kw",
        "oo" to "uː", "ee" to "iː", "ea" to "iː", "ai" to "eɪ", "ay" to "eɪ",
        "oa" to "oʊ", "ou" to "aʊ", "ow" to "aʊ", "oi" to "ɔɪ", "oy" to "ɔɪ",
        "au" to "ɔː", "aw" to "ɔː", "er" to "ər", "ir" to "ɜːr", "ur" to "ɜːr",
        "ar" to "ɑːr", "or" to "ɔːr", "ue" to "uː", "ew" to "uː"
    )

    fun englishWord(word: String): String {
        val key = word.lowercase()
        EN_LEXICON[key]?.let { return it }
        return englishRules(key)
    }

    fun englishRules(input: String): String {
        var word = input
        if (word.isEmpty()) return ""
        if (word.length > 2 && word.endsWith("e") && !word.endsWith("le") && !word.endsWith("ee")) {
            word = word.dropLast(1)
        }
        // collapse doubled consonants (but keep "ll" at the end readable)
        val out = StringBuilder()
        var i = 0
        while (i < word.length) {
            var matched = false
            for ((grapheme, phoneme) in EN_DIGRAPHS) {
                if (word.startsWith(grapheme, i)) {
                    out.append(phoneme)
                    i += grapheme.length
                    matched = true
                    break
                }
            }
            if (matched) continue
            val c = word[i]
            out.append(singleLetter(c, i, word))
            i++
        }
        return out.toString()
    }

    private fun singleLetter(c: Char, index: Int, word: String): String {
        val next = word.getOrNull(index + 1)
        return when (c) {
            'a' -> "æ"
            'b' -> "b"
            'c' -> if (next == 'e' || next == 'i' || next == 'y') "s" else "k"
            'd' -> "d"
            'e' -> "ɛ"
            'f' -> "f"
            'g' -> if (next == 'e' || next == 'i' || next == 'y') "dʒ" else "ɡ"
            'h' -> "h"
            'i' -> "ɪ"
            'j' -> "dʒ"
            'k' -> "k"
            'l' -> "l"
            'm' -> "m"
            'n' -> "n"
            'o' -> "ɒ"
            'p' -> "p"
            'q' -> "k"
            'r' -> "r"
            's' -> if (index == word.lastIndex && word.length > 2) "z" else "s"
            't' -> "t"
            'u' -> "ʌ"
            'v' -> "v"
            'w' -> "w"
            'x' -> "ks"
            'y' -> if (index == 0) "j" else "i"
            'z' -> "z"
            else -> ""
        }
    }
}
