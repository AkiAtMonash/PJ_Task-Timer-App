package com.aki.tasktimer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardPackRulesTest {

    @Test
    fun `1 回で足すパックの数は 3`() {
        assertEquals(3, PACKS_PER_REWARD)
    }

    @Test
    fun `前のセッションがあればもらえる`() {
        assertTrue(earnsPack(hadRunningSession = true))
    }

    @Test
    fun `前のセッションがなければもらえない`() {
        assertFalse(earnsPack(hadRunningSession = false))
    }
}
