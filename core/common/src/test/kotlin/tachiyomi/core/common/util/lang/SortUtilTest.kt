package tachiyomi.core.common.util.lang

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.sign

class SortUtilTest {

    @Test
    fun `toCollationKey matches compareToWithCollator ordering`() {
        val titles = listOf(
            "",
            "100 Girlfriends",
            "alpha",
            "Alpha",
            "ALPHA",
            "beta",
            "café",
            "cafe",
            "Zeta",
            "zeta",
        )

        val keys = titles.associateWith { it.toCollationKey() }
        for (a in titles) {
            for (b in titles) {
                keys.getValue(a).compareTo(keys.getValue(b)).sign shouldBe a.compareToWithCollator(b).sign
            }
        }
    }

    @Test
    fun `toCollationKey is thread-safe across concurrent workers`() {
        val titles = (1..200).map { "Manga Title $it" }
        val expected = titles.sortedWith { a, b -> a.compareToWithCollator(b) }
        val pool = Executors.newFixedThreadPool(4)
        try {
            val futures = (1..8).map {
                pool.submit(
                    Callable {
                        val keys = titles.associateWith { it.lowercase().toCollationKey() }
                        titles.sortedWith { a, b -> keys.getValue(a).compareTo(keys.getValue(b)) }
                    },
                )
            }
            futures.forEach { future ->
                future.get() shouldBe expected
            }
        } finally {
            pool.shutdownNow()
        }
    }
}
