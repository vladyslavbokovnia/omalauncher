package dev.omalauncher.net

import dev.omalauncher.LauncherUpdates.Companion.compareVersions
import dev.omalauncher.LauncherUpdates.Companion.latestRelease
import dev.omalauncher.LauncherUpdates.Companion.newerRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseTest {
    private fun release(
        tag: String,
        draft: Boolean = false,
        prerelease: Boolean = false,
    ) = """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"html_url":"https://github.com/x/releases/tag/$tag"}"""

    private fun releases(vararg r: String) = r.joinToString(",", "[", "]")

    @Test fun findsTheNewestNewerRelease() {
        val json = releases(release("v1.4.0"), release("v1.6.0"), release("v1.5.0"))
        assertEquals("1.6.0" to "https://github.com/x/releases/tag/v1.6.0", newerRelease(json, "1.4.0"))
    }

    @Test fun nothingWhenUpToDateOrAhead() {
        val json = releases(release("v1.4.0"), release("v1.3.0"))
        assertNull(newerRelease(json, "1.4.0"))
        assertNull(newerRelease(json, "1.5.0"))
    }

    @Test fun skipsDraftsPrereleasesAndOtherTags() {
        val json = releases(release("v2.0.0", draft = true), release("v1.9.0", prerelease = true), release("mesa-zink-26.2.4"), release("omaracle-v1.0.0"), release("v1.4.0"))
        assertNull(newerRelease(json, "1.4.0"))
    }

    @Test fun comparesVersionPartsAsNumbers() {
        assertTrue(compareVersions("1.10.0", "1.9.2") > 0)
        assertTrue(compareVersions("0.20.0", "1.0.0") < 0)
        assertEquals(0, compareVersions("1.4", "1.4.0"))
    }

    @Test fun parsesLatestReleaseApkAssetMetadata() {
        val digest = "a".repeat(64)
        val json =
            """[{"tag_name":"v1.8.0","draft":false,"prerelease":false,"html_url":"https://github.com/x/releases/tag/v1.8.0","assets":[{"name":"source.zip","browser_download_url":"https://github.com/x/source.zip","size":12},{"name":"omalauncher-1.8.0.apk","browser_download_url":"https://github.com/x/releases/download/v1.8.0/omalauncher-1.8.0.apk","size":1234,"digest":"sha256:$digest"}]}]"""

        val release = latestRelease(json)

        assertEquals("1.8.0", release?.version)
        assertEquals("https://github.com/x/releases/tag/v1.8.0", release?.pageUrl)
        assertEquals("https://github.com/x/releases/download/v1.8.0/omalauncher-1.8.0.apk", release?.apkUrl)
        assertEquals(1234L, release?.apkSize)
        assertEquals(digest, release?.apkSha256)
    }

    @Test fun ignoresNonMatchingApkAssets() {
        val json =
            """[{"tag_name":"v1.8.0","draft":false,"prerelease":false,"html_url":"https://github.com/x/releases/tag/v1.8.0","assets":[{"name":"omalauncher-1.7.0.apk","browser_download_url":"https://github.com/x/old.apk","size":1234},{"name":"omalauncher-1.8.0.apk","browser_download_url":"https://example.com/app.apk","size":1234}]}]"""

        assertEquals("1.8.0", latestRelease(json)?.version)
        assertNull(latestRelease(json)?.apkUrl)
    }
}
