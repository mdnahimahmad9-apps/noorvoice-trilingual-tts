package com.noorvoice.tts.text

import java.text.Normalizer
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Canonical repair for Bengali, Arabic and English text before synthesis.
 *
 * The order of the steps is fixed:
 * 1. strip zero-width junk and Arabic Tatweel
 * 2. fold decomposed Bengali letters and two-part vowel signs
 * 3. reorder broken PDF visual-order Bengali matras
 * 4. Unicode NFC
 * 5. collapse duplicate matras and harakat
 * 6. speak numbers, decimals and percent signs as words
 */
object TrilingualTextRepair {

    private const val BN_CONSONANT_RANGE = "\u0995-\u09B9\u09DC-\u09DF"
    private const val BN_MATRA_RANGE = "\u09BE-\u09CC\u09D7"
    private const val AR_HARAKA_RANGE = "\u064B-\u0652\u0670"

    private val ZERO_WIDTH_AND_TATWEEL =
        Pattern.compile("[\u200B\u200E\u200F\uFEFF\u00AD\u0640]")

    private val MATRA_REORDER = Pattern.compile(
        "(^|[^\u0995-\u09B9\u09DC-\u09DF\u09CD])([\u09BF\u09C7\u09C8])" +
            "([\u0995-\u09B9\u09DC-\u09DF](?:\u09CD[\u0995-\u09B9\u09DC-\u09DF])*)"
    )

    private val DUPLICATE_BN_MATRA = Pattern.compile("([\u09BE-\u09CC\u09D7])\\1+")
    private val DUPLICATE_AR_HARAKA = Pattern.compile("([\u064B-\u0652\u0670])\\1+")
    private val MULTI_SPACE = Pattern.compile("[ \\t\\u00A0]{2,}")

    private val NUMBER_TOKEN = Pattern.compile(
        "[0-9\u09E6-\u09EF\u0660-\u0669]+(?:[.,][0-9\u09E6-\u09EF\u0660-\u0669]+)?" +
            "\\s*[%\u066A]?"
    )

    // ---------------------------------------------------------------- repair

    fun repair(input: String): String {
        if (input.isEmpty()) return ""
        var text = stripInvisible(input)
        text = foldBengaliDecomposed(text)
        text = reorderVisualOrderMatras(text)
        text = Normalizer.normalize(text, Normalizer.Form.NFC)
        // NFC leaves the Bengali nukta letters decomposed on Android and on the
        // JVM, so fold them again to keep the canonical precomposed letters.
        text = foldBengaliDecomposed(text)
        text = collapseDuplicates(text)
        text = expandNumbers(text)
        return MULTI_SPACE.matcher(text).replaceAll(" ").trim()
    }

    fun stripInvisible(input: String): String =
        ZERO_WIDTH_AND_TATWEEL.matcher(input).replaceAll("")

    fun foldBengaliDecomposed(input: String): String {
        var text = input
        text = text.replace("\u09AF\u09BC", "\u09DF") // য + ় -> য়
        text = text.replace("\u09A1\u09BC", "\u09DC") // ড + ় -> ড়
        text = text.replace("\u09A2\u09BC", "\u09DD") // ঢ + ় -> ঢ়
        text = text.replace("\u09C7\u09BE", "\u09CB") // ে + া -> ো
        text = text.replace("\u09C7\u09D7", "\u09CC") // ে + ৗ -> ৌ
        return text
    }

    /**
     * A PDF export can put a matra before its consonant (visual order). The rule
     * is applied until the text stops changing, so words with more than one
     * broken matra are fully repaired. Correct words never match the rule.
     */
    fun reorderVisualOrderMatras(input: String): String {
        var text = input
        repeat(4) {
            val next = MATRA_REORDER.matcher(text).replaceAll("$1$3$2")
            if (next == text) return text
            text = next
        }
        return text
    }

    fun collapseDuplicates(input: String): String {
        var text = DUPLICATE_BN_MATRA.matcher(input).replaceAll("$1")
        text = DUPLICATE_AR_HARAKA.matcher(text).replaceAll("$1")
        return text
    }

    // --------------------------------------------------------------- numbers

