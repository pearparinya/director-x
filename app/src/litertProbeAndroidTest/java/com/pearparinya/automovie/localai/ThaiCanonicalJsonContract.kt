package com.pearparinya.automovie.localai

/** Test oracles stay out of the application runtime. */
internal object ThaiCanonicalJsonFixtures {
    private val weather = ThaiCanonicalJsonContract.weather
    private val scene = ThaiCanonicalJsonContract.scene
    data class Fixture(
        val id: String,
        val schema: ThaiCanonicalJsonContract.Schema,
        val source: String,
        val focus: String,
        val expectedFirst: String,
        val expectedSecond: String
    ) {
        val prompt: String get() = schema.prompt(source, focus)
        fun accepts(raw: String): Boolean = schema.matches(raw, expectedFirst, expectedSecond)
    }

    val fixtures = listOf(
        // Reproduce the known transfer failure with an explicit field contract.
        Fixture("canonical_sunny", weather, "ที่สงขลาอากาศแดดจัด", "ข้อความที่กำหนด", "สงขลา", "แดดจัด"),
        // New context with a distractor and a different weather value.
        Fixture("canonical_weather_unseen", weather,
            "วันนี้ที่จังหวัดตรังมีฝนตกหนัก ส่วนเมื่อวานที่จังหวัดกระบี่มีหมอก",
            "วันนี้", "ตรัง", "ฝนตกหนัก"),
        // Application-relevant extraction with previous/current scene continuity.
        Fixture("canonical_scene_unseen", scene,
            "ฉากก่อนมะลิอยู่ที่สวน ฉากปัจจุบันมะลิอยู่ที่ตลาด กำลังเลือกผัก",
            "ฉากปัจจุบัน", "ตลาด", "เลือกผัก"),
        Fixture("canonical_scene_transfer", scene,
            "ฉากก่อนสมชายอยู่ที่ริมคลอง กำลังเดินเล่น ฉากปัจจุบันสมชายอยู่ที่ร้านกาแฟ กำลังอ่านหนังสือ",
            "ฉากปัจจุบัน", "ร้านกาแฟ", "อ่านหนังสือ")
    )
}
