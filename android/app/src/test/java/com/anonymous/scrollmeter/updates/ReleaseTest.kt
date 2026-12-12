package com.anonymous.scrollmeter.updates

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI

class ReleaseTest {
    private val hash = digest("abc".toByteArray())
    private val json = """{"versionCode":4,"versionName":"1.0","changelog":"Changes",
        "apkUrl":"https://github.com/AshinSMathew/ScrollMeter/releases/download/v4/test.apk",
        "sha256":"$hash","fileSizeBytes":3}"""
    private val release = parseRelease(json)
    private val installed = Identity("app", 3, "9", setOf("key"))
    private val apk = installed.copy(code = 4, name = "1.0")

    @Test fun throttlesAutomaticChecks() {
        val now = 200_000_000L
        assertTrue(checkDue(now, 0, 0))
        assertFalse(checkDue(now, now - 86_399_999, 0))
        assertTrue(checkDue(now, now - 86_400_000, 0))
        assertFalse(checkDue(now, 0, now - 500))
        assertTrue(checkDue(now, now + 100, now + 100))
    }

    @Test fun comparesCodesOnly() {
        assertTrue(release.newerThan(3))
        assertFalse(release.newerThan(4))
        assertFalse(release.newerThan(5))
        assertNull(parseRelease(json.replace(",\"fileSizeBytes\":3", "")).size)
    }

    @Test fun rejectsMalformedMetadata() {
        for (bad in listOf("{}", json.dropLast(1), json + "{}", json.replace(hash, "bad"),
            json.replace("\"sha256\":\"$hash\",", ""), json.replace(":4", ":0"),
            json.replace(":4", ":\"4\""), json.replace(":3", ":-1"),
            json.replace(":4", ":4,\"versionCode\":5"), json.replace("https:", "http:"),
            json.replace("github.com", "github.com.evil.org"), json.replace("v4", ".."),
            json.replace("AshinSMathew", "other"), json.replace(".apk", ".apk?evil"))) {
            assertThrows(Exception::class.java) { parseRelease(bad) }
        }
    }

    @Test fun latestMetadataFollowsOnlyThisRepositoryAndGitHubAssets() {
        val base = "https://github.com/AshinSMathew/ScrollMeter/releases"
        val latest = URI("$base/latest/download/update.json")
        val tagged = URI("$base/download/v1.0.0/update.json")
        val asset = URI("https://release-assets.githubusercontent.com/github-production-release-asset/123/a-b?sig=x")
        assertTrue(allowedRedirect(latest, tagged, false))
        assertTrue(allowedRedirect(tagged, asset, false))
        assertFalse(allowedRedirect(latest, URI(tagged.toString().replace("ScrollMeter", "Other")), false))
        assertFalse(allowedRedirect(latest, URI("$base/download/v1.0.0/other.json"), false))
        assertFalse(allowedRedirect(tagged, URI("https://example.org/update.json"), false))
        assertFalse(allowedRedirect(latest, tagged, true))
    }

    @Test fun restrictsRedirects() {
        val url = "https://release-assets.githubusercontent.com/github-production-release-asset/123/a-b?sig=x"
        assertTrue(trustedRedirect(URI(url)))
        assertFalse(trustedRedirect(URI(url.replace("/123/", "/../"))))
        assertFalse(trustedRedirect(URI(url.replace("https", "http"))))
        assertFalse(trustedRedirect(URI(url.replace(".com", ".com@evil.org"))))
        assertFalse(trustedRedirect(URI(url.replace(".com", ".com:123"))))
    }

    @Test fun enforcesDownloadBounds() {
        val output = ByteArrayOutputStream()
        transfer("abc".byteInputStream(), output, null, 3)
        assertEquals("abc", output.toString())
        for (length in listOf(0L, 1L, 4L, 10L)) {
            assertThrows(InvalidApk::class.java) { transfer("abc".byteInputStream(), output, length, 5) }
        }
        assertThrows(InvalidApk::class.java) { transfer("abc".byteInputStream(), output, null, 2) }
        assertThrows(IOException::class.java) {
            transfer(object : InputStream() { override fun read(): Int = throw IOException() }, output, null, 4)
        }
    }

    @Test fun cancellationStopsCopying() {
        val output = ByteArrayOutputStream()
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            transfer(ByteArray(100000).inputStream(), output, null, MAX_SIZE) {
                throw java.util.concurrent.CancellationException()
            }
        }
        assertTrue(output.size() < 100000)
    }

    @Test fun checksIdentityAndDigest() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash)
        verify(release, installed, apk, hash)
        for (bad in listOf(apk.copy(id = "other"), apk.copy(name = "2"), apk.copy(code = 2),
            apk.copy(code = 3), apk.copy(code = 5), apk.copy(signers = setOf("other")), apk.copy(signers = emptySet()))) {
            assertThrows(InvalidApk::class.java) { verify(release, installed, bad, hash) }
        }
        assertThrows(InvalidApk::class.java) { verify(release, apk, apk, hash) }
        assertThrows(InvalidApk::class.java) { verify(release, installed, apk, "bad") }
    }
}
