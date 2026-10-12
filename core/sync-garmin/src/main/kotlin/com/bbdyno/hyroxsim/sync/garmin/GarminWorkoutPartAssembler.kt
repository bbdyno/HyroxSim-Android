package com.bbdyno.hyroxsim.sync.garmin

/**
 * Collects `workout.completed.part` envelopes and turns a complete set back
 * into one `workout.completed` envelope.
 *
 * A 31-segment workout does not fit in a single Connect IQ message, so the
 * watch cuts the segment list into parts and sends them in order; only part
 * 0 carries the header (id, template, timestamps). Nothing is returned —
 * and so nothing is acked — until every part has arrived, which makes the
 * watch resend the whole workout on the next connection if one was lost.
 */
class GarminWorkoutPartAssembler {

    private class Pending(val count: Int) {
        val parts = HashMap<Int, Map<*, *>>()
    }

    // Insertion-ordered so interrupted transfers can be evicted oldest-first.
    private val pending = LinkedHashMap<String, Pending>()

    @Synchronized
    fun add(envelope: Map<String, Any?>): Map<String, Any?>? {
        val id = envelope[MessageProtocol.Key.ID] as? String ?: return null
        val chunk = envelope[MessageProtocol.Key.CHUNK] as? Map<*, *> ?: return null
        val index = (chunk["i"] as? Number)?.toInt() ?: return null
        val count = (chunk["n"] as? Number)?.toInt() ?: return null
        val payload = envelope[MessageProtocol.Key.PAYLOAD] as? Map<*, *> ?: return null
        if (count !in 1..MAX_PARTS || index !in 0 until count) return null

        // A different part count, or part 0 arriving again, is a fresh
        // transfer: drop what was left over from the interrupted one.
        var entry = pending.remove(id)
        if (entry == null || entry.count != count || (index == 0 && entry.parts.containsKey(0))) {
            entry = Pending(count)
        }
        entry.parts[index] = payload
        pending[id] = entry
        while (pending.size > MAX_PENDING) {
            pending.remove(pending.keys.first())
        }

        if (entry.parts.size != count) return null
        val segments = ArrayList<Any?>()
        for (i in 0 until count) {
            val partSegments = entry.parts[i]?.get("segments") as? List<*> ?: return null
            segments.addAll(partSegments)
        }
        val merged = HashMap<Any?, Any?>(entry.parts[0] ?: return null)
        merged["segments"] = segments
        pending.remove(id)

        return envelope.toMutableMap().apply {
            this[MessageProtocol.Key.TYPE] = MessageProtocol.Type.WORKOUT_COMPLETED
            this[MessageProtocol.Key.PAYLOAD] = merged
            remove(MessageProtocol.Key.CHUNK)
        }
    }

    private companion object {
        const val MAX_PENDING = 4
        const val MAX_PARTS = 64
    }
}
