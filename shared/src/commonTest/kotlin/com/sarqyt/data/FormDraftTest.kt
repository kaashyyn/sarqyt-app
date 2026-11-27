package com.sarqyt.data

import kotlin.test.*

class FormDraftTest {
    private val disk = mutableMapOf<String, String>()
    private fun open(key: String) = FormDraft(key, disk::get, { name, value -> disk[name] = value }, { disk.remove(it) })

    @Test fun unfinishedFieldsSurviveRecreationWithoutValidationOrSaveButton() {
        open("item").apply {
            string("title").value = "Набор десертов"
            string("price").value = "1."
            string("description").value = "Состав\nЕщё заполняю"
            boolean("itemKind", true).value = false
            int("step", 1).value = 3
        }
        val restored = open("item")
        assertEquals("Набор десертов", restored.value("title"))
        assertEquals("1.", restored.value("price"))
        assertEquals("Состав\nЕщё заполняю", restored.value("description"))
        assertFalse(restored.boolean("itemKind", true).value)
        assertEquals(3, restored.int("step", 1).value)
    }

    @Test fun discardDoesNotDeleteOtherForms() {
        val item = open("item")
        item.update("title", "Discard me")
        open("support").update("message", "Keep me")
        item.clear()
        assertFalse(item.hasValues)
        assertFalse(open("item").hasValues)
        assertEquals("Keep me", open("support").value("message"))
    }

    @Test fun lateSendResponseDoesNotEraseTextFromReopenedScreen() {
        val previousScreen = open("support")
        previousScreen.update("message", "First message")
        val reopened = open("support")
        reopened.update("message", "New message")
        assertFalse(previousScreen.clearIfValue("message", "First message"))
        assertEquals("New message", open("support").value("message"))
        assertTrue(reopened.clearIfValue("message", "New message"))
        assertFalse(open("support").hasValues)
    }

    @Test fun damagedStoredDraftDoesNotPreventOpeningForm() {
        disk["item"] = "{broken json"
        val item = open("item")
        assertFalse(item.hasValues)
        item.update("title", "New draft")
        assertEquals("New draft", open("item").value("title"))
    }
}
