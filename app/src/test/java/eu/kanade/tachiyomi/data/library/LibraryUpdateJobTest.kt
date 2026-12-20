package eu.kanade.tachiyomi.data.library

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class LibraryUpdateJobTest {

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
}
