package ovh.verbois.shokzfiller.queue

import java.io.File
import java.io.IOException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Transfer metadata stored independently of the interrupted-copy journal and audio cache. */
class TransferHistory(private val file: File) {
    fun load(): List<Item> {
        val records = try {
            JSONArray(file.readText())
        } catch (_: IOException) {
            return emptyList()
        } catch (_: JSONException) {
            return emptyList()
        }
        return (0 until records.length()).mapNotNull { index ->
            val record = records.optJSONObject(index) ?: return@mapNotNull null
            try {
                val note = TransferNote.entries.firstOrNull { it.name == record.optString("note") }
                val stage = Stage.valueOf(record.getString("stage"))
                Item(
                    id = record.getString("id"),
                    title = record.getString("title"),
                    subtitle = record.getString("subtitle"),
                    folder = record.opt("folder") as? String,
                    stage = if (stage.active) Stage.Interrupted else stage,
                    progress = if (stage == Stage.Complete || stage == Stage.Skipped) 1f else 0f,
                    message = if (stage.active) "" else record.optString("message"),
                    note = note,
                    historical = true,
                )
            } catch (_: JSONException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    /** Replaces the snapshot only once the next one has been written completely. */
    @Throws(IOException::class)
    fun save(items: List<Item>) {
        val records = JSONArray()
        for (item in items) {
            records.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("subtitle", item.subtitle)
                    .put("folder", item.folder)
                    .put("stage", item.stage.name)
                    .put("message", item.message)
                    .put("note", item.note?.name),
            )
        }
        val temporary = File(file.path + ".tmp")
        try {
            temporary.outputStream().use { output ->
                output.write(records.toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            if (!temporary.renameTo(file)) throw IOException("Could not save transfer history")
        } finally {
            temporary.delete()
        }
    }
}
