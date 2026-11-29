package com.pearparinya.automovie

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CharacterAliasRegistryTest {
    private fun scene(name: String="ปิ่นมณี",master: String="P_MASTER.png") =
        JSONObject().put("characters",JSONArray().put(JSONObject().put("name",name).put("master",master)))
            .put("flow_action","Pinmanee holds a letter. Pinmanee2 watches.")
            .put("dialogue","Pinmanee ไม่เปลี่ยนบทพูด")
    @Test fun confirmedAliasAppliesOnlyToMatchingIdentityAndWholeToken() {
        val registry=JSONObject()
        CharacterAliasRegistry.add(registry,"Pinmanee","ปิ่นมณี","P_MASTER.png")
        val good=scene(); CharacterAliasRegistry.apply(good,registry)
        assertEquals("ปิ่นมณี holds a letter. Pinmanee2 watches.",good.getString("flow_action"))
        assertEquals("Pinmanee ไม่เปลี่ยนบทพูด",good.getString("dialogue"))
        val other=scene(master="OTHER_MASTER.png"); CharacterAliasRegistry.apply(other,registry)
        assertTrue(other.getString("flow_action").startsWith("Pinmanee"))
    }
    @Test fun confirmedAliasUsesPersistedIdAcrossScenes() {
        val registry=JSONObject()
        val defs=listOf(JSONObject().put("name","ปิ่นมณี").put("master","P_MASTER.png").put("character_id","persisted-owner"))
        CharacterAliasRegistry.add(registry,"Kin","ปิ่นมณี","P_MASTER.png","persisted-owner")
        repeat(3) {
            val row=scene().put("flow_action","Kin holds a letter.")
            CharacterAliasRegistry.applyRegistered(row,defs,registry)
            assertEquals("ปิ่นมณี holds a letter.",row.getString("flow_action"))
            assertEquals("Pinmanee ไม่เปลี่ยนบทพูด",row.getString("dialogue"))
        }
        val wrong=scene().put("flow_action","Kin holds a letter.")
        CharacterAliasRegistry.applyRegistered(wrong,listOf(JSONObject(defs.single().toString()).put("character_id","other")),registry)
        assertEquals("Kin holds a letter.",wrong.getString("flow_action"))
    }
    @Test fun conflictingAliasDoesNotOverwriteFirstIdentity() {
        val registry=JSONObject()
        CharacterAliasRegistry.add(registry,"Pinmanee","ปิ่นมณี","P_MASTER.png")
        assertTrue(runCatching { CharacterAliasRegistry.add(registry,"pinmanee","อื่น","OTHER_MASTER.png") }.isFailure)
        assertEquals(1,registry.getJSONArray("entries").length())
    }
    @Test fun registeredAliasesWorkForManyCharactersAndPreserveDialogue() {
        val defs=listOf(
            JSONObject().put("name","ภูวดล").put("master","A_MASTER.png").put("english_name","Phuwadol"),
            JSONObject().put("name","ปิ่นมณี").put("master","B_MASTER.png").put("english_name","Pinmanee"),
            JSONObject().put("name","นที").put("master","C_MASTER.png").put("english_name","Natee"))
        val people=JSONArray().put(JSONObject().put("name","ภูวดล").put("master","A_MASTER.png"))
            .put(JSONObject().put("name","ปิ่นมณี").put("master","B_MASTER.png"))
            .put(JSONObject().put("name","นที").put("master","C_MASTER.png"))
        val scene=JSONObject().put("characters",people)
            .put("flow_action","Phuwadol walks. Pinmanee looks. Natee stands. Pinmanee2 watches.")
            .put("dialogue","Phuwadol พูด")
        CharacterAliasRegistry.applyRegistered(scene,defs,JSONObject())
        assertEquals("ภูวดล walks. ปิ่นมณี looks. นที stands. Pinmanee2 watches.",scene.getString("flow_action"))
        assertEquals("Phuwadol พูด",scene.getString("dialogue"))
    }
    @Test fun registeredAliasCollisionIsNotSilentlyAssigned() {
        val defs=listOf(
            JSONObject().put("name","นที").put("master","A_MASTER.png").put("english_name","Nati"),
            JSONObject().put("name","ภาคิน").put("master","B_MASTER.png").put("english_name","NATI"))
        val scene=JSONObject().put("characters",JSONArray()
            .put(JSONObject().put("name","นที").put("master","A_MASTER.png"))
            .put(JSONObject().put("name","ภาคิน").put("master","B_MASTER.png")))
            .put("flow_action","Nati stands")
        assertTrue(runCatching { CharacterAliasRegistry.applyRegistered(scene,defs,JSONObject()) }.isFailure)
        assertEquals("Nati stands",scene.getString("flow_action"))
    }
    @Test fun confirmedAliasCannotOverrideDifferentRegisteredActor() {
        val defs=listOf(
            JSONObject().put("name","นที").put("master","A_MASTER.png").put("english_name","Nati"),
            JSONObject().put("name","ภาคิน").put("master","B_MASTER.png").put("english_name","Pakin"))
        val confirmed=JSONObject()
        CharacterAliasRegistry.add(confirmed,"Nati","ภาคิน","B_MASTER.png")
        val scene=JSONObject().put("characters",JSONArray()
            .put(JSONObject().put("name","นที").put("master","A_MASTER.png"))
            .put(JSONObject().put("name","ภาคิน").put("master","B_MASTER.png")))
            .put("flow_action","Nati stands. Pakin looks.")
        assertTrue(runCatching { CharacterAliasRegistry.applyRegistered(scene,defs,confirmed) }.isFailure)
        assertEquals("Nati stands. Pakin looks.",scene.getString("flow_action"))
    }
    @Test fun aliasWithWrongMasterIsNotRewritten() {
        val defs=listOf(JSONObject().put("name","นที").put("master","A_MASTER.png").put("english_name","Natee"))
        val scene=JSONObject().put("characters",JSONArray()
            .put(JSONObject().put("name","นที").put("master","B_MASTER.png")))
            .put("flow_action","Natee stands")
        CharacterAliasRegistry.applyRegistered(scene,defs,JSONObject())
        assertEquals("Natee stands",scene.getString("flow_action"))
    }
    @Test fun allSixteenStandLibraryIdsResolveWithoutChangingSceneData() {
        val defs=(170..185).map { id ->
            JSONObject().put("library_id","CHAR_$id").put("name","สแตนด์$id").put("master","ST_${id}_MASTER.png")
        }
        for (definition in defs) {
            val actor=JSONObject(definition.toString())
            val row=JSONObject().put("scene",3).put("characters",JSONArray().put(actor))
                .put("dialogue","บทเดิม").put("flow_action",definition.getString("library_id")+" stands.")
            val before=row.getJSONArray("characters").toString()
            repeat(2) { CharacterAliasRegistry.applyRegistered(row,defs,JSONObject()) }
            assertEquals(definition.getString("name")+" stands.",row.getString("flow_action"))
            assertEquals(before,row.getJSONArray("characters").toString())
            assertEquals("บทเดิม",row.getString("dialogue"))
            assertEquals(3,row.getInt("scene"))
        }
    }
    @Test fun duplicateLibraryIdAndWrongMasterAreNotGuessed() {
        val a=JSONObject().put("library_id","CHAR_170").put("name","หนึ่ง").put("master","A_MASTER.png")
        val b=JSONObject().put("library_id","CHAR_170").put("name","สอง").put("master","B_MASTER.png")
        val row=JSONObject().put("characters",JSONArray().put(JSONObject(a.toString())))
            .put("flow_action","CHAR_170 stands.")
        CharacterAliasRegistry.applyRegistered(row,listOf(a,b),JSONObject())
        assertEquals("CHAR_170 stands.",row.getString("flow_action"))
        row.getJSONArray("characters").getJSONObject(0).put("master","WRONG_MASTER.png")
        CharacterAliasRegistry.applyRegistered(row,listOf(a),JSONObject())
        assertEquals("CHAR_170 stands.",row.getString("flow_action"))
    }
    @Test fun presenterModeRejectsOppositeLegacyAliasAndPreservesIdentity() {
        val name = "นายเปีย บ้านคลองขุด"
        val master = "SUPPORT_12345678_MASTER.png"
        for (alias in listOf("Pia", "Piaros")) {
            val opposite = if (alias == "Pia") "Piaros" else "Pia"
            val definition = JSONObject().put("name", name).put("master", master)
                .put("english_name", alias).put("library_id", "CHAR_169")
                .put("character_id", CharacterAliasRegistry.identityId(name, master))
            val confirmed = JSONObject()
            CharacterAliasRegistry.add(confirmed, opposite, name, master)
            val row = JSONObject().put("scene", 7)
                .put("characters", JSONArray().put(JSONObject(definition.toString())))
                .put("dialogue", "บทเดิม").put("flow_action", "$alias stands. $opposite watches. Khud waits.")
            val before = row.getJSONArray("characters").toString()
            repeat(2) { CharacterAliasRegistry.applyRegistered(row, listOf(definition), confirmed) }
            assertEquals("$name stands. $opposite watches. Khud waits.", row.getString("flow_action"))
            assertEquals(before, row.getJSONArray("characters").toString())
            assertEquals("บทเดิม", row.getString("dialogue"))
            assertEquals(7, row.getInt("scene"))
        }
    }
    @Test fun standDoesNotResolveFullNormalPresenterAlias() {
        val name = "นายเปีย บ้านคลองขุด"
        val master = "P_MASTER.png"
        val definition = JSONObject().put("name", name).put("master", master).put("english_name", "Piaros")
        val confirmed = JSONObject()
        CharacterAliasRegistry.add(confirmed, "Nai Pia Ban Khlong Khud", name, master)
        val row = JSONObject().put("characters", JSONArray().put(JSONObject(definition.toString())))
            .put("flow_action", "Nai Pia Ban Khlong Khud stands. Piaros waits.")
        CharacterAliasRegistry.applyRegistered(row, listOf(definition), confirmed)
        assertEquals("Nai Pia Ban Khlong Khud stands. $name waits.", row.getString("flow_action"))
    }
    @Test fun persistedRegistryPreservesIdentityAndRejectsOwnerChanges() {
        val actor = JSONObject().put("name", "หนึ่ง").put("master", "A_MASTER.png")
            .put("library_id", "CHAR_170").put("english_name", "One")
        val legacy = FlowCast.storyRegistry(listOf(actor))
        val id = legacy.getJSONObject(0).getString("character_id")
        actor.put("english_name", "NewAlias")
        val migrated = FlowCast.storyRegistry(listOf(actor), legacy)
        assertEquals(id, migrated.getJSONObject(0).getString("character_id"))
        assertEquals("NewAlias", migrated.getJSONObject(0).getString("english_name"))
        assertEquals(migrated.toString(), FlowCast.storyRegistry(listOf(actor), migrated).toString())
        val wrong = JSONObject(actor.toString()).put("master", "B_MASTER.png")
        assertTrue(runCatching { FlowCast.storyRegistry(listOf(wrong), legacy) }.isFailure)
        assertTrue(runCatching { FlowCast.storyRegistry(listOf(actor, actor), legacy) }.isFailure)
    }
    @Test fun migrationRetainsMissingMetadataAndRejectsCaseInsensitiveDuplicateOwners() {
        val actor = JSONObject().put("name", "หนึ่ง").put("master", "A_MASTER.png")
        val legacy = JSONArray().put(JSONObject(actor.toString()).put("character_id", "legacy-id")
            .put("library_id", "CHAR_170").put("english_name", "One").put("role", "lead"))
        val migrated = FlowCast.storyRegistry(listOf(actor), legacy)
        assertEquals("legacy-id", migrated.getJSONObject(0).getString("character_id"))
        assertEquals("CHAR_170", migrated.getJSONObject(0).getString("library_id"))
        assertEquals("One", migrated.getJSONObject(0).getString("english_name"))
        assertEquals("lead", migrated.getJSONObject(0).getString("role"))
        assertEquals(migrated.toString(), FlowCast.storyRegistry(listOf(actor), migrated).toString())
        val other = JSONObject().put("name", "สอง").put("master", "B_MASTER.png").put("library_id", "char_170")
        assertTrue(runCatching { FlowCast.storyRegistry(listOf(actor, other), legacy) }.isFailure)
    }
    @Test fun confirmedLegacyAliasUsesPersistedIdentityAndRejectsWrongOwner() {
        val definition = JSONObject().put("name", "ปิ่นมณี").put("master", "P_MASTER.png")
            .put("character_id", "legacy-id")
        val entry = JSONObject(definition.toString()).put("alias", "Pinmanee")
        val registry = JSONObject().put("entries", JSONArray().put(entry))
        val row = scene()
        CharacterAliasRegistry.applyRegistered(row, listOf(definition), registry)
        assertEquals("ปิ่นมณี holds a letter. Pinmanee2 watches.", row.getString("flow_action"))
        assertEquals("Pinmanee ไม่เปลี่ยนบทพูด", row.getString("dialogue"))
        entry.put("character_id", "wrong-id")
        val wrong = scene()
        CharacterAliasRegistry.applyRegistered(wrong, listOf(definition), registry)
        assertEquals("Pinmanee holds a letter. Pinmanee2 watches.", wrong.getString("flow_action"))
    }
}
