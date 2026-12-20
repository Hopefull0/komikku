package eu.kanade.domain.chapter.interactor

import eu.kanade.domain.manga.interactor.GetExcludedScanlators
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.ShouldUpdateDbChapter
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga

class SyncChaptersWithSourceTest {

    @Test
    fun `preloaded dbChapters skips duplicate DB query and merges fetchInterval with lastUpdate`() = runTest {
        val manga = Manga.create().copy(
            id = 10L,
            source = 20L,
            ogTitle = "Test Series",
            fetchInterval = 7,
            nextUpdate = Long.MAX_VALUE,
        )
        val source = mockk<Source> {
            every { id } returns 20L
        }
        val existing = listOf(
            Chapter.create().copy(
                id = 1L,
                mangaId = 10L,
                url = "/ch/1",
                name = "Chapter 1",
                chapterNumber = 1.0,
                sourceOrder = 1L,
                dateUpload = 1000L,
            ),
            Chapter.create().copy(
                id = 2L,
                mangaId = 10L,
                url = "/ch/deleted",
                name = "Chapter 0",
                chapterNumber = 0.0,
                sourceOrder = 2L,
                dateUpload = 500L,
            ),
        )
        val incoming = listOf(
            SChapter.create().apply {
                url = "/ch/2"
                name = "Chapter 2"
                chapter_number = 2f
                date_upload = 2000L
            },
            SChapter.create().apply {
                url = "/ch/1"
                name = "Chapter 1"
                chapter_number = 1f
                date_upload = 1000L
            },
        )

        val chapterRepository = mockk<ChapterRepository> {
            coEvery { removeChaptersWithIds(listOf(2L)) } returns Unit
            coEvery { addAll(any()) } answers { firstArg() }
        }
        val updateManga = mockk<UpdateManga> {
            coEvery { awaitUpdateFetchInterval(manga, any(), any(), updateLastUpdate = true) } returns true
        }
        val getChaptersByMangaId = mockk<GetChaptersByMangaId>()
        val getExcludedScanlators = mockk<GetExcludedScanlators> {
            coEvery { await(10L) } returns emptySet()
        }
        val libraryPreferences = mockk<LibraryPreferences> {
            every { markDuplicateReadChapterAsRead.get() } returns emptySet()
        }

        val sync = SyncChaptersWithSource(
            downloadManager = mockk<DownloadManager>(relaxed = true),
            downloadProvider = mockk<DownloadProvider>(relaxed = true),
            chapterRepository = chapterRepository,
            shouldUpdateDbChapter = ShouldUpdateDbChapter(),
            updateManga = updateManga,
            updateChapter = mockk<UpdateChapter>(relaxed = true),
            getChaptersByMangaId = getChaptersByMangaId,
            getExcludedScanlators = getExcludedScanlators,
            libraryPreferences = libraryPreferences,
        )

        val added = sync.await(
            rawSourceChapters = incoming,
            manga = manga,
            source = source,
            existingDbChapters = existing,
        )

        added.map { it.url } shouldContainExactly listOf("/ch/2")
        // getChaptersByMangaId was never stubbed/called because existingDbChapters was supplied
        coVerify(exactly = 0) { getChaptersByMangaId.await(any()) }
        coVerify(exactly = 1) { chapterRepository.removeChaptersWithIds(listOf(2L)) }
        coVerify(exactly = 1) { updateManga.awaitUpdateFetchInterval(manga, any(), any(), updateLastUpdate = true) }
        coVerify(exactly = 0) { updateManga.awaitUpdateLastUpdate(any()) }
        added.single().chapterNumber shouldBe 2.0
    }
}
