package mihon.feature.migration.list.search

import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// KMK -->
class BaseSmartSearchEngineTest {

    @Test
    fun `identical and empty strings return 1_0`() {
        normalizedLevenshteinSimilarity("", "") shouldBe 1.0
        normalizedLevenshteinSimilarity("One Piece", "One Piece") shouldBe 1.0
    }

    @Test
    fun `empty vs non-empty returns 0_0`() {
        normalizedLevenshteinSimilarity("", "Naruto") shouldBe 0.0
        normalizedLevenshteinSimilarity("Naruto", "") shouldBe 0.0
    }

    @Test
    fun `computes exact normalized Levenshtein similarity symmetrically`() {
        // "kitten" -> "sitting" has distance 3, maxLen 7 => 1 - 3/7 = 4/7
        normalizedLevenshteinSimilarity("kitten", "sitting") shouldBe (4.0 / 7.0).plusOrMinus(1e-9)
        normalizedLevenshteinSimilarity("sitting", "kitten") shouldBe (4.0 / 7.0).plusOrMinus(1e-9)

        // Single character substitution in 5-char word => 1 - 1/5 = 0.8
        normalizedLevenshteinSimilarity("manga", "mange") shouldBe 0.8.plusOrMinus(1e-9)
    }

    @Test
    fun `handles unicode and CJK titles`() {
        // 1 diff out of 4 chars => 0.75
        normalizedLevenshteinSimilarity("ワンピース", "ワンピーズ") shouldBe 0.8.plusOrMinus(1e-9)
    }
}
// KMK <--
