package com.pearparinya.automovie

import java.io.File
import kotlin.random.Random
import org.json.JSONObject

/** Reserve one narrative choice per project before writing its first outline. */
internal object StandPlotHistory {
    private const val filename = "stand_plot_choice.json"

    @Synchronized fun select(folder: File, channel: String, plots: List<String>, approaches: List<String>,
                             random: Random): Pair<String, String>? {
        val file = File(folder, filename)
        if (file.isFile) {
            val row = GeminiStoryFiles.read(file)
            return row.getString("plot") to row.getString("approach")
        }
        // A legacy outline can have scene checkpoints produced by the original algorithm.
        if (File(folder, "outline.json").exists() || File(folder, "outline.json.pending.json").exists()) return null
        val counts = mutableMapOf<Pair<String, String>, Int>()
        val plotCounts = mutableMapOf<String, Int>()
        val projects = folder.parentFile?.parentFile?.listFiles().orEmpty()
        for (project in projects) {
            val previous = File(File(project, folder.name), filename)
            if (!previous.isFile) continue
            val row = GeminiStoryFiles.read(previous)
            if (row.optString("channel") != channel) continue
            val plot = row.getString("plot")
            val key = plot to row.getString("approach")
            counts[key] = (counts[key] ?: 0) + 1
            plotCounts[plot] = (plotCounts[plot] ?: 0) + 1
        }
        val options = plots.flatMap { plot -> approaches.map { plot to it } }.shuffled(random)
        val choice = options.minWith(compareBy({ counts[it] ?: 0 }, { plotCounts[it.first] ?: 0 }))
        GeminiStoryFiles.write(file, JSONObject().put("channel", channel)
            .put("plot", choice.first).put("approach", choice.second))
        return choice
    }
}
