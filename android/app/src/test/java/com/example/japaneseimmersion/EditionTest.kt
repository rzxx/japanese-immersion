package com.example.japaneseimmersion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EditionTest {
    private val sample = checkNotNull(javaClass.getResource("/sample-edition.json")).readText()

    @Test fun readsLocalizedHelpAndConnectedWords() {
        val edition = Edition.read(sample, HelpLanguage.RUSSIAN)
        assertEquals("Вода", edition.kanji.study?.meaning)
        val sentence = edition.sentences.single()
        assertEquals("Я выпил воду.", sentence.translation)
        val connection = sentence.connections.single()
        assertEquals("Эта частица", connection.clue.first().text)
        assertEquals(setOf("を", "水", "飲んだ"), connection.entries.map { sentence.parts[it].text }.toSet())
    }

    @Test fun acceptsUnversionedEditionsAndPreservesCorrections() {
        val document = JSONObject(sample)
        document.remove("revision")
        assertEquals(1, Edition.read(document.toString(), HelpLanguage.ENGLISH).revision)
        document.put("revision", 7)
        assertEquals(7, Edition.read(document.toString(), HelpLanguage.ENGLISH).revision)
    }

    @Test fun rejectsCluesPointingOutsideTheSentence() {
        val document = JSONObject(sample)
        document.getJSONArray("sentences").getJSONObject(0).getJSONArray("connections")
            .getJSONArray(0).getJSONObject(0).getJSONArray("parts").put(0, 99)
        assertThrows(IllegalArgumentException::class.java) {
            Edition.read(document.toString(), HelpLanguage.ENGLISH)
        }
    }
}
