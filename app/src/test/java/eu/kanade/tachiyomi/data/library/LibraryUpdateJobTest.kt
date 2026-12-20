package eu.kanade.tachiyomi.data.library

import eu.kanade.tachiyomi.network.HttpException
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class LibraryUpdateJobTest {

    @Test
    fun `isManualUpdate distinguishes manual updates from scheduled auto updates`() {
        LibraryUpdateJob.isManualUpdate(setOf(LibraryUpdateJob.WORK_NAME_MANUAL)) shouldBe true
        LibraryUpdateJob.isManualUpdate(setOf(LibraryUpdateJob.WORK_NAME_AUTO)) shouldBe false
        LibraryUpdateJob.isManualUpdate(emptySet()) shouldBe false
    }

    @Test
    fun `manual global update is detected only for manual jobs with no category, group, or target manga filter`() {
        LibraryUpdateJob.isManualGlobalUpdate(
            tags = setOf(LibraryUpdateJob.WORK_NAME_MANUAL),
            categoryId = -1L,
            groupExtra = null,
            targetMangaIds = null,
        ) shouldBe true

        // Scheduled background auto-update is not a manual global update
        LibraryUpdateJob.isManualGlobalUpdate(
            tags = setOf(LibraryUpdateJob.WORK_NAME_AUTO),
            categoryId = -1L,
            groupExtra = null,
            targetMangaIds = null,
        ) shouldBe false

        // Default category (id = 0) or custom category update is scoped to that category
        LibraryUpdateJob.isManualGlobalUpdate(
            tags = setOf(LibraryUpdateJob.WORK_NAME_MANUAL),
            categoryId = 0L,
            groupExtra = null,
            targetMangaIds = null,
        ) shouldBe false
        LibraryUpdateJob.isManualGlobalUpdate(
            tags = setOf(LibraryUpdateJob.WORK_NAME_MANUAL),
            categoryId = 42L,
            groupExtra = null,
            targetMangaIds = null,
        ) shouldBe false

        // Group tab update (source / status / track status) is scoped to that group
        LibraryUpdateJob.isManualGlobalUpdate(
            tags = setOf(LibraryUpdateJob.WORK_NAME_MANUAL),
            categoryId = -1L,
            groupExtra = "1",
            targetMangaIds = null,
        ) shouldBe false

        // Targeted selection update is scoped to selected manga IDs
        LibraryUpdateJob.isManualGlobalUpdate(
            tags = setOf(LibraryUpdateJob.WORK_NAME_MANUAL),
            categoryId = -1L,
            groupExtra = null,
            targetMangaIds = setOf(1L, 2L),
        ) shouldBe false
    }

    @Test
    fun `isRateLimitOrCloudflareError detects 429, 503, 403, and Cloudflare causes`() {
        LibraryUpdateJob.isRateLimitOrCloudflareError(HttpException(429)) shouldBe true
        LibraryUpdateJob.isRateLimitOrCloudflareError(HttpException(503)) shouldBe true
        LibraryUpdateJob.isRateLimitOrCloudflareError(HttpException(403)) shouldBe true
        LibraryUpdateJob.isRateLimitOrCloudflareError(IOException("Failed to bypass Cloudflare")) shouldBe true
        LibraryUpdateJob.isRateLimitOrCloudflareError(RuntimeException("wrapped", HttpException(429))) shouldBe true

        LibraryUpdateJob.isRateLimitOrCloudflareError(HttpException(404)) shouldBe false
        LibraryUpdateJob.isRateLimitOrCloudflareError(IOException("Connection reset")) shouldBe false
    }

    @Test
    fun `runAdaptivePerSource runs in parallel when healthy and backs off to 1 on HTTP 429`() = runBlocking {
        val items = (1..8).toList()

        // 1. Healthy run reaches concurrency > 1 and processes every item
        val activeHealthy = AtomicInteger(0)
        val peakHealthy = AtomicInteger(0)
        val twoStarted = CompletableDeferred<Unit>()
        val healthySeen = Collections.synchronizedList(mutableListOf<Int>())

        LibraryUpdateJob.runAdaptivePerSource(items = items, concurrency = 3, backoffDelayMs = 0L) { item ->
            val current = activeHealthy.incrementAndGet()
            peakHealthy.accumulateAndGet(current, ::maxOf)
            if (current >= 2) twoStarted.complete(Unit)
            if (item <= 2) twoStarted.await()
            delay(10)
            healthySeen.add(item)
            activeHealthy.decrementAndGet()
            null
        }
        healthySeen shouldContainExactlyInAnyOrder items
        peakHealthy.get() shouldBeGreaterThanOrEqual 2

        // 2. HTTP 429 retires extra workers so remaining items run strictly 1 at a time
        val activeAfterBackoff = AtomicInteger(0)
        val peakAfterBackoff = AtomicInteger(0)
        val backoffSeen = Collections.synchronizedList(mutableListOf<Int>())
        val rateLimitTriggered = AtomicInteger(0)

        LibraryUpdateJob.runAdaptivePerSource(items = items, concurrency = 3, backoffDelayMs = 20L) { item ->
            if (item == 1) {
                backoffSeen.add(item)
                rateLimitTriggered.set(1)
                return@runAdaptivePerSource HttpException(429)
            }
            if (item <= 3) {
                delay(5)
                backoffSeen.add(item)
                return@runAdaptivePerSource null
            }
            // Items >= 4 start after backoff has settled and must execute strictly 1 at a time
            val current = activeAfterBackoff.incrementAndGet()
            peakAfterBackoff.accumulateAndGet(current, ::maxOf)
            delay(10)
            backoffSeen.add(item)
            activeAfterBackoff.decrementAndGet()
            null
        }
        backoffSeen shouldContainExactlyInAnyOrder items
        peakAfterBackoff.get() shouldBe 1
    }
}
