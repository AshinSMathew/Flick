package `in`.ashinsabu.flick.ui

import `in`.ashinsabu.flick.BuildConfig
import org.junit.Assert.*
import org.junit.Test

class NavigationBannerTest {
    private fun eligible(
        tab: Int = 0,
        setupComplete: Boolean = true,
        disclosureResolved: Boolean = true,
        dashboardReady: Boolean = true,
        editingLimit: Boolean = false,
    ) = navigationBannerEligible(tab, setupComplete, disclosureResolved, dashboardReady, editingLimit)

    @Test
    fun bannerIsAvailableOnAllNavigationTabs() {
        for (tab in 0..4) assertTrue(eligible(tab = tab))
        assertFalse(eligible(tab = -1))
        assertFalse(eligible(tab = 5))
    }

    @Test
    fun bannerIsHiddenDuringSetupLoadingAndPermissionRequests() {
        assertFalse(eligible(setupComplete = false))
        assertFalse(eligible(disclosureResolved = false))
        assertFalse(eligible(tab = 4, disclosureResolved = false))
        assertFalse(eligible(dashboardReady = false))
        assertFalse(eligible(editingLimit = true))
    }

    @Test
    fun onlyDebugUsesTheTestBanner() {
        val testBanner = "ca-app-pub-3940256099942544/9214589741"
        assertEquals(BuildConfig.DEBUG, BuildConfig.BANNER_AD_UNIT_ID == testBanner)
    }
}
