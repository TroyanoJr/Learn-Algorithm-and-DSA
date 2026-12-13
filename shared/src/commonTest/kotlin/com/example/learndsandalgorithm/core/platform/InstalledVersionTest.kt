package com.example.learndsandalgorithm.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InstalledVersionTest {
    @Test fun formatsInstalledNameAndLongCode() {
        assertEquals("1.2 (4)", formatInstalledVersion("1.2", 4L))
        assertEquals("preview (4294967297)", formatInstalledVersion("preview", 4294967297L))
        assertNull(formatInstalledVersion(null, 4L))
    }
}
