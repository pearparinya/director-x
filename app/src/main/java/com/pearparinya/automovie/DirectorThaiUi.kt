package com.pearparinya.automovie

/** Presentation only: preserve the original diagnostic and never guess the cause or data state. */
internal object DirectorThaiUi {
    private val genericRequirement = Regex("(?:^|: )Failed requirement\\.?$", RegexOption.IGNORE_CASE)

    fun explainNotice(message: String): String {
        if (!genericRequirement.containsMatchIn(message.trim())) return message
        return "ดำเนินการไม่สำเร็จ: ไม่ผ่านเงื่อนไขการตรวจสอบ แต่ระบบยังไม่ระบุสาเหตุที่แน่ชัด\n" +
            "กรุณาตรวจข้อมูลและสถานะที่เกี่ยวข้องก่อนลองอีกครั้ง หากยังพบปัญหาให้แจ้งรายละเอียดแก่ผู้พัฒนา\n" +
            "ยังยืนยันไม่ได้ว่าข้อมูลเดิมได้รับผลกระทบหรือไม่\nรายละเอียด: " + message
    }
}
