package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.FileOutputStream

/** Read completed project metadata only; no reference images or incomplete drafts. */
internal object StorySharedMemory {
    private const val marker="story-scope-v1"
    private val pia=SocialPostContract.brandCredit

    private fun read(file:File)=JSONObject(file.readText())
    private fun write(file:File,value:JSONObject) {
        val temp=File.createTempFile("story-memory-", ".pending",file.parentFile)
        try {
            FileOutputStream(temp).use { out -> out.write(value.toString().toByteArray(Charsets.UTF_8)); out.fd.sync() }
            Files.move(temp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE)
        } finally { temp.delete() }
    }

    fun stories(base:File,channel:String,exclude:File?=null):List<JSONObject> =
        base.listFiles().orEmpty().asSequence().filter { it.isDirectory && it!=exclude }
            .sortedByDescending { File(it,"story.json").lastModified() }
            .mapNotNull { folder ->
                runCatching { read(File(folder,"story.json")) }.getOrNull()
                    ?.takeIf { SharedSocialContext.inScope(it,SharedSocialContext.Source.STORY,channel) && (it.optJSONArray("episodes")?.length() ?: 0)>0 }
                    ?.let { story -> JSONObject().put("channel",channel).put("title",story.optString("title"))
                        .put("category",story.optString("category")).put("topic",story.optString("story_situation"))
                        .put("episodes",JSONArray().apply {
                            val episodes=story.getJSONArray("episodes")
                            for(i in 0 until episodes.length()) {
                                val ep=episodes.getJSONObject(i)
                                put(JSONObject().put("synopsis",ep.optString("synopsis")).put("cover_incident",ep.optString("cover_incident")).put("ending",ep.optString("ending")))
                            }
                        }) }
            }.toList()

    fun socialGuidance(base:File,topic:String,other:SharedSocialContext.Source,rows:List<JSONObject>):String =
        SharedSocialContext.retrieve(topic,other,rows,pia,2)+
            SharedSocialContext.retrieve(topic,SharedSocialContext.Source.STORY,stories(base,pia),pia,1)

    private fun append(out:JSONArray,rows:JSONArray):JSONArray {
        for(i in 0 until rows.length()) out.put(rows.getJSONObject(i))
        return out
    }
    fun socialSnapshot(base:File,other:SharedSocialContext.Source,rows:List<JSONObject>):JSONArray {
        val out=CrossFormatNovelty.snapshot(other,rows)
        append(out,CrossFormatNovelty.snapshot(SharedSocialContext.Source.STORY,stories(base,pia),pia))
        return out.put(JSONObject().put("source","STORY").put("id",marker).put("segments",JSONArray()).put("concepts",JSONArray()))
    }
    fun includesStory(snapshot:JSONArray?):Boolean = snapshot!=null &&
        (0 until snapshot.length()).any { snapshot.getJSONObject(it).optString("id")==marker }
    fun liveSocialSnapshot(base:File,other:SharedSocialContext.Source,rows:List<JSONObject>,frozen:JSONArray):JSONArray =
        if(includesStory(frozen)) socialSnapshot(base,other,rows) else CrossFormatNovelty.snapshot(other,rows)

    private fun shorts(root:File):List<JSONObject> =
        File(root,"social_short_v1").listFiles().orEmpty().mapNotNull { runCatching {
            read(File(it,"draft.json"))
        }.getOrNull() }.sortedByDescending { it.optLong("createdAt") }

    /** Snapshot is committed before the first provider call; legacy specs never migrate. */
    @Synchronized fun freeze(job:File,spec:JSONObject):JSONObject? {
        if(spec.optInt("story_shared_memory_v1")!=1 || spec.optBoolean("kotlin_story")) return null
        val channel=spec.getString("channel")
        val file=File(job,"story-shared-memory.json")
        if(file.isFile) return read(file).also { require(it.getString("channel")==channel) }
        require(!job.listFiles().orEmpty().any { it.name=="outline.json" || it.name.startsWith("outline.json.") ||
            it.name=="creative_first_batch.json" || it.name.startsWith("EP") || it.name=="casting.json" || it.name=="casting.json.pending.json" } && !File(job,"creative").listFiles().orEmpty().any { it.name.endsWith(".json") && it.name!="http-metrics.json" }) {
            "ไม่พบความจำเดิมของงาน • เก็บ Checkpoint ไว้"
        }
        val project=job.parentFile ?: error("missing project")
        val base=project.parentFile ?: error("missing studio")
        val root=base.parentFile ?: error("missing app files")
        val old=stories(base,channel,project)
        // Existing frozen jobs return above without rewriting their snapshots.
        // Only explicit matching social records can enter a non-PIA story.
        val posts=SocialPostContract.read(File(root,"social_posts")).filter {
            SharedSocialContext.inScope(it,SharedSocialContext.Source.POST,channel)
        }
        val clips=shorts(root).filter {
            SharedSocialContext.inScope(it,SharedSocialContext.Source.SHORT,channel)
        }
        val cross=CrossFormatNovelty.snapshot(SharedSocialContext.Source.POST,posts,channel)
        append(cross,CrossFormatNovelty.snapshot(SharedSocialContext.Source.SHORT,clips,channel))
        val topic=spec.optString("story_situation").ifBlank { spec.optString("category") }
        val context=SharedSocialContext.retrieve(topic,SharedSocialContext.Source.STORY,old,channel,1)+
            SharedSocialContext.retrieve(topic,SharedSocialContext.Source.POST,posts,channel,1)+
            SharedSocialContext.retrieve(topic,SharedSocialContext.Source.SHORT,clips,channel,1)
        val snapshot=JSONObject().put("channel",channel).put("context",context).put("cross",cross)
            .put("outlines",JSONArray(old.map { JSONArray(outlineEventFingerprint(it)) }.filter { it.length()>0 }.take(100)))
        write(file,snapshot)
        return snapshot
    }
    fun outlines(snapshot:JSONObject):List<List<String>> {
        val rows=snapshot.getJSONArray("outlines")
        return (0 until rows.length()).map { i -> rows.getJSONArray(i).let { row -> (0 until row.length()).map { row.getString(it) } } }
    }
}
