package com.pearparinya.automovie

import org.junit.Assert.assertEquals
import org.junit.Test

class SocialResearchSourceSelectionTest {
    @Test fun categoriesDoNotImplyVerse() {
        val prose="https://dltv.ac.th/teachplan/episode/81533"
        for(topic in listOf("ชีวิตและข้อคิด","ความรักและความรู้สึก","งานและการเงิน",
            "ตลกและเสียดสี","กำลังใจและความสำเร็จ","ครอบครัวและสังคม",
            "ธรรมะและปรัชญา","วิถีชีวิตและวันวาน","คำคมธรรมะ","คิดถึงวันวานและวิถีชีวิต")) {
            assertEquals(topic,prose,SocialContentResearch.referenceUrl(topic))
        }
    }
    @Test fun explicitVerseSelectsPoetryReference() {
        val poetry="https://dltv.ac.th/teachplan/episode/94592"
        for(topic in listOf("กลอนสุภาพ","บทกวีความรัก","กลอนธรรมะ","โคลงสี่สุภาพ","กาพย์","คำประพันธ์")) {
            assertEquals(topic,poetry,SocialContentResearch.referenceUrl(topic))
        }
    }
}
