package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test
import com.pearparinya.automovie.stand.StandChannel

class UnifiedPowerRegistryTest {
    @Test fun allProfilesHaveRegisteredUniqueImplements() {
        val humans = UnifiedPowerRegistry.humans
        val stands = UnifiedPowerRegistry.stands
        assertEquals(25, humans.size)
        assertEquals(16, stands.size)
        val weapons = humans.map { it.weapon } + stands.map { it.weapon }
        assertTrue(weapons.all { !it.isNullOrBlank() })
        assertEquals(41, weapons.toSet().size)
        humans.forEach { assertTrue(UnifiedPowerRegistry.permitsWeapon(it.id, requireNotNull(it.weapon))) }
        stands.forEach { assertTrue(UnifiedPowerRegistry.permitsWeapon(it.id, requireNotNull(it.weapon))) }
        assertFalse(UnifiedPowerRegistry.permitsWeapon("CHAR_130", "Lightning spear"))
        assertFalse(UnifiedPowerRegistry.permitsWeapon("unknown", "Shadow blade"))
    }
    @Test fun weaponRegistryDoesNotTransferStandOwnership() {
        val assignments = mapOf("ST-013" to "PIEROS", "ST-001" to "CHAR_103")
        assertTrue(UnifiedPowerRegistry.permitsStand(StandChannel.PIA, "PIEROS", "ST-013", assignments))
        assertFalse(UnifiedPowerRegistry.permitsStand(StandChannel.PIA, "CHAR_103", "ST-013", assignments))
        assertFalse(UnifiedPowerRegistry.permitsStand(StandChannel.PIA, "PIEROS", "ST-001", assignments))
    }
}
