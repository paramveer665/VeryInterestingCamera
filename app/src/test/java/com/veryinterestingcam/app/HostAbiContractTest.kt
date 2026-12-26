package com.veryinterestingcam.app

import com.veryinterestingcam.host.HostAbi
import org.junit.Assert.assertEquals
import org.junit.Test

class HostAbiContractTest {

    @Test
    fun hostAbiContract_matchesExpectedShellVersionAndEntryClass() {
        assertEquals(1, HostAbi.SHELL_ABI_VERSION)
        assertEquals("com.veryinterestingcam.app.PayloadEntryPointImpl", HostAbi.PAYLOAD_ENTRY_CLASS)
    }
}
