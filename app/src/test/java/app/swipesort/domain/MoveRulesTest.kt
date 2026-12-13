package app.swipesort.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveRulesTest {
    @Test
    fun `files in other apps media folders need a copy`() {
        assertTrue(MoveRules.requiresCopy("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"))
        assertTrue(MoveRules.requiresCopy("/android/Media/org.telegram.messenger/"))
        assertFalse(MoveRules.requiresCopy("DCIM/Camera/"))
        assertFalse(MoveRules.requiresCopy("Pictures/WhatsApp/"))
        assertFalse(MoveRules.requiresCopy(null))
    }

    @Test
    fun `error classification`() {
        val msg = "Changing ownership from /storage/emulated/0/Android/media/com.whatsapp/a.jpeg to " +
            "/storage/emulated/0/Pictures/Interesting/a.jpeg not allowed"
        assertTrue(MoveRules.isOwnershipError(msg))
        assertFalse(MoveRules.isNameClash(msg))
        assertTrue(MoveRules.isNameClash("Failed to rename: File already exists"))
        assertFalse(MoveRules.isNameClash(null))
    }
}
