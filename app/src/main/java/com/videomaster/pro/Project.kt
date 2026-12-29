package com.videomaster.pro

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Cue(val startMs: Long, val endMs: Long, val text: String)

data class Clip(
    var uri: String,
    var startMs: Long,
    var endMs: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    var speed: Float = 1f,
    var rotation: Int = 0,
    var brightness: Float = 0f,
    var contrast: Float = 0f,
    var saturation: Float = 0f,
    var filter: Int = 0,
    var text: String = "",
    var muted: Boolean = false,
    var sharpen: Float = 0f,
    var effect: Int = 0,
    var color: Int = 0,
    var style: Int = 0,
    var font: Int = 0,
    var position: Int = 0,
    var cues: List<Cue> = emptyList()
)

class Project(val id: String, var name: String) {
    val clips = mutableListOf<Clip>()
    var ratio = 0f // 0 = same as first clip
    var music: String? = null

    fun save(context: Context) {
        val array = JSONArray()
        clips.forEach { c ->
            array.put(JSONObject()
                .put("uri", c.uri).put("start", c.startMs).put("end", c.endMs).put("duration", c.durationMs)
                .put("w", c.width).put("h", c.height).put("speed", c.speed.toDouble()).put("rotation", c.rotation)
                .put("brightness", c.brightness.toDouble()).put("contrast", c.contrast.toDouble())
                .put("saturation", c.saturation.toDouble()).put("filter", c.filter)
                .put("text", c.text).put("muted", c.muted)
                .put("sharpen", c.sharpen.toDouble()).put("effect", c.effect)
                .put("color", c.color).put("style", c.style).put("font", c.font).put("position", c.position)
                .put("cues", JSONArray(c.cues.map { JSONObject().put("s", it.startMs).put("e", it.endMs).put("t", it.text) })))
        }
        val json = JSONObject().put("name", name).put("ratio", ratio.toDouble()).put("clips", array)
        music?.let { json.put("music", it) }
        // Write to a temp file first so a crash cannot corrupt the saved project.
        val temp = File(dir(context), "$id.tmp")
        temp.writeText(json.toString())
        temp.renameTo(File(dir(context), "$id.json"))
    }

    companion object {
        private fun dir(context: Context) = File(context.filesDir, "projects").apply { mkdirs() }

        fun delete(context: Context, id: String) {
            File(dir(context), "$id.json").delete()
        }

        fun all(context: Context): List<Project> =
            (dir(context).listFiles() ?: emptyArray<File>())
                .filter { it.extension == "json" }
                .sortedByDescending { it.lastModified() }
                .mapNotNull { runCatching { load(it) }.getOrNull() }

        private fun load(file: File): Project {
            val json = JSONObject(file.readText())
            val project = Project(file.nameWithoutExtension, json.getString("name"))
            project.ratio = json.getDouble("ratio").toFloat()
            project.music = if (json.has("music")) json.getString("music") else null
            val array = json.getJSONArray("clips")
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                project.clips.add(Clip(
                    o.getString("uri"), o.getLong("start"), o.getLong("end"), o.getLong("duration"),
                    o.getInt("w"), o.getInt("h"), o.getDouble("speed").toFloat(), o.getInt("rotation"),
                    o.getDouble("brightness").toFloat(), o.getDouble("contrast").toFloat(),
                    o.getDouble("saturation").toFloat(), o.getInt("filter"),
                    o.getString("text"), o.getBoolean("muted"),
                    o.optDouble("sharpen", 0.0).toFloat(), o.optInt("effect", 0),
                    o.optInt("color"), o.optInt("style"), o.optInt("font"), o.optInt("position"),
                    o.optJSONArray("cues")?.let { a ->
                        (0 until a.length()).map { a.getJSONObject(it) }.map { Cue(it.getLong("s"), it.getLong("e"), it.getString("t")) }
                    } ?: emptyList()))
            }
            return project
        }
    }
}
