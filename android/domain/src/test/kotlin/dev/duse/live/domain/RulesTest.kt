package dev.duse.live.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    @Test
    fun 이메일_형식만_본다() {
        assertTrue(AccountRules.isValidEmail("a@b.co"))
        listOf("", "a", "@b.co", "a@b", "a@.co", "a@b.", "a b@c.co", "a@b@c.co", "x".repeat(250) + "@b.co")
            .forEach { assertFalse(it, AccountRules.isValidEmail(it)) }
    }

    @Test
    fun 닉네임_글자_수는_이모지도_하나로_센다() = assertEquals(2, "가😀".codePointLength())

    @Test
    fun 업로드_형식과_크기() {
        assertNull(UploadRules.problem("a.MP4", UploadRules.MAX_FILE_BYTES))
        assertNotNull(UploadRules.problem("a.mp4", UploadRules.MAX_FILE_BYTES + 1))
        assertNotNull(UploadRules.problem("a.txt", 1))
        assertNotNull(UploadRules.problem("mp4", 1))
    }

    @Test
    fun 세로_영상의_화질도_짧은_변으로_부른다() = assertEquals("720p", VideoQuality(720, 1280, 1).label)
}
