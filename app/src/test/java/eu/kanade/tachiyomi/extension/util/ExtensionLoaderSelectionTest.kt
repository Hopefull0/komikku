package eu.kanade.tachiyomi.extension.util

import android.content.pm.PackageInfo
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

// KMK -->
class ExtensionLoaderSelectionTest {

    private fun pkg(name: String, versionCode: Int): PackageInfo = mockk<PackageInfo>(relaxed = true).apply {
        packageName = name
        @Suppress("DEPRECATION")
        this.versionCode = versionCode
        every { longVersionCode } returns versionCode.toLong()
    }

    @Test
    fun `deduplicates shared and private extensions keeping higher version and preferring shared on tie`() {
        val shared = listOf(
            ExtensionLoader.ExtensionInfo(pkg("ext.shared.only", 10), isShared = true),
            ExtensionLoader.ExtensionInfo(pkg("ext.tie", 20), isShared = true),
            ExtensionLoader.ExtensionInfo(pkg("ext.private.newer", 5), isShared = true),
        )
        val privateByName = linkedMapOf(
            "ext.tie" to ExtensionLoader.ExtensionInfo(pkg("ext.tie", 20), isShared = false),
            "ext.private.newer" to ExtensionLoader.ExtensionInfo(pkg("ext.private.newer", 8), isShared = false),
            "ext.private.only" to ExtensionLoader.ExtensionInfo(pkg("ext.private.only", 3), isShared = false),
        )

        val selected = ExtensionLoader.selectExtensionPackages(shared, privateByName)

        selected shouldHaveSize 4
        selected.associate { it.packageInfo.packageName to it.isShared } shouldBe mapOf(
            "ext.shared.only" to true,
            "ext.tie" to true,
            "ext.private.newer" to false,
            "ext.private.only" to false,
        )
    }
}
// KMK <--
