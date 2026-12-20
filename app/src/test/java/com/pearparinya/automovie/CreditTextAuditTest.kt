package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class CreditTextAuditTest {
    @Test fun exactDuplicateWrongAndMissing() {
        val pia=SocialPostContract.brandCredit
        val present=CreditTextAudit.Status.PRESENT
        val conflict=CreditTextAudit.Status.CONFLICT
        assertEquals(present,CreditTextAudit.assess("นายเปีย\nบ้านคลองขุด",pia))
        assertEquals(conflict,CreditTextAudit.assess("$pia\n$pia",pia))
        assertEquals(conflict,CreditTextAudit.assess("ร้อยฉาก",pia))
        assertEquals(conflict,CreditTextAudit.assess("นายเปีย บ้านคลองขุดด",pia))
        assertEquals(conflict,CreditTextAudit.assess("กนายเปีย บ้านคลองขุด",pia))
        assertEquals(conflict,CreditTextAudit.assess("ชื่อ $pia เพิ่มเติม",pia))
        assertEquals(present,CreditTextAudit.assess("ข้อความหลัก\n$pia",pia))
        assertEquals(conflict,CreditTextAudit.assess("ร้อยฉากก","ร้อยฉาก"))
        assertEquals(CreditTextAudit.Status.NOT_FOUND,CreditTextAudit.assess("วันนี้อากาศดี",pia))
        assertEquals(present,CreditTextAudit.assess("My Channel","My Channel"))
        assertEquals(CreditTextAudit.Status.UNREADABLE,CreditTextAudit.assess("","日本語"))
    }
    @Test fun mixedFramesCannotBeTreatedAsMissing() {
        val s=CreditTextAudit.Status.NOT_FOUND
        assertEquals(s,CreditTextAudit.combine(listOf(s,s,s)))
        assertEquals(CreditTextAudit.Status.CONFLICT,CreditTextAudit.combine(listOf(s,CreditTextAudit.Status.PRESENT)))
        assertEquals(CreditTextAudit.Status.UNREADABLE,CreditTextAudit.combine(listOf(s,CreditTextAudit.Status.UNREADABLE)))
    }
}
