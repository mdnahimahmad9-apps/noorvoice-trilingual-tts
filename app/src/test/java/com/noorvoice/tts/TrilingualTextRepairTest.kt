package com.noorvoice.tts

import com.noorvoice.tts.text.TrilingualTextRepair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

class TrilingualTextRepairTest {

    @Test
    fun stripsZeroWidthJunkAndTatweel() {
        val dirty = "ক\u200Bম\u200Eন\u200F \uFEFFআ\u00ADছে\u0640ন"
        val clean = TrilingualTextRepair.repair(dirty)
        assertFalse(clean.contains("\u200B"))
        assertFalse(clean.contains("\u200E"))
        assertFalse(clean.contains("\u200F"))
        assertFalse(clean.contains("\uFEFF"))
        assertFalse(clean.contains("\u00AD"))
        assertFalse(clean.contains("\u0640"))
        assertEquals("কমন আছেন", clean)
    }

    @Test
    fun foldsDecomposedBengaliLetters() {
        val decomposed = "য\u09BC" + "ড\u09BC" + "ঢ\u09BC" + "ে\u09BE" + "ে\u09D7"
        val folded = TrilingualTextRepair.foldBengaliDecomposed(decomposed)
        assertEquals("\u09DF\u09DC\u09DD\u09CB\u09CC", folded)
    }

    @Test
    fun reordersBrokenPdfMatras() {
        // A PDF export puts the matra before the consonant.
        assertEquals("কি", TrilingualTextRepair.repair("িক"))
        assertEquals("পিনি", TrilingualTextRepair.repair("িপিন"))
        // মেয়ে: ি/ে matra comes before its consonant in the broken input
        val expected = "\u09AE\u09C7\u09DF\u09C7"
        assertEquals(expected, TrilingualTextRepair.repair("েমেয়ে"))
    }

    @Test
    fun collapsesDuplicateMatras() {
        assertEquals("কো", TrilingualTextRepair.collapseDuplicates("কোো"))
        assertEquals("কি", TrilingualTextRepair.collapseDuplicates("কিি"))
    }

    @Test
    fun collapsesDuplicateArabicHarakat() {
        assertEquals("مُحَمَّد", TrilingualTextRepair.collapseDuplicates("مُُحَمَّد"))
    }

    @Test
    fun normalizesToNfc() {
        val decomposed = Normalizer.normalize("é", Normalizer.Form.NFD)
        assertTrue(decomposed.length > 1)
        assertEquals("é", TrilingualTextRepair.repair(decomposed))
    }

    @Test
    fun expandsBengaliNumbers() {
        assertEquals("পঁচিশ", TrilingualTextRepair.repair("২৫"))
        assertEquals("একশ একুশ", TrilingualTextRepair.repair("১২১"))
        assertEquals("তিন হাজার", TrilingualTextRepair.repair("৩০০০"))
    }

    @Test
    fun expandsEnglishNumbersAndPercent() {
        assertEquals("twelve", TrilingualTextRepair.repair("12"))
        assertEquals("fifty percent", TrilingualTextRepair.repair("50%"))
        assertEquals("three point five", TrilingualTextRepair.repair("3.5"))
    }

    @Test
    fun expandsArabicNumbers() {
        assertEquals("ثلاثة", TrilingualTextRepair.repair("٣"))
        assertEquals("خمسة وعشرون", TrilingualTextRepair.repair("٢٥"))
    }

    @Test
    fun keepsMixedSentenceText() {
        val mixed = "আসসালামু আলাইকুম ২৫%, السلام عليكم, hello world!"
        val repaired = TrilingualTextRepair.repair(mixed)
        assertTrue(repaired.contains("পঁচিশ শতাংশ"))
        assertTrue(repaired.contains("السلام عليكم"))
        assertTrue(repaired.contains("hello world"))
    }
}
