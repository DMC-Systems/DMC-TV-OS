package de.dmc.tvos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesTest {
    @Test fun mainProfileAlwaysExists() {
        assertEquals(listOf("1"), Profiles.parse(null)); assertEquals(listOf("1"), Profiles.parse(""))
        assertEquals(listOf("1", "3"), Profiles.parse("3,1,3,,x")); assertEquals(Profiles.MAX, Profiles.parse("1,2,3,4,5,6,7,8").size)
    }
    @Test fun idsAreReusedUpToTheLimit() {
        assertEquals("2", Profiles.nextId(listOf("1"))); assertEquals("2", Profiles.nextId(listOf("1", "3")))
        assertNull(Profiles.nextId((1..Profiles.MAX).map(Int::toString)))
    }
    @Test fun asksOnlyAfterEnoughStandby() {
        assertTrue(Profiles.due(0, 1)); assertFalse(Profiles.due(5, 299_999)); assertTrue(Profiles.due(5, 300_000)); assertFalse(Profiles.due(Profiles.BOOT_ONLY, Long.MAX_VALUE))
    }
}
