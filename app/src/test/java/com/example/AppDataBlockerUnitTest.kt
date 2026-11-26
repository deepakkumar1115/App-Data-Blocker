package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDataBlockerUnitTest {

    @Test
    fun testEssentialSystemPackagesClassification() {
        assertTrue(SettingsManager.isEssentialSystemPackage("android"))
        assertTrue(SettingsManager.isEssentialSystemPackage("com.android.systemui"))
        assertTrue(SettingsManager.isEssentialSystemPackage("com.google.android.gms"))
        assertTrue(SettingsManager.isEssentialSystemPackage("com.android.vending"))
        assertTrue(SettingsManager.isEssentialSystemPackage("com.google.android.networkstack"))
        assertTrue(SettingsManager.isEssentialSystemPackage("com.android.providers.settings"))

        // Regular 3rd party apps or non-essential apps
        assertFalse(SettingsManager.isEssentialSystemPackage("com.example.game"))
        assertFalse(SettingsManager.isEssentialSystemPackage("com.social.network"))
        assertFalse(SettingsManager.isEssentialSystemPackage("org.mozilla.firefox"))
    }

    @Test
    fun testFormatTrafficSpeed() {
        assertEquals("0 B/s", formatTrafficSpeed(0L))
        assertEquals("512 B/s", formatTrafficSpeed(512L))
        assertEquals("1 KB/s", formatTrafficSpeed(1024L))
        assertEquals("500 KB/s", formatTrafficSpeed(500 * 1024L))
        assertEquals("1.0 MB/s", formatTrafficSpeed(1024 * 1024L))
        assertEquals("5.5 MB/s", formatTrafficSpeed((5.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun testExemptionQuotaEnforcement() {
        val exemptSet = mutableSetOf<String>()
        val maxQuota = SettingsManager.MAX_EXEMPT_APPS
        assertEquals(25, maxQuota)

        for (i in 1..maxQuota) {
            val canAdd = exemptSet.size < maxQuota
            assertTrue("Should allow adding up to $maxQuota apps", canAdd)
            exemptSet.add("com.example.app$i")
        }
        assertEquals(25, exemptSet.size)

        // Adding 26th
        val canAdd26 = exemptSet.size < maxQuota
        assertFalse("Cannot exceed quota of 25 apps", canAdd26)

        // After removing one
        exemptSet.remove("com.example.app1")
        assertEquals(24, exemptSet.size)
        val canAddAfterRemoval = exemptSet.size < maxQuota
        assertTrue("Can add after removal", canAddAfterRemoval)
        exemptSet.add("com.example.app26")
        assertEquals(25, exemptSet.size)
    }

    @Test
    fun testBlockLogicRules() {
        // When VPN is OFF, nothing is blocked even if shields are armed
        assertFalse(
            "No app should show BLOCKED when VPN is inactive",
            MainViewModel.evaluateBlocked(
                pkgName = "com.test.app",
                isSystem = false,
                uid = 10050,
                isExempted = false,
                vpnActive = false,
                sysShield = true,
                instShield = true
            )
        )

        // App exempted: never blocked
        assertFalse(
            "Exempted app must never be blocked",
            MainViewModel.evaluateBlocked(
                pkgName = "com.test.app",
                isSystem = false,
                uid = 10050,
                isExempted = true,
                vpnActive = true,
                sysShield = true,
                instShield = true
            )
        )

        // User installed app with installed shield enabled
        assertTrue(
            "Installed app must be blocked when VPN and installed shield are active",
            MainViewModel.evaluateBlocked(
                pkgName = "com.test.app",
                isSystem = false,
                uid = 10050,
                isExempted = false,
                vpnActive = true,
                sysShield = false,
                instShield = true
            )
        )

        // Core system app must bypass system shield
        assertFalse(
            "Core system package must bypass firewall",
            MainViewModel.evaluateBlocked(
                pkgName = "com.android.systemui",
                isSystem = true,
                uid = 10001,
                isExempted = false,
                vpnActive = true,
                sysShield = true,
                instShield = true
            )
        )

        // Non-core system app with system shield enabled
        assertTrue(
            "Non-essential system app must be blocked by system shield",
            MainViewModel.evaluateBlocked(
                pkgName = "com.vendor.bloatware",
                isSystem = true,
                uid = 10050,
                isExempted = false,
                vpnActive = true,
                sysShield = true,
                instShield = false
            )
        )
    }

    @Test
    fun testPruneUninstalledExemptions() {
        val exempt = setOf("com.whatsapp", "com.removed.app", "com.browser")
        val installed = setOf("com.whatsapp", "com.browser", "com.other")

        val pruned = MainViewModel.pruneUninstalledExemptions(exempt, installed)
        assertEquals(setOf("com.whatsapp", "com.browser"), pruned)

        // Never wipe exemptions if installed package query returned empty
        assertEquals(exempt, MainViewModel.pruneUninstalledExemptions(exempt, emptySet()))
    }
}
