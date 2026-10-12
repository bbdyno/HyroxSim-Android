package com.bbdyno.hyroxsim.sync.garmin

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GarminImportServiceTest {

    @Test
    fun `decodes workout completed envelope and persists via onImport`() = runBlocking {
        val bridge = StubGarminBridge(paired = true)
        var imported: CompletedWorkout? = null
        val service = GarminImportService(
            bridge = bridge,
            scope = CoroutineScope(UnconfinedTestDispatcher()),
            onImport = { imported = it },
        )
        service.start()

        val envelope = mapOf(
            MessageProtocol.Key.VERSION to MessageProtocol.VERSION,
            MessageProtocol.Key.TYPE to MessageProtocol.Type.WORKOUT_COMPLETED,
            MessageProtocol.Key.ID to "wk-1",
            MessageProtocol.Key.PAYLOAD to mapOf(
                "id" to "wk-1",
                "templateName" to "Hyrox Men's Open",
                "division" to "menOpenSingle",
                "startedAtMs" to 1_000L,
                "finishedAtMs" to 5_000L,
                "source" to "garmin",
                "segments" to listOf(
                    mapOf(
                        "index" to 0,
                        "type" to "run",
                        "startedAtMs" to 1_000L,
                        "endedAtMs" to 2_000L,
                        "pausedDurationMs" to 0L,
                    ),
                ),
            ),
        )

        bridge.simulateMessage(envelope)

        assertNotNull("expected imported workout", imported)
        assertEquals("wk-1", imported?.id)
        assertEquals("Hyrox Men's Open", imported?.templateName)
        assertEquals(1, imported?.segments?.size)

        // ACK should be echoed back to the bridge.
        val ack = bridge.capturedEnvelopes.firstOrNull { it[MessageProtocol.Key.TYPE] == MessageProtocol.Type.ACK }
        assertNotNull("expected ack envelope", ack)
        assertEquals("wk-1", ack?.get(MessageProtocol.Key.ID))
    }

    @Test
    fun `ignores non-workout envelopes`() = runBlocking {
        val bridge = StubGarminBridge(paired = true)
        var imported: CompletedWorkout? = null
        val service = GarminImportService(
            bridge = bridge,
            scope = CoroutineScope(Dispatchers.Unconfined),
            onImport = { imported = it },
        )
        service.start()

        bridge.simulateMessage(
            mapOf(
                MessageProtocol.Key.TYPE to MessageProtocol.Type.HELLO,
                MessageProtocol.Key.ID to "x",
            )
        )

        assertNull(imported)
        assertTrue("no ack for hello", bridge.capturedEnvelopes.isEmpty())
    }

    private fun segment(index: Int) = mapOf(
        "index" to index,
        "type" to if (index % 2 == 0) "run" else "station",
        "startedAtMs" to 1_000L + index * 1_000L,
        "endedAtMs" to 2_000L + index * 1_000L,
        "pausedDurationMs" to 0L,
    )

    private fun part(id: String, index: Int, count: Int, segments: List<Int>): Map<String, Any?> {
        val payload = HashMap<String, Any?>()
        payload["segments"] = segments.map(::segment)
        if (index == 0) {
            payload["id"] = id
            payload["templateName"] = "Hyrox Men's Open"
            payload["division"] = "menOpenSingle"
            payload["startedAtMs"] = 1_000L
            payload["finishedAtMs"] = 9_000L
            payload["source"] = "garmin"
        }
        return mapOf(
            MessageProtocol.Key.VERSION to MessageProtocol.VERSION,
            MessageProtocol.Key.TYPE to MessageProtocol.Type.WORKOUT_PART,
            MessageProtocol.Key.ID to id,
            MessageProtocol.Key.CHUNK to mapOf("i" to index, "n" to count),
            MessageProtocol.Key.PAYLOAD to payload,
        )
    }

    @Test
    fun `assembles workout parts and acks only once complete`() = runBlocking {
        val bridge = StubGarminBridge(paired = true)
        val imported = ArrayList<CompletedWorkout>()
        GarminImportService(
            bridge = bridge,
            scope = CoroutineScope(UnconfinedTestDispatcher()),
            onImport = { imported.add(it) },
        ).start()

        bridge.simulateMessage(part("wk-9", 0, 3, listOf(0, 1)))
        bridge.simulateMessage(part("wk-9", 1, 3, listOf(2, 3)))
        assertTrue("nothing imported before the last part", imported.isEmpty())
        assertTrue("no ack before the last part", bridge.capturedEnvelopes.isEmpty())

        bridge.simulateMessage(part("wk-9", 2, 3, listOf(4)))

        assertEquals(1, imported.size)
        assertEquals("wk-9", imported[0].id)
        assertEquals(listOf(0, 1, 2, 3, 4), imported[0].segments.map { it.index })
        val acks = bridge.capturedEnvelopes.filter { it[MessageProtocol.Key.TYPE] == MessageProtocol.Type.ACK }
        assertEquals(1, acks.size)
        assertEquals("wk-9", acks[0][MessageProtocol.Key.ID])
    }

    @Test
    fun `restarted transfer discards stale parts`() = runBlocking {
        val bridge = StubGarminBridge(paired = true)
        val imported = ArrayList<CompletedWorkout>()
        GarminImportService(
            bridge = bridge,
            scope = CoroutineScope(UnconfinedTestDispatcher()),
            onImport = { imported.add(it) },
        ).start()

        bridge.simulateMessage(part("wk-7", 0, 2, listOf(0)))
        // Part 1 lost; the watch resends everything on the next connection.
        bridge.simulateMessage(part("wk-7", 0, 2, listOf(0)))
        assertTrue(imported.isEmpty())
        bridge.simulateMessage(part("wk-7", 1, 2, listOf(1)))

        assertEquals(1, imported.size)
        assertEquals(2, imported[0].segments.size)
    }

    @Test
    fun `later part without the first imports nothing`() = runBlocking {
        val bridge = StubGarminBridge(paired = true)
        val imported = ArrayList<CompletedWorkout>()
        GarminImportService(
            bridge = bridge,
            scope = CoroutineScope(UnconfinedTestDispatcher()),
            onImport = { imported.add(it) },
        ).start()

        bridge.simulateMessage(part("wk-5", 1, 2, listOf(1)))

        assertTrue(imported.isEmpty())
        assertTrue(bridge.capturedEnvelopes.isEmpty())
    }
}
