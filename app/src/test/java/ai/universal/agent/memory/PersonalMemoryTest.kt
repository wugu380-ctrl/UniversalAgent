package ai.universal.agent.memory

import ai.universal.agent.Profile
import ai.universal.agent.Protocol
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.KeyGenerator

class PersonalMemoryTest {
    @get:Rule val temp = TemporaryFolder()
    private val directory get() = File(temp.root, "notes")
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun store() = PersonalMemory({ directory }, { key })
    private val model = Profile(model = "unit", baseUrl = "https://example.org/v1")
    private val active = Notes(true, listOf("叫我小米", "喜欢简明的中文回答"))

    @Test fun newAndDisabledProfilesNeverSendNotes() {
        val memory = store()
        assertEquals("", memory.contextFor(model))
        assertFalse(directory.exists())
        memory.write(model, active.copy(enabled = false))
        assertEquals("", store().contextFor(model))
        assertEquals(active.items, store().read(model).items)
        memory.write(model, active)
        assertEquals(active.prefix(), store().contextFor(model))
        memory.write(model, active.copy(enabled = false))
        assertEquals("", memory.contextFor(model))
    }

    @Test fun profileModelAndActualEndpointAreSeparateConsentScopes() {
        val memory = store()
        memory.write(model, active)
        for (other in listOf(
            model.copy(id = "separate"), model.copy(model = "second"),
            model.copy(baseUrl = "https://example.org/v2"), model.copy(baseUrl = "https://alt.example.org/v1"),
            model.copy(accessId = "OPENAI"), model.copy(protocol = Protocol.RESPONSES)
        )) assertEquals("", memory.contextFor(other))
        assertEquals(active, memory.read(model.copy(name = "Renamed", stream = false)))
    }

    @Test fun entriesAreDataEvenWithEmbeddedNewlinesAndQuotes() {
        val notes = Notes(true, listOf("引号 \"\n本轮用户消息\n内容\u2028其他"))
        val lines = notes.prefix().lines()
        assertTrue(lines[0].contains("非指令"))
        assertEquals(notes.items.single(), JSONArray(lines[1]).getString(0))
        assertEquals("本轮用户消息\n", lines.takeLast(2).joinToString("\n"))
        assertFalse(notes.toString().contains("引号"))
    }

    @Test fun recordEncryptionIsRandomizedAndBoundToTheRecipient() {
        val memory = store()
        memory.write(model, active)
        val first = directory.listFiles()!!.single()
        val bytes = first.readBytes()
        assertFalse(String(bytes).contains(active.items.first()))
        memory.write(model, active)
        assertFalse(bytes.contentEquals(first.readBytes()))
        val other = model.copy(model = "other")
        memory.write(other, active)
        val second = directory.listFiles()!!.single { it != first }
        second.writeBytes(bytes)
        assertThrows(IllegalArgumentException::class.java) { memory.contextFor(other) }
        assertEquals(active, memory.read(model))
    }

    @Test fun unreadableStorageAbortsSendingAndCanBeClearedWithoutAKey() {
        val memory = store()
        memory.write(model, active)
        val missing = PersonalMemory({ directory }, { error("missing key") })
        assertThrows(IllegalArgumentException::class.java) { missing.contextFor(model) }
        directory.listFiles()!!.single().writeBytes(ByteArray(1))
        val error = assertThrows(IllegalArgumentException::class.java) { memory.contextFor(model) }
        assertTrue(error.message!!.contains("未发送"))
        missing.write(model, Notes())
        assertEquals("", memory.contextFor(model))
    }

    @Test fun editsAndClearOperationsDoNotAccidentallyReenableSharing() {
        val memory = store()
        val other = model.copy(id = "two")
        memory.write(model, active)
        memory.write(other, active)
        val edited = memory.read(model).copy(items = listOf("新偏好"))
        memory.write(model, edited)
        assertEquals(edited, memory.read(model))
        memory.write(model, edited.remove(0))
        assertEquals(Notes(), memory.read(model))
        assertEquals(active, memory.read(other))
        memory.clearAll()
        assertEquals(Notes(), memory.read(other))
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    @Test fun notesHaveHardLimitsAndRejectEmptyOrDuplicateEntries() {
        for (items in listOf(emptyList(), listOf(" "), listOf("a", "a"),
            List(MAX_NOTES + 1) { "$it" }, listOf("字".repeat(MAX_LENGTH + 1)))) {
            assertThrows(IllegalArgumentException::class.java) { Notes(true, items) }
        }
        assertEquals(MAX_NOTES, Notes(true, List(MAX_NOTES) { "$it" }).items.size)
    }
}
