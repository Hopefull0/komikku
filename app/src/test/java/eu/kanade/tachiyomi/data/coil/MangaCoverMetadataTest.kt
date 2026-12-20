package eu.kanade.tachiyomi.data.coil

import eu.kanade.tachiyomi.data.coil.MangaCoverMetadata.needsColorUpdate
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaCover

class MangaCoverMetadataTest {

    @Test
    fun `non-favorite manga needs vibrant color once, if wanted or forced`() {
        val noColor = cover(favorite = false)
        needsColorUpdate(noColor, onlyDominantColor = false) shouldBe true
        needsColorUpdate(noColor, onlyDominantColor = true) shouldBe false
        needsColorUpdate(noColor, onlyDominantColor = true, force = true) shouldBe true

        val withVibrant = cover(favorite = false, vibrant = true)
        needsColorUpdate(withVibrant, onlyDominantColor = false) shouldBe false
        needsColorUpdate(withVibrant, onlyDominantColor = false, force = true) shouldBe false
    }

    @Test
    fun `favorite manga needs only dominant color once, even if forced`() {
        needsColorUpdate(cover(favorite = true), onlyDominantColor = true) shouldBe true
        needsColorUpdate(cover(favorite = true, vibrant = true), onlyDominantColor = true) shouldBe true

        val withDominant = cover(favorite = true, dominant = true)
        needsColorUpdate(withDominant, onlyDominantColor = true) shouldBe false
        needsColorUpdate(withDominant, onlyDominantColor = true, force = true) shouldBe false
    }

    @Test
    fun `favorite manga needs both colors until it has them, or if forced`() {
        needsColorUpdate(cover(favorite = true, vibrant = true), onlyDominantColor = false) shouldBe true
        needsColorUpdate(cover(favorite = true, dominant = true), onlyDominantColor = false) shouldBe true

        val withBoth = cover(favorite = true, dominant = true, vibrant = true)
        needsColorUpdate(withBoth, onlyDominantColor = false) shouldBe false
        needsColorUpdate(withBoth, onlyDominantColor = false, force = true) shouldBe true
    }

    @Test
    fun `load parses valid ratio and color entries, ignores malformed rows, and preserves existing entries`() {
        val ratioId1 = 9_001L
        val ratioId2 = 9_002L
        val colorId1 = 9_003L
        val colorId2 = 9_004L
        val colorId3 = 9_005L
        try {
            MangaCover.coverRatioMap[ratioId2] = 0.99f
            MangaCover.dominantCoverColorMap[colorId3] = 111 to 222

            MangaCoverMetadata.load(
                ratios = setOf(
                    "$ratioId1|0.75",
                    "$ratioId2|0.50",
                    "malformed",
                    "|0.75",
                    "$ratioId1|",
                    "bad|0.75",
                    "9009|notfloat",
                ),
                colors = setOf(
                    "$colorId1|-16777216|-1",
                    "$colorId2|12345",
                    "$colorId3|999|888",
                    "malformed",
                    "9010|bad|1",
                    "9011|",
                ),
            )

            MangaCover.coverRatioMap[ratioId1] shouldBe 0.75f
            MangaCover.coverRatioMap[ratioId2] shouldBe 0.99f
            MangaCover.dominantCoverColorMap[colorId1] shouldBe (-16777216 to -1)
            MangaCover.dominantCoverColorMap[colorId2] shouldBe (12345 to 0)
            MangaCover.dominantCoverColorMap[colorId3] shouldBe (111 to 222)
        } finally {
            MangaCover.coverRatioMap.remove(ratioId1)
            MangaCover.coverRatioMap.remove(ratioId2)
            MangaCover.dominantCoverColorMap.remove(colorId1)
            MangaCover.dominantCoverColorMap.remove(colorId2)
            MangaCover.dominantCoverColorMap.remove(colorId3)
        }
    }

    // Mocked so that neither MangaCover's constructor (which needs Injekt) nor its shared color maps are touched
    private fun cover(favorite: Boolean, dominant: Boolean = false, vibrant: Boolean = false) = mockk<MangaCover> {
        every { isMangaFavorite } returns favorite
        every { dominantCoverColors } returns (1 to 2).takeIf { dominant }
        every { vibrantCoverColor } returns 3.takeIf { vibrant }
    }
}
