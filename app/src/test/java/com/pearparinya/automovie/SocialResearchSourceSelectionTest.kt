package com.pearparinya.automovie

import org.junit.Assert.assertEquals
import org.junit.Test

class SocialResearchSourceSelectionTest {
    @Test fun categoriesDoNotImplyVerse() {
        for(topic in listOf("ชีวิตและข้อคิด","ความรักและความรู้สึก","งานและการเงิน",
            "ตลกและเสียดสี","กำลังใจและความสำเร็จ","ครอบครัวและสังคม",
            "ธรรมะและปรัชญา","คำคมธรรมะ")) {
            assertEquals(topic,"",SocialContentResearch.referenceUrl(topic))
        }
    }
    @Test fun narrativeTopicsSelectVerifiedWritingReference() {
        val narrative="https://dltv.ac.th/teachplan/episode/83161"
        for(topic in listOf("เรื่องสั้นกินใจ","เล่าเรื่อง","เรื่องเล่าวิถีชีวิต")) {
            assertEquals(topic,narrative,SocialContentResearch.referenceUrl(topic))
        }
        for(topic in listOf("วิถีชีวิตและวันวาน","คิดถึงวันวานและวิถีชีวิต","ชีวิตและชุมชน")) assertEquals(topic,"",SocialContentResearch.referenceUrl(topic))
        assertEquals("https://dltv.ac.th/teachplan/episode/94592",SocialContentResearch.referenceUrl("กลอนวันวาน"))
    }
    @Test fun distinctVerseFormsSelectOnlyMatchingReferences() {
        assertEquals("https://dltv.ac.th/teachplan/episode/64441",SocialContentResearch.referenceUrl("โคลงสี่สุภาพ"))
        for(topic in listOf("กาพย์ยานี 11","กาพย์ยานี๑๑")) {
            assertEquals(topic,"https://dltv.ac.th/teachplan/episode/108040",SocialContentResearch.referenceUrl(topic))
        }
        for(topic in listOf("กาพย์","กาพย์ฉบัง","โคลงสองสุภาพ","อินทรวิเชียรฉันท์","ร่ายสุภาพ")) {
            assertEquals(topic,"",SocialContentResearch.referenceUrl(topic))
        }
    }
    @Test fun explicitVerseSelectsPoetryReference() {
        val poetry="https://dltv.ac.th/teachplan/episode/94592"
        for(topic in listOf("กลอนสุภาพ","บทกวีความรัก","กลอนธรรมะ","คำประพันธ์")) {
            assertEquals(topic,poetry,SocialContentResearch.referenceUrl(topic))
        }
    }
    @Test fun ambiguousFormsDoNotGuessAReference() {
        for(topic in listOf("กลอนหรือโคลงสี่สุภาพ","โคลงสี่สุภาพและกาพย์ยานี 11",
            "กาพย์ยานี 111","บทความเกี่ยวกับกลอน","โคลงสี่สุภาพกับกาพย์ฉบัง")) {
            assertEquals(topic,"",SocialContentResearch.referenceUrl(topic))
        }
    }
    @Test fun negatedFormsDoNotOverridePositiveIntent() {
        val prose="https://dltv.ac.th/teachplan/episode/81533"
        val narrative="https://dltv.ac.th/teachplan/episode/83161"
        assertEquals(prose,SocialContentResearch.referenceUrl("เขียนบทความ ไม่เอากลอน"))
        assertEquals(narrative,SocialContentResearch.referenceUrl("เล่าเรื่อง ไม่ต้องแต่งโคลงสี่สุภาพ"))
        assertEquals("https://dltv.ac.th/teachplan/episode/108040",
            SocialContentResearch.referenceUrl("กาพย์ยานี １１ ไม่ใช้กลอน"))
    }
}
