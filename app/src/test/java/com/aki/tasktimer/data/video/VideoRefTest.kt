package com.aki.tasktimer.data.video

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoRefTest {

    @Test
    fun `ムービーに保存した動画は content の参照と見分ける`() {
        assertTrue(isContentRef("content://media/external/video/media/123"))
    }

    @Test
    fun `以前の絶対パスは content の参照ではない`() {
        assertFalse(isContentRef("/data/user/0/com.aki.tasktimer/files/videos/session_1_2.mp4"))
    }

    @Test
    fun `空文字は content の参照ではない`() {
        assertFalse(isContentRef(""))
    }
}
