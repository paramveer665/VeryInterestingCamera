package com.veryinterestingcam.app.hotswap

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilentPackageInstallerPolicyTest {

    @Test
    fun isSilentSelfUpdateSupported_requiresApi31OrHigher() {
        assertFalse(SilentPackageInstaller.isSilentSelfUpdateSupported(sdkInt = 26))
        assertFalse(SilentPackageInstaller.isSilentSelfUpdateSupported(sdkInt = 29))
        assertFalse(SilentPackageInstaller.isSilentSelfUpdateSupported(sdkInt = 30))
        assertTrue(SilentPackageInstaller.isSilentSelfUpdateSupported(sdkInt = 31))
        assertTrue(SilentPackageInstaller.isSilentSelfUpdateSupported(sdkInt = 34))
        assertTrue(SilentPackageInstaller.isSilentSelfUpdateSupported(sdkInt = 35))
        assertTrue(SilentPackageInstaller.isSilentSelfUpdateSupported(sdkInt = 37))
    }
}
