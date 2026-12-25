package com.noorvoice.tts

import com.noorvoice.tts.text.PronunciationDictionary
import com.noorvoice.tts.text.TrilingualG2P
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrilingualG2PTest {

    @Test
    fun segmentsMixedSentenceByScript() {
        val segments = TrilingualG2P.segment("আমি hello السلام عليكم")
        assertEquals(3, segments.size)
        assertEquals(TrilingualG2P.LANG_BN, segments[0].language)
        assertEquals(TrilingualG2P.LANG_EN, segments[1].language)
        assertEquals(TrilingualG2P.LANG_AR, segments[2].language)
    }

    @Test
    fun bengaliRulesHandleConjunctsAndInherentVowel() {
        val kkho = TrilingualG2P.bengaliWord("ক্ষ")
        assertTrue("expected kkh in $kkho", kkho.startsWith("kk"))

        val kol = TrilingualG2P.bengaliWord("কল")
        assertTrue("expected inherent vowel in $kol", kol.contains("ɔ"))
        assertEquals("kɔl", kol)

        val ki = TrilingualG2P.bengaliWord("কি")
        assertEquals("ki", ki)

        val ggo = TrilingualG2P.bengaliWord("জ্ঞ")
        assertTrue(ggo.startsWith("ɡɡ"))
    }

    @Test
    fun arabicRulesHandleSunLetterAndShaddah() {
        val shams = TrilingualG2P.arabicWord("الشمس")
        assertTrue("expected assimilation in $shams", shams.startsWith("aʃʃ"))

        val qamar = TrilingualG2P.arabicWord("القمر")
        assertTrue("expected clear lam in $qamar", qamar.startsWith("al"))

        val shaddah = TrilingualG2P.arabicWord("مُحَمَّد")
        assertTrue("expected doubled consonant in $shaddah", shaddah.contains("mm"))
    }

    @Test
    fun englishLexiconAndRules() {
        assertEquals("həˈloʊ", TrilingualG2P.englishWord("hello"))
        val unknown = TrilingualG2P.englishWord("noorvoice")
        assertTrue(unknown.isNotEmpty())
    }

    @Test
    fun customDictionaryWins() {
        val dictionary = PronunciationDictionary.parse(
            "# comment\nNoor = nuːr\nhello = /həˈləʊ/\n"
        )
        assertEquals("nuːr", dictionary.lookup("Noor"))
        assertEquals("həˈləʊ", dictionary.lookup("hello"))
        assertEquals("nuːr", dictionary.lookup("noor"))

        val ipa = TrilingualG2P.toIpa("Noor", dictionary)
        assertEquals("nuːr", ipa)
    }

    @Test
    fun phonemizesThreeLanguagesInOneLine() {
        val text = "আসসালামু আলাইকুম, hello, السلام عليكم!"
        val segments = TrilingualG2P.phonemize(text)
        assertEquals(3, segments.size)
        assertTrue(segments.all { it.ipa.isNotBlank() })
        assertTrue(segments[1].ipa.contains("h"))
        val flat = TrilingualG2P.toIpa(text)
        assertTrue(flat.isNotBlank())
    }
}
