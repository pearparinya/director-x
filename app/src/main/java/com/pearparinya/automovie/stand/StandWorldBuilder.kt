package com.pearparinya.automovie.stand

/** Plot-specific locations; continuous action remains in one physical location. */
object StandWorldBuilder {
    fun location(type: StandStoryType): String = when(type) {
        StandStoryType.ORIGIN -> "สถานีรถไฟร้างริมเมือง"
        StandStoryType.RIVALRY -> "ลานประลองบนดาดฟ้าเมือง"
        StandStoryType.INVESTIGATION -> "ตรอกตลาดเก่าและโกดังหลักฐาน"
        StandStoryType.RESCUE -> "ลานสถานีขนส่งที่ต้องอพยพ"
        StandStoryType.TOURNAMENT -> "สนามประลองหินกลางแจ้ง"
        StandStoryType.ALLIANCE -> "หอประชุมเก่าริมแม่น้ำ"
        StandStoryType.BETRAYAL -> "ลานคฤหาสน์ร้าง"
        StandStoryType.TRAINING -> "ลานฝึกบนภูเขา"
        StandStoryType.SUPERNATURAL_MYSTERY -> "ซากวิหารโบราณกลางป่า"
        StandStoryType.FINAL_CONFLICT -> "ป้อมปราการเหนือหน้าผา"
    }
}
