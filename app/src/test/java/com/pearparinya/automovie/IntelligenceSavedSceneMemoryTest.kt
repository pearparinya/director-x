package com.pearparinya.automovie

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IntelligenceSavedSceneMemoryTest {
    private fun batch(file: File, vararg numbers: Int) {
        file.writeText(JSONObject().put("scenes",JSONArray(numbers.map {
            JSONObject().put("scene",it).put("action","scene $it")
        })).toString())
    }
    @Test fun onlyEarlierAcceptedBatchesInCurrentJob() {
        val folder = java.nio.file.Files.createTempDirectory("memory").toFile()
        try {
            batch(File(folder,"EP01_01.json"),1,2)
            batch(File(folder,"EP02_01.json"),1)
            batch(File(folder,"EP02_02.json.pending.json"),2)
            batch(File(folder,"EP02_03.json"),3)
            batch(File(folder,"EP03_01.json"),1)
            File(folder,"EP01_03.json").writeText("corrupt")
            assertEquals(listOf(1,2),IntelligenceSavedSceneMemory.read(folder,2,3).map { it.episode })
        } finally { folder.deleteRecursively() }
    }
    @Test fun inFlightAndLegacyBackupFilesRemainUntouched() {
        val folder = java.nio.file.Files.createTempDirectory("memory").toFile()
        try {
            val first=File(folder,"EP01_01.json")
            val second=File(folder,"EP01_02.json")
            batch(first,1)
            batch(second,2)
            val pending=File(first.path+".new").apply { writeText("pending") }
            val backup=File(second.path+".bak").apply { writeText("backup") }
            assertTrue(IntelligenceSavedSceneMemory.read(folder,1,3).isEmpty())
            assertEquals("pending",pending.readText())
            assertEquals("backup",backup.readText())
            assertTrue(first.isFile && second.isFile)
            pending.delete()
            backup.delete()
            assertEquals(2,IntelligenceSavedSceneMemory.read(folder,1,3).size)
        } finally { folder.deleteRecursively() }
    }
    @Test fun overlapAndWrongNumberAreNotAccepted() {
        val folder = java.nio.file.Files.createTempDirectory("memory").toFile()
        try {
            batch(File(folder,"EP01_01.json"),1,2)
            batch(File(folder,"EP01_02.json"),2)
            batch(File(folder,"EP01_03.json"),4)
            assertTrue(IntelligenceSavedSceneMemory.read(folder,1,5).isEmpty())
        } finally { folder.deleteRecursively() }
    }
    @Test fun corroborationCannotUseUnreplayedOrChangedRows() {
        val folder = java.nio.file.Files.createTempDirectory("memory").toFile()
        try {
            batch(File(folder,"EP01_01.json"),1,2)
            val current = JSONArray().put(JSONObject().put("scene",1).put("action","scene 1"))
                .put(JSONObject().put("scene",2).put("action","corrected"))
            assertEquals(1,IntelligenceSavedSceneMemory.corroborated(folder,JSONArray(),current,1,3))
        } finally { folder.deleteRecursively() }
    }
    @Test fun verifiesIdentityWardrobeTimeAndOrderedDialogue() {
        val folder=java.nio.file.Files.createTempDirectory("memory").toFile()
        try {
            val saved=JSONObject().put("scene",1).put("action","standing").put("story_time","morning")
                .put("characters",JSONArray().put(JSONObject().put("name","กวิน").put("master","A.png").put("outfit","blue")))
                .put("dialogue_turns",JSONArray().put(JSONObject().put("speaker","กวิน").put("text","hello")))
            File(folder,"EP01_01.json").writeText(JSONObject().put("scenes",JSONArray().put(saved)).toString())
            fun count(row:JSONObject)=IntelligenceSavedSceneMemory.corroborated(folder,JSONArray(),JSONArray().put(row),1,2)
            fun copy()=JSONObject(saved.toString())
            assertEquals(1,count(copy().put("derived_metadata",true)))
            assertEquals(0,count(copy().put("story_time","night")))
            val wrongMaster=copy()
            wrongMaster.getJSONArray("characters").getJSONObject(0).put("master","B.png")
            assertEquals(0,count(wrongMaster))
            val wrongOutfit=copy()
            wrongOutfit.getJSONArray("characters").getJSONObject(0).put("outfit","red")
            assertEquals(0,count(wrongOutfit))
            val wrongDialogue=copy()
            wrongDialogue.getJSONArray("dialogue_turns").getJSONObject(0).put("text","changed")
            assertEquals(0,count(wrongDialogue))
            assertEquals(0,IntelligenceSavedSceneMemory.corroborated(folder,JSONArray(),JSONArray().put(saved).put(saved),1,2))
        } finally { folder.deleteRecursively() }
    }
}
