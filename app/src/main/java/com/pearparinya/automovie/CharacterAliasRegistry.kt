package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** User-confirmed names scoped to one story; an alias cannot point to two identities. */
internal object CharacterAliasRegistry {
    private const val piaName = "นายเปีย บ้านคลองขุด"
    private const val presenterPattern = "(?:Nai +)?Pia +Ban +Khlong +Khud"
    const val token = "(?:(?i:$presenterPattern)|[A-Za-z][A-Za-z0-9_-]*)"
    private val presenterPhrase = Regex("(?<![A-Za-z0-9_-])$presenterPattern(?![A-Za-z0-9_-])", RegexOption.IGNORE_CASE)
    private val placePhrase = Regex("(?<![A-Za-z0-9_-])(in|at|from|near|to) +(Ban +Khlong +Khud)(?![A-Za-z0-9_-])", RegexOption.IGNORE_CASE)
    private fun validAlias(alias: String) = acceptedAlias.matches(alias) || presenterPhrase.matches(alias)

    private val acceptedAlias = Regex("[A-Za-z][A-Za-z0-9_-]{0,80}")
    private fun key(alias: String)=alias.trim().lowercase(Locale.ROOT)
    fun identityId(name: String, master: String): String =
        java.util.UUID.nameUUIDFromBytes((name+"\n"+master.lowercase(Locale.ROOT)).toByteArray(Charsets.UTF_8)).toString()
    fun add(registry: JSONObject, alias: String, name: String, master: String, characterId: String = identityId(name,master)) {
        require(validAlias(alias))
        require(name.isNotBlank() && master.isNotBlank() && characterId.isNotBlank())
        val entries=registry.optJSONArray("entries") ?: JSONArray().also { registry.put("entries",it) }
        for(i in 0 until entries.length()) {
            val item=entries.getJSONObject(i)
            if(key(item.getString("alias"))==key(alias)) {
                require(item.getString("name")==name && item.getString("master").equals(master,true)) { "ชื่อนี้เคยจับคู่กับตัวละครอื่นแล้ว" }
                require(!item.has("character_id") || item.optString("character_id")==characterId) { "รหัสตัวละครไม่ตรงกับ MASTER" }
                item.put("character_id",characterId)
                return
            }
        }
        entries.put(JSONObject().put("alias",alias).put("name",name).put("master",master).put("character_id",characterId))
    }
    fun definitions(folder: File, spec: JSONObject): List<JSONObject> {
        val file = File(folder,"character_identities.json")
        val previous = if (file.isFile) GeminiStoryFiles.read(file).optJSONArray("entries") ?: JSONArray() else JSONArray()
        val actors = FlowCast.definitions(spec).map { JSONObject(it.toString()) }
        val rows = FlowCast.storyRegistry(actors, previous)
        return actors.mapIndexed { i, actor ->
            val row = rows.getJSONObject(i)
            for (field in listOf("character_id","english_name","library_id")) if (row.has(field)) actor.put(field,row.get(field))
            actor
        }
    }
    fun read(folder: File): JSONObject = File(folder,"character_aliases.json").let {
        if(it.isFile) GeminiStoryFiles.read(it) else JSONObject().put("entries",JSONArray())
    }
    fun save(folder: File, registry: JSONObject) = GeminiStoryFiles.write(File(folder,"character_aliases.json"),registry)
    /**
     * Normalize all registered cast aliases, not a hard-coded list of names.
     * A name must uniquely identify one (Thai name, MASTER) pair across the
     * story and must be present exactly once in the visible scene.
     * Conflicting confirmed aliases are never silently reassigned.
     */
    fun applyRegistered(scene: JSONObject, definitions: List<JSONObject>, confirmed: JSONObject) {
        val people=scene.optJSONArray("characters") ?: return
        val entries=confirmed.optJSONArray("entries") ?: JSONArray()
        val all=mutableListOf<Triple<String,String,String>>()
        for(definition in definitions) {
            val alias=definition.optString("english_name").trim()
            val name=definition.optString("name")
            val master=definition.optString("master")
            if(validAlias(alias) && name.isNotBlank() && master.isNotBlank())
                all.add(Triple(alias,name,master))
            if(validAlias(name) && master.isNotBlank()) all.add(Triple(name,name,master))
            if(name.isNotBlank() && master.isNotBlank()) GenreCharacterNames.legacyAliases(definition.optString("library_id"),alias).forEach { legacy -> all.add(Triple(legacy,name,master)) }
        }
        // Accept explicit library IDs only when the registered identity is unique.
        for (definition in definitions) {
            val name = definition.optString("name")
            val master = definition.optString("master")
            val libraryId = definition.optString("library_id").trim()
            if (Regex("CHAR_[0-9]+").matches(libraryId) && name.isNotBlank() && master.isNotBlank() &&
                definitions.count { it.optString("library_id").equals(libraryId, true) } == 1) {
                all.add(Triple(libraryId, name, master))
            }
        }
        for(i in 0 until entries.length()) {
            val entry=entries.getJSONObject(i)
            val alias=entry.optString("alias").trim()
            if(validAlias(alias))
                if(!entry.has("character_id") || definitions.filter {
                    it.optString("name")==entry.optString("name") &&
                        it.optString("master").equals(entry.optString("master"),true)
                }.singleOrNull()?.let {
                    it.optString("character_id").ifBlank { identityId(it.optString("name"),it.optString("master")) }
                } == entry.optString("character_id"))
                    all.add(Triple(alias,entry.optString("name"),entry.optString("master")))
        }
        // Only accept the short presenter alias when the exact legacy identity is registered.
        // Never infer a person from a fragment such as Khud or Khlong.
        definitions.filter { it.optString("name") == piaName }.singleOrNull()?.let { definition ->
            val master = definition.optString("master")
            if (master.isNotBlank() && !definition.optString("english_name").equals("Piaros", true)) all.add(Triple("Pia", piaName, master))
        }
        // A mode-bound presenter must not inherit the opposite alias from an old registry.
        val scopedLead = definitions.filter { it.optString("name") == piaName }.singleOrNull()
        val scopedAlias = scopedLead?.optString("english_name").orEmpty()
        if (scopedAlias.equals("Pia", true) || scopedAlias.equals("Piaros", true)) {
            val opposite = if (scopedAlias.equals("Pia", true)) "Piaros" else "Pia"
            all.removeAll { (it.first.equals(opposite, true) || (opposite == "Pia" && presenterPhrase.matches(it.first))) && it.second == piaName &&
                it.third.equals(scopedLead?.optString("master"), true) }
        }
        val grouped=all.groupBy { key(it.first) }
        val original=scene.optString("flow_action")
        val lead=definitions.filter { it.optString("name")==piaName }.singleOrNull()
        val visibleLead=lead!=null && lead.optString("master").isNotBlank() &&
            (0 until people.length()).count { i ->
                val actor=people.getJSONObject(i)
                actor.optString("name")==piaName && actor.optString("master").equals(lead.optString("master"),true)
            }==1
        val actionText=placePhrase.replace(original) { it.groupValues[1]+" บ้านคลองขุด" }.let { text ->
            if(visibleLead && !scopedAlias.equals("Piaros", true)) presenterPhrase.replace(text,piaName) else text
        }
        for((alias,rows) in grouped) {
            val identities=rows.map { it.second to it.third.lowercase(Locale.ROOT) }.distinct()
            if(identities.size>1 && Regex("(?<![A-Za-z0-9_-])"+Regex.escape(alias)+"(?![A-Za-z0-9_-])",RegexOption.IGNORE_CASE).containsMatchIn(actionText))
                throw IllegalArgumentException("ชื่ออังกฤษ '$alias' ซ้ำกันระหว่างตัวละคร กรุณาตรวจทะเบียนชื่อและ MASTER ก่อนสร้างซีน")
        }
        val valid=grouped.values.mapNotNull { rows ->
            val identities=rows.map { it.second to it.third.lowercase(Locale.ROOT) }.distinct()
            if(identities.size!=1) null else rows.first()
        }
        var action=actionText
        for((alias,name,master) in valid.sortedByDescending { it.first.length }) {
            val matching=(0 until people.length()).map { people.getJSONObject(it) }.filter {
                it.optString("name")==name && it.optString("master").equals(master,true)
            }
            if(matching.size!=1) continue
            if(definitions.count { it.optString("name")==name && it.optString("master").equals(master,true) }!=1) continue
            val pattern=Regex("(?<![A-Za-z0-9_-])"+Regex.escape(alias)+"(?![A-Za-z0-9_-])",RegexOption.IGNORE_CASE)
            action=pattern.replace(action) { name }
        }
        if(scene.has("flow_action")) scene.put("flow_action",action)
    }
    /** Only normalize when exactly one visible actor matches both the confirmed name and MASTER. */
    fun apply(scene: JSONObject, registry: JSONObject) {
        val people=scene.optJSONArray("characters") ?: return
        val entries=registry.optJSONArray("entries") ?: return
        var action=scene.optString("flow_action")
        for(i in 0 until entries.length()) {
            val item=entries.getJSONObject(i)
            val alias=item.optString("alias")
            if(!validAlias(alias)) continue
            if(item.has("character_id") && item.optString("character_id")!=identityId(item.optString("name"),item.optString("master"))) continue
            val matching=(0 until people.length()).map { people.getJSONObject(it) }.filter {
                it.optString("name")==item.optString("name") &&
                    it.optString("master").equals(item.optString("master"),true)
            }
            if(matching.size!=1) continue
            val pattern=Regex("(?<![A-Za-z0-9_-])"+Regex.escape(alias)+"(?![A-Za-z0-9_-])",RegexOption.IGNORE_CASE)
            action=pattern.replace(action) { matching.single().getString("name") }
        }
        if(scene.has("flow_action")) scene.put("flow_action",action)
    }
}