    fun expandNumbers(input: String): String {
        val matcher = NUMBER_TOKEN.matcher(input)
        val out = StringBuffer()
        while (matcher.find()) {
            val token = matcher.group()
            var number = token.trim()
            var percent = false
            if (number.endsWith("%") || number.endsWith("\u066A")) {
                percent = true
                number = number.dropLast(1).trim()
            }
            val script = scriptOf(number)
            val spoken = numberToWords(number, script)
            val replacement = if (percent) "$spoken ${percentWord(script)}" else spoken
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement))
        }
        matcher.appendTail(out)
        return out.toString()
    }

    private fun scriptOf(number: String): String {
        val first = number.firstOrNull() ?: return SCRIPT_EN
        return when (first) {
            in '\u09E6'..'\u09EF' -> SCRIPT_BN
            in '\u0660'..'\u0669' -> SCRIPT_AR
            else -> SCRIPT_EN
        }
    }

    private fun digitValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in '\u09E6'..'\u09EF' -> c - '\u09E6'
        in '\u0660'..'\u0669' -> c - '\u0660'
        else -> -1
    }

    fun numberToWords(number: String, script: String): String {
        val parts = number.split('.', ',')
        val wholeDigits = parts[0].filter { digitValue(it) >= 0 }
        if (wholeDigits.isEmpty()) return number
        val whole = if (wholeDigits.length > 12) 0L else wholeDigits.toLong()
        val wholeWords = if (wholeDigits.length > 12) {
            digitsToWords(wholeDigits, script)
        } else {
            cardinal(whole, script)
        }
        if (parts.size < 2) return wholeWords
        val fraction = parts[1].filter { digitValue(it) >= 0 }
        if (fraction.isEmpty()) return wholeWords
        return wholeWords + " " + pointWord(script) + " " + digitsToWords(fraction, script)
    }

    private fun digitsToWords(digits: String, script: String): String =
        digits.map { d ->
            val v = digitValue(d)
            if (v < 0) "" else digitWord(v, script)
        }.filter { it.isNotEmpty() }.joinToString(" ")

    fun cardinal(n: Long, script: String): String = when (script) {
        SCRIPT_BN -> bengaliCardinal(n)
        SCRIPT_AR -> arabicCardinal(n)
        else -> englishCardinal(n)
    }

    private fun englishCardinal(n: Long): String {
        if (n == 0L) return "zero"
        if (n < 0) return "minus " + englishCardinal(-n)
        val out = StringBuilder()
        var value = n
        val scales = listOf(
            1_000_000_000L to "billion",
            1_000_000L to "million",
            1_000L to "thousand",
            1L to ""
        )
        for ((scale, name) in scales) {
            if (value >= scale) {
                val count = value / scale
                if (count > 0) {
                    if (out.isNotEmpty()) out.append(' ')
                    out.append(englishUnder1000(count))
                    if (name.isNotEmpty()) out.append(' ').append(name)
                }
                value %= scale
            }
        }
        return out.toString()
    }

    private fun englishUnder1000(n: Long): String {
        val ones = arrayOf(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
            "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
            "seventeen", "eighteen", "nineteen"
        )
        val tens = arrayOf(
            "", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"
        )
        val out = StringBuilder()
        var value = n
        if (value >= 100) {
            out.append(ones[(value / 100).toInt()]).append(" hundred")
            value %= 100
            if (value > 0) out.append(' ')
        }
        if (value >= 20) {
            out.append(tens[(value / 10).toInt()])
            if (value % 10 > 0) out.append(' ').append(ones[(value % 10).toInt()])
        } else if (value > 0 || out.isEmpty()) {
            out.append(ones[value.toInt()])
        }
        return out.toString()
    }

    private val BN_UNDER_100 = arrayOf(
        "শূন্য", "এক", "দুই", "তিন", "চার", "পাঁচ", "ছয়", "সাত", "আট", "নয়",
        "দশ", "এগারো", "বারো", "তেরো", "চৌদ্দ", "পনেরো", "ষোলো", "সতেরো", "আঠারো", "উনিশ",
        "বিশ", "একুশ", "বাইশ", "তেইশ", "চব্বিশ", "পঁচিশ", "ছাব্বিশ", "সাতাশ", "আটাশ", "ঊনত্রিশ",
        "ত্রিশ", "একত্রিশ", "বত্রিশ", "তেত্রিশ", "চৌত্রিশ", "পঁয়ত্রিশ", "ছত্রিশ", "সাঁইত্রিশ", "আটত্রিশ", "ঊনচল্লিশ",
        "চল্লিশ", "একচল্লিশ", "বিয়াল্লিশ", "তেতাল্লিশ", "চুয়াল্লিশ", "পঁয়তাল্লিশ", "ছেচল্লিশ", "সাতচল্লিশ", "আটচল্লিশ", "ঊনপঞ্চাশ",
        "পঞ্চাশ", "একান্ন", "বাহান্ন", "তিপ্পান্ন", "চুয়ান্ন", "পঞ্চান্ন", "ছাপ্পান্ন", "সাতান্ন", "আটান্ন", "ঊনষাট",
        "ষাট", "একষট্টি", "বাষট্টি", "তেষট্টি", "চৌষট্টি", "পঁয়ষট্টি", "ছেষট্টি", "সাতষট্টি", "আটষট্টি", "ঊনসত্তর",
        "সত্তর", "একাত্তর", "বাহাত্তর", "তিয়াত্তর", "চুয়াত্তর", "পঁচাত্তর", "ছিয়াত্তর", "সাতাত্তর", "আটাত্তর", "ঊনআশি",
        "আশি", "একাশি", "বিরাশি", "তিরাশি", "চুরাশি", "পঁচাশি", "ছিয়াশি", "সাতাশি", "আটাশি", "ঊননব্বই",
        "নব্বই", "একানব্বই", "বিরানব্বই", "তিরানব্বই", "চুরানব্বই", "পঁচানব্বই", "ছিয়ানব্বই", "সাতানব্বই", "আটানব্বই", "নিরানব্বই"
    )

    private fun bengaliCardinal(n: Long): String {
        if (n == 0L) return BN_UNDER_100[0]
        if (n < 0) return "ঋণাত্মক " + bengaliCardinal(-n)
        if (n < 100) return BN_UNDER_100[n.toInt()]
        val out = StringBuilder()
        var value = n
        val crore = value / 10_000_000L
        if (crore > 0) {
            out.append(bengaliCardinal(crore)).append(" কোটি")
            value %= 10_000_000L
        }
        val lakh = value / 100_000L
        if (lakh > 0) {
            if (out.isNotEmpty()) out.append(' ')
            out.append(bengaliCardinal(lakh)).append(" লক্ষ")
            value %= 100_000L
        }
        val thousand = value / 1000L
        if (thousand > 0) {
            if (out.isNotEmpty()) out.append(' ')
            out.append(bengaliCardinal(thousand)).append(" হাজার")
            value %= 1000L
        }
        val hundred = value / 100L
        if (hundred > 0) {
            if (out.isNotEmpty()) out.append(' ')
            if (hundred == 1L) out.append("একশ") else out.append(BN_UNDER_100[hundred.toInt()]).append("শ")
            value %= 100L
        }
        if (value > 0) {
            if (out.isNotEmpty()) out.append(' ')
            out.append(BN_UNDER_100[value.toInt()])
        }
        return out.toString()
    }

    private val AR_UNDER_20 = arrayOf(
        "صفر", "واحد", "اثنان", "ثلاثة", "أربعة", "خمسة", "ستة", "سبعة", "ثمانية", "تسعة",
        "عشرة", "أحد عشر", "اثنا عشر", "ثلاثة عشر", "أربعة عشر", "خمسة عشر", "ستة عشر",
        "سبعة عشر", "ثمانية عشر", "تسعة عشر"
    )
    private val AR_TENS = arrayOf(
        "", "", "عشرون", "ثلاثون", "أربعون", "خمسون", "ستون", "سبعون", "ثمانون", "تسعون"
    )
    private val AR_HUNDREDS = arrayOf(
        "", "مئة", "مئتان", "ثلاثمئة", "أربعمئة", "خمسمئة", "ستمئة", "سبعمئة", "ثمانمئة", "تسعمئة"
    )

    private fun arabicCardinal(n: Long): String {
        if (n == 0L) return AR_UNDER_20[0]
        if (n < 0) return "سالب " + arabicCardinal(-n)
        if (n < 20) return AR_UNDER_20[n.toInt()]
        if (n < 100) {
            val unit = (n % 10).toInt()
            val ten = AR_TENS[(n / 10).toInt()]
            return if (unit == 0) ten else AR_UNDER_20[unit] + " و" + ten
        }
        if (n < 1000) {
            val rest = n % 100
            val hundreds = AR_HUNDREDS[(n / 100).toInt()]
            return if (rest == 0L) hundreds else hundreds + " و" + arabicCardinal(rest)
        }
        if (n < 1_000_000) {
            val thousands = n / 1000
            val rest = n % 1000
            val head = when (thousands) {
                1L -> "ألف"
                2L -> "ألفان"
                in 3L..10L -> arabicCardinal(thousands) + " آلاف"
                else -> arabicCardinal(thousands) + " ألف"
            }
            return if (rest == 0L) head else head + " و" + arabicCardinal(rest)
        }
        val millions = n / 1_000_000
        val rest = n % 1_000_000
        val head = when (millions) {
            1L -> "مليون"
            2L -> "مليونان"
            in 3L..10L -> arabicCardinal(millions) + " ملايين"
            else -> arabicCardinal(millions) + " مليون"
        }
        return if (rest == 0L) head else head + " و" + arabicCardinal(rest)
    }

    private fun digitWord(digit: Int, script: String): String = when (script) {
        SCRIPT_BN -> BN_UNDER_100[digit.coerceIn(0, 9)]
        SCRIPT_AR -> AR_UNDER_20[digit.coerceIn(0, 9)]
        else -> englishUnder1000(digit.toLong())
    }

    private fun pointWord(script: String): String = when (script) {
        SCRIPT_BN -> "দশমিক"
        SCRIPT_AR -> "فاصلة"
        else -> "point"
    }

    private fun percentWord(script: String): String = when (script) {
        SCRIPT_BN -> "শতাংশ"
        SCRIPT_AR -> "بالمئة"
        else -> "percent"
    }

    const val SCRIPT_BN = "bn"
    const val SCRIPT_AR = "ar"
    const val SCRIPT_EN = "en"
}
