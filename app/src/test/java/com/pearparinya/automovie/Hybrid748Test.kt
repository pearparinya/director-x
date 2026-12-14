package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Hybrid748Test {
    private fun draft(animal:String="goat",speech:String="โอ้! แกะ!",reaction:String="PIA holds the melon, smiling"):JSONObject {
        val post=SocialShortVideo.create(16,"ตลกหักมุม",0)
        val input=JSONObject().put("beat1","PIA notices a $animal beside the melon")
            .put("speech1","PIA: $speech")
        post.put("writerInput",input)
        val scenes=post.getJSONArray("scenes")
        scenes.getJSONObject(scenes.length()-1).put("action","PIA holds the melon").put("end_state",reaction)
        return SocialShortVideo.assess(post,emptyList())
    }
    private fun quality(errors:Int,score:Int=95):JSONObject {
        val criteria=JSONObject()
        ShortRecovery.rubric.forEach { (key,value)->criteria.put(key,value.second) }
        return JSONObject().put("criteria",criteria).put("score",score).put("targetMet",true)
            .put("maxActionTokenSimilarity",0.05).put("criticalSemanticErrors",errors)
    }
    private fun candidate(errors:Int,score:Int)=JSONObject().put("structuralValidation","PASS").put("quality",quality(errors,score))
    @Test fun wrongAnimalAddressIsCritical() {
        val q=draft().getJSONObject("quality")
        assertEquals(1,q.getInt("criticalSemanticErrors"))
        assertFalse(q.getBoolean("targetMet"))
        assertTrue(q.getJSONObject("criteria").getInt("dialogue")<10)
        assertEquals("speech1",q.getJSONArray("semanticIssues").getJSONObject(0).getString("field"))
    }
    @Test fun correctAnimalAddress()=assertEquals(0,draft(speech="โอ้! แพะ!").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun reverseMismatch()=assertEquals(1,draft("sheep","แพะ").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun ambiguousSpeciesNotRejected()=assertEquals(0,draft("goat and sheep").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun ordinaryThaiVerbNotAnimalAddress()=assertEquals(0,draft(speech="แกะกล่องก่อน").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun finalFrameReactionCounts()=assertEquals(5,draft().getJSONObject("quality").getJSONObject("criteria").getInt("emotionalImpact"))
    @Test fun missingReactionNotFull()=assertTrue(draft(reaction="PIA holds the melon").getJSONObject("quality").getJSONObject("criteria").getInt("emotionalImpact")<5)
    @Test fun criticalGateOverridesScore()=assertFalse(ShortRecovery.passes(quality(1,100)))
    @Test fun cleanGatePasses()=assertTrue(ShortRecovery.passes(quality(0)))
    @Test fun cleanCandidateBeatsHigherScore()=assertTrue(ShortRecovery.better(candidate(0,85),candidate(1,99)))
    @Test fun regressionCannotReplaceCleanCandidate()=assertFalse(ShortRecovery.better(candidate(1,99),candidate(0,85)))
    @Test fun invalidStructureNeverWins()=assertFalse(ShortRecovery.better(candidate(0,100).put("structuralValidation","FAIL"),candidate(1,85)))
    @Test fun semanticFieldUnlockAtFullScore() {
        val post=SocialShortVideo.create(16,"ตลกหักมุม",0)
        val issue=JSONObject().put("field","speech3").put("code","SPECIES_MISMATCH")
        post.put("quality",quality(1).put("semanticIssues",JSONArray().put(issue)))
        assertTrue("speech3" in ShortRecovery.editable(post))
    }
    @Test fun reportIncludesEvidence() {
        val q=draft().getJSONObject("quality")
        assertTrue(ShortRecovery.report(q).contains("SPECIES_MISMATCH"))
        assertTrue(ShortRecovery.report(q).contains("speech1"))
    }
    @Test fun dogCalledCat()=assertEquals(1,draft("dog","แมว").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun catCalledDog()=assertEquals(1,draft("cat","สุนัข").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun duckCalledChicken()=assertEquals(1,draft("duck","ไก่").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun chickenCalledDuck()=assertEquals(1,draft("chicken","เป็ด").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun cowCalledBuffalo()=assertEquals(1,draft("cow","ควาย").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun buffaloCalledCow()=assertEquals(1,draft("buffalo","วัว").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun correctDog()=assertEquals(0,draft("dog","สุนัข").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun correctCat()=assertEquals(0,draft("cat","แมว").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun correctChicken()=assertEquals(0,draft("chicken","ไก่").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun correctDuck()=assertEquals(0,draft("duck","เป็ด").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun correctBuffalo()=assertEquals(0,draft("buffalo","ควาย").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun correctCow()=assertEquals(0,draft("cow","วัว").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun pluralGoats()=assertEquals(1,draft("goats","แกะ").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun uppercaseGoat()=assertEquals(1,draft("GOAT","แกะ").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun multipleSpecies()=assertEquals(0,draft("duck and chicken","ไก่").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun ordinarySentence()=assertEquals(0,draft("goat","แกะกล่องก่อน").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun noAnimal()=assertEquals(0,draft("chair","แกะ").getJSONObject("quality").getInt("criticalSemanticErrors"))
    @Test fun silence()=assertEquals(0,draft("goat","").getJSONObject("quality").getInt("criticalSemanticErrors"))
    private fun physicalIssue(action:String):Boolean {
        val post=draft(speech="")
        post.getJSONObject("writerInput").put("beat1",action)
        val issues=SocialShortVideo.quality(post,emptyList()).getJSONArray("semanticIssues")
        return (0 until issues.length()).any { issues.getJSONObject(it).getString("code")=="ANIMAL_HAND_ACTION" }
    }
    @Test fun goatHumanHands()=assertEquals(true,physicalIssue("The goat grabs the melon with its hands"))
    @Test fun sheepHumanHands()=assertEquals(true,physicalIssue("A sheep holds the melon in its hands"))
    @Test fun cowHumanHands()=assertEquals(true,physicalIssue("The cow lifts a jar using its hands"))
    @Test fun buffaloHumanHands()=assertEquals(true,physicalIssue("The buffalo carries a basket with its hands"))
    @Test fun chickenHumanHands()=assertEquals(true,physicalIssue("The chicken picks up a melon with its hands"))
    @Test fun duckHumanHands()=assertEquals(true,physicalIssue("The duck holds a cup in its hands"))
    @Test fun dogHumanHands()=assertEquals(true,physicalIssue("The dog grabs a ball with its hands"))
    @Test fun catHumanHands()=assertEquals(true,physicalIssue("The cat carries a cup with its hands"))
    @Test fun goatNudges()=assertEquals(false,physicalIssue("The goat nudges the melon with its head"))
    @Test fun dogMouth()=assertEquals(false,physicalIssue("The dog grabs a ball with its mouth"))
    @Test fun catPaws()=assertEquals(false,physicalIssue("The cat holds a toy with its paws"))
    @Test fun humanHands()=assertEquals(false,physicalIssue("PIA holds a melon with his hands"))
    @Test fun anthropomorphicException()=assertEquals(false,physicalIssue("The anthropomorphic goat holds a melon with its hands"))
    @Test fun magicException()=assertEquals(false,physicalIssue("The magical goat grabs a melon with its hands"))
    @Test fun robotException()=assertEquals(false,physicalIssue("The robot dog holds a melon with its hands"))
    @Test fun costumeException()=assertEquals(false,physicalIssue("A goat costume performer holds a melon with his hands"))
    @Test fun frameEmptyJar()=assertEquals(true,ShortBeatRules.ending("PIA notices the jar","PIA examines the jar","PIA discovers the jar is empty","jar"))
    @Test fun frameEmptyBox()=assertEquals(true,ShortBeatRules.ending("PIA notices the box","PIA checks the box","PIA finds the box is empty","box"))
    @Test fun frameEmptyCup()=assertEquals(true,ShortBeatRules.ending("PIA sees the cup","PIA looks at the cup","PIA discovers the cup is empty","cup"))
    @Test fun frameWrongProp()=assertEquals(false,ShortBeatRules.ending("PIA notices the jar","PIA examines the jar","PIA discovers the box is empty","jar"))
    @Test fun frameMissingSetup()=assertEquals(false,ShortBeatRules.ending("PIA notices the box","PIA examines the jar","PIA discovers the jar is empty","jar"))
    @Test fun frameMissingAction()=assertEquals(false,ShortBeatRules.ending("PIA notices the jar","PIA looks at the shelf","PIA discovers the jar is empty","jar"))
    @Test fun frameNegated()=assertEquals(false,ShortBeatRules.ending("PIA notices the jar","PIA examines the jar","PIA never discovers the jar is empty","jar"))
    @Test fun actionNegated()=assertEquals(false,ShortBeatRules.ending("PIA notices the jar","PIA does not examine the jar","PIA discovers the jar is empty","jar"))
    @Test fun frameNoResult()=assertEquals(false,ShortBeatRules.ending("PIA notices the jar","PIA examines the jar","PIA smiles beside the jar","jar"))
    @Test fun frameNoActor()=assertEquals(false,ShortBeatRules.ending("PIA notices the jar","PIA examines the jar","the jar is empty","jar"))
    @Test fun frameNoHook()=assertEquals(false,ShortBeatRules.ending("PIA stands beside the jar","PIA examines the jar","PIA discovers the jar is empty","jar"))
    @Test fun frameBlankProp()=assertEquals(false,ShortBeatRules.ending("PIA notices the jar","PIA examines the jar","PIA discovers the jar is empty",""))
    @Test fun frameWrongNounBoundary()=assertEquals(false,ShortBeatRules.ending("PIA notices the jar","PIA examines the jars","PIA discovers the jar is empty","jar"))
    @Test fun directPayoffPreserved()=assertEquals(true,ShortBeatRules.ending("PIA notices the key","PIA returns the key","PIA smiles","key"))
}
