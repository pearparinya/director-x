package com.pearparinya.automovie
import org.junit.Test
import org.junit.Assert.*
class LocalSocialCaptionTest {
    @Test fun everyStandardCategoryHasSixDistinctPostsAndNoSilentReuse() {
        SocialPostContract.categories.take(10).forEach { topic ->
            val history=mutableListOf<org.json.JSONObject>()
            repeat(6) {
                val post=LocalSocialCaption.generate(topic,history)
                assertTrue(post.getString("caption").length <= 320)
                assertTrue(post.getString("quote").length <= 120)
                assertFalse(post.getString("caption").contains("#"))
                history.add(post)
            }
            assertEquals(6,history.map { it.getString("quote") }.distinct().size)
            assertTrue(runCatching { LocalSocialCaption.generate(topic,history) }.isFailure)
        }
    }
    @Test fun customTopicDoesNotSilentlySwitchMode() {
        assertTrue(runCatching { LocalSocialCaption.generate("หัวข้อเฉพาะ",emptyList()) }.isFailure)
    }
}
