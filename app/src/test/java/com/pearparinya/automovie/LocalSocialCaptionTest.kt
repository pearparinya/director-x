package com.pearparinya.automovie
import org.junit.Test
import org.junit.Assert.*
class LocalSocialCaptionTest {
    @Test fun everyStandardCategoryHasExactly100DistinctPostsAndNoSilentReuse() {
        val all=mutableSetOf<String>()
        SocialPostContract.categories.take(10).forEach { topic ->
            val history=mutableListOf<org.json.JSONObject>()
            val count=LocalSocialCaption.count(topic)
            assertEquals(100,count)
            repeat(count) {
                val post=LocalSocialCaption.generate(topic,history)
                assertTrue(post.getString("caption").length <= 320)
                assertTrue(post.getString("quote").length <= 120)
                assertFalse(post.getString("caption").contains("#"))
                val key=java.text.Normalizer.normalize(post.getString("quote"),java.text.Normalizer.Form.NFC).replace(Regex("[\\p{P}\\p{Z}\\s]+"),"").lowercase()
                assertTrue("Duplicate across categories: $key",all.add(key))
                history.add(post)
            }
            assertEquals(count,history.map { it.getString("quote") }.distinct().size)
            assertTrue(runCatching { LocalSocialCaption.generate(topic,history) }.isFailure)
        }
        assertEquals(1000,all.size)
    }
    @Test fun customTopicDoesNotSilentlySwitchMode() {
        assertTrue(runCatching { LocalSocialCaption.generate("หัวข้อเฉพาะ",emptyList()) }.isFailure)
    }
}
