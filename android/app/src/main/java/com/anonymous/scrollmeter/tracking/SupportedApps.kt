package com.anonymous.scrollmeter.tracking

import android.content.pm.PackageManager

data class SupportedApp(val name: String, val packages: Set<String>) {
    fun installed(pm: PackageManager): Set<String> = packages.filterTo(mutableSetOf()) { id ->
        try {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(id, 0).enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}

val supportedApps = listOf(
    SupportedApp("Instagram", setOf("com.instagram.android")),
    SupportedApp("YouTube", setOf("com.google.android.youtube")),
    SupportedApp("TikTok", setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")),
    SupportedApp("Facebook", setOf("com.facebook.katana")),
)
val supportedPackages = supportedApps.flatMap { it.packages }.toSet()
fun appName(id: String) = supportedApps.firstOrNull { id in it.packages }?.name ?: id

private val genericPagers = setOf("ViewPager", "ViewPager2")
private val verticalPagers = setOf("VerticalViewPager", "VerticalPager")
private val instagramPagers = setOf("ClipsViewPager", "ReelsViewPager", "ReelsPager")
private val youtubePagers = setOf("ShortsViewPager", "ShortsPager", "ReelViewPager", "ReelPlayerViewPager")
private val shortsScreens = setOf("ReelWatchActivity", "ShortsActivity")

internal fun isShortsPager(id: String, pane: String?, container: String, maxX: Int): Boolean {
    if (id != "com.google.android.youtube" || maxX > 0) return false
    val name = container.substringAfterLast('.').substringAfterLast('$')
    return name in youtubePagers || name in verticalPagers ||
        (pane?.substringAfterLast('.') in shortsScreens && (name in genericPagers || name == "RecyclerView"))
}
private val facebookPagers = setOf("ReelsViewPager", "ReelsPager")

fun isPager(packageId: String, className: String, maxX: Int, maxY: Int): Boolean {
    if (packageId !in supportedPackages || maxX > 0) return false
    val name = className.substringAfterLast('.').substringAfterLast('$')
    if (name in verticalPagers) return true
    if (name in genericPagers) return maxY > 0
    return when (packageId) {
        "com.instagram.android" -> name in instagramPagers
        "com.google.android.youtube" -> name in youtubePagers
        "com.facebook.katana" -> name in facebookPagers
        else -> false
    }
}
