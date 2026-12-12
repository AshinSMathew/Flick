package com.anonymous.scrollmeter.updates

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

@Suppress("DEPRECATION")
internal fun Context.identity(file: File? = null): Identity {
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES
    val info: PackageInfo = if (file == null) packageManager.getPackageInfo(packageName, flags)
        else packageManager.getPackageArchiveInfo(file.absolutePath, flags) ?: throw InvalidApk()
    val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
    return Identity(info.packageName,
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong(),
        info.versionName.orEmpty(), signatures.orEmpty().map { digest(it.toByteArray()) }.toSet())
}

internal fun Context.validate(file: File, release: Release, installed: Identity) {
    try {
        val size = file.length()
        if (size !in 1..MAX_SIZE || size != (release.size ?: size)) throw InvalidApk()
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                sha.update(buffer, 0, count)
            }
        }
        val hash = sha.digest().joinToString("") { "%02x".format(it) }
        if (hash != release.hash) throw InvalidApk()
        verify(release, installed, identity(file), hash)
    } catch (_: Exception) {
        file.delete()
        throw InvalidApk()
    }
}
