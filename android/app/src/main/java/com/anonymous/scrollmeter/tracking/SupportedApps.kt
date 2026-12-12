package com.anonymous.scrollmeter.tracking

import android.content.pm.PackageManager

data class SupportedApp(val name: String, val packageId: String) {
    @Suppress("DEPRECATION")
    fun installed(pm: PackageManager): Boolean = try {
        pm.getApplicationInfo(packageId, 0).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}

const val INSTAGRAM = "com.instagram.android"
const val YOUTUBE = "com.google.android.youtube"
const val FACEBOOK = "com.facebook.katana"
const val FACEBOOK_LITE = "com.facebook.lite"

val supportedApps = listOf(
    SupportedApp("Instagram", INSTAGRAM),
    SupportedApp("YouTube", YOUTUBE),
    SupportedApp("Facebook", FACEBOOK),
    SupportedApp("Facebook Lite", FACEBOOK_LITE),
)
private val appsByPackage = supportedApps.associateBy { it.packageId }
val supportedPackages = appsByPackage.keys
fun appName(id: String) = appsByPackage[id]?.name ?: id

private val genericPagers = setOf("ViewPager", "ViewPager2")
private val verticalPagers = setOf("VerticalViewPager", "VerticalPager")
private val reelsPagers = setOf("ClipsViewPager", "ReelsViewPager", "ReelsPager")
private val facebookPagers = reelsPagers + setOf("ReelViewPager", "ReelPlayerViewPager")
private val youtubePagers = setOf("ShortsViewPager", "ShortsPager", "ReelViewPager", "ReelPlayerViewPager")
private val shortsScreens = setOf("ReelWatchActivity", "ShortsActivity")

internal fun isPager(packageId: String, className: String, maxX: Int, maxY: Int, pane: String? = null): Boolean {
    if (packageId !in supportedPackages || maxX > 0) return false
    val name = className.substringAfterLast('.').substringAfterLast('$')
    if (name in verticalPagers) return true
    if (packageId == YOUTUBE && pane?.substringAfterLast('.') in shortsScreens &&
        (name in genericPagers || name == "RecyclerView")) return true
    if (name in genericPagers) return maxY > 0
    return when (packageId) {
        INSTAGRAM -> name in reelsPagers
        FACEBOOK, FACEBOOK_LITE -> name in facebookPagers
        YOUTUBE -> name in youtubePagers
        else -> false
    }
}
