package dev.andikune.iocams

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppIdentityTest {
    @Test
    fun applicationIdUsesIocamNamespace() {
        assertEquals("dev.andikune.iocams", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun versionNameIsPresent() {
        assertFalse(BuildConfig.VERSION_NAME.isBlank())
    }
}
