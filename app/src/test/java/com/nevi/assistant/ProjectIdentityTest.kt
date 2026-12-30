package com.nevi.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectIdentityTest {
    @Test
    fun applicationIdentityIsStable() {
        assertEquals("com.nevi.assistant", BuildConfig.APPLICATION_ID.removeSuffix(".debug"))
    }
}
