package tachiyomi.domain.manga.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.repository.CustomMangaRepository
import tachiyomi.domain.manga.repository.MangaRepository

class CleanDatabaseTest {

    @Test
    fun `passes custom manga IDs as exclusions and forwards vacuum flag`() = runTest {
        val customIds = setOf(10L, 42L)
        val mangaRepository = mockk<MangaRepository>()
        val customMangaRepository = mockk<CustomMangaRepository>()
        every { customMangaRepository.getAllIds() } returns customIds
        coEvery { mangaRepository.cleanUnusedNonLibraryManga(customIds, true) } returns 7L
        coEvery { mangaRepository.cleanUnusedNonLibraryManga(customIds, false) } returns 3L

        val cleanDatabase = CleanDatabase(mangaRepository, customMangaRepository)

        cleanDatabase.await(runVacuum = true) shouldBe 7L
        cleanDatabase.await(runVacuum = false) shouldBe 3L

        coVerify(exactly = 1) { mangaRepository.cleanUnusedNonLibraryManga(customIds, true) }
        coVerify(exactly = 1) { mangaRepository.cleanUnusedNonLibraryManga(customIds, false) }
    }
}
