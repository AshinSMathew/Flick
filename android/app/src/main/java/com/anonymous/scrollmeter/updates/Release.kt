package com.anonymous.scrollmeter.updates

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal const val MAX_SIZE = 256L * 1024 * 1024

internal fun checkDue(now: Long, lastSuccess: Long, lastAttempt: Long) =
    now - lastSuccess !in 0L until 86_400_000L && now - lastAttempt !in 0L until 900_000L

internal data class Release(
    val code: Long, val name: String, val url: URI, val hash: String,
    val notes: String, val size: Long?,
) {
    fun newerThan(installed: Long) = code > installed
}

internal fun parseRelease(text: String): Release = JsonReader(text.reader()).use { reader ->
    val fields = mutableMapOf<String, String>()
    reader.beginObject()
    while (reader.hasNext()) {
        val key = reader.nextName()
        require(key !in fields)
        val type = when (key) {
            "versionCode", "fileSizeBytes" -> JsonToken.NUMBER
            "versionName", "apkUrl", "sha256", "changelog" -> JsonToken.STRING
            else -> error("Unexpected field")
        }
        require(reader.peek() == type)
        fields[key] = reader.nextString()
    }
    reader.endObject()
    require(reader.peek() == JsonToken.END_DOCUMENT)
    val url = URI(fields.getValue("apkUrl"))
    require(url.toString().matches(Regex(
        """https://github\.com/AshinSMathew/ScrollMeter/releases/download/[a-zA-Z0-9_-][a-zA-Z0-9._-]*/[a-zA-Z0-9_-][a-zA-Z0-9._-]*\.apk"""
    )))
    Release(
        fields.getValue("versionCode").toLong().also { require(it in 1..2100000000L) },
        fields.getValue("versionName").also { require(it.matches(Regex("[A-Za-z0-9._+-]{1,64}"))) },
        url,
        fields.getValue("sha256").lowercase().also { require(it.matches(Regex("[a-f0-9]{64}"))) },
        fields.getValue("changelog").also { require(it.isNotBlank() && it.length <= 4000) },
        fields["fileSizeBytes"]?.toLong()?.also { require(it in 1..MAX_SIZE) },
    )
}

private const val RELEASES = "https://github.com/AshinSMathew/ScrollMeter/releases"
private val metadataAsset = Regex("$RELEASES/download/v[0-9]+[.][0-9]+[.][0-9]+/update[.]json")

internal fun allowedRedirect(from: URI, to: URI, asset: Boolean): Boolean = when {
    asset -> trustedRedirect(to)
    from.toString() == "$RELEASES/latest/download/update.json" ->
        metadataAsset.matches(to.toString()) || trustedRedirect(to)
    metadataAsset.matches(from.toString()) || trustedRedirect(from) -> trustedRedirect(to)
    else -> false
}

internal fun trustedRedirect(uri: URI) = uri.scheme == "https" &&
    uri.rawAuthority in setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com") &&
    uri.fragment == null && uri.rawPath.matches(
        Regex("/github-production-release-asset(?:-[a-z0-9]+)?/[0-9]+/[a-zA-Z0-9_-]+")
    )

internal fun <T> fetch(uri: URI, asset: Boolean, read: (InputStream, Long?) -> T): T {
    var target = uri
    repeat(4) {
        require(target.scheme == "https")
        val http = target.toURL().openConnection() as HttpsURLConnection
        try {
            http.instanceFollowRedirects = false
            http.connectTimeout = 10000
            http.readTimeout = 20000
            http.useCaches = false
            http.setRequestProperty("Accept-Encoding", "identity")
            http.setRequestProperty("User-Agent", "ScrollMeter-Updater")
            when (http.responseCode) {
                200 -> return http.inputStream.use { read(it, http.contentLengthLong.takeIf { n -> n >= 0 }) }
                301, 302, 303, 307, 308 -> {
                    val next = target.resolve(http.getHeaderField("Location"))
                    require(allowedRedirect(target, next, asset))
                    target = next
                }
                else -> error("Request failed")
            }
        } finally {
            http.disconnect()
        }
    }
    error("Too many redirects")
}

internal class InvalidApk : Exception()

internal fun transfer(
    input: InputStream, output: OutputStream, total: Long?, limit: Long,
    progress: (Long) -> Unit = {},
) {
    if (total != null && total !in 1..limit) throw InvalidApk()
    val buffer = ByteArray(65536)
    var count = 0L
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        count += n
        if (count > (total ?: limit)) throw InvalidApk()
        output.write(buffer, 0, n)
        progress(count)
    }
    if (count == 0L || total != null && count != total) throw InvalidApk()
}

internal data class Identity(val id: String, val code: Long, val name: String, val signers: Set<String>)

internal fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
    .digest(bytes).joinToString("") { "%02x".format(it) }

internal fun verify(release: Release, installed: Identity, apk: Identity, hash: String) {
    if (hash != release.hash || apk.id != installed.id || apk.code != release.code ||
        apk.name != release.name || !release.newerThan(installed.code) ||
        installed.signers.isEmpty() || apk.signers != installed.signers
    ) throw InvalidApk()
}
