package eu.kanade.tachiyomi.data.download

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.util.storage.DiskUtil
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.storage.service.StorageManager

class DownloadProviderTest {

    @Test
    fun `findUnmatchedChapterDirs returns orphans and tmp dirs while preserving valid chapters, cbz, and nomedia`() {
        val libraryPreferences = mockk<LibraryPreferences> {
            every { disallowNonAsciiFilenames.get() } returns false
        }
        val downloadPreferences = mockk<DownloadPreferences> {
            every { includeChapterUrlHash.get() } returns true
        }

        val source = mockk<Source> {
            every { id } returns 123L
            every { this@mockk.toString() } returns "TestSource (en)"
        }
        val manga = mockk<Manga> {
            every { ogTitle } returns "Test Manga"
        }

        val provider = DownloadProvider(
            context = mockk<Context>(),
            storageManager = mockk<StorageManager>(),
            libraryPreferences = libraryPreferences,
            downloadPreferences = downloadPreferences,
        )

        val chapter1 = Chapter.create().copy(name = "Chapter 1", scanlator = "Scan", url = "/ch/1")
        val chapter2 = Chapter.create().copy(name = "Chapter 2", scanlator = null, url = "/ch/2")
        val validDir1 = provider.getChapterDirName(chapter1.name, chapter1.scanlator, chapter1.url)
        val validCbz2 = "${provider.getChapterDirName(chapter2.name, chapter2.scanlator, chapter2.url)}.cbz"

        val validFolder = mockFile(validDir1)
        val validArchive = mockFile(validCbz2)
        val nomediaFile = mockFile(DiskUtil.NOMEDIA_FILE)
        val orphanDir = mockFile("Deleted Chapter 99")
        val tmpDir = mockFile("${validDir1}${Downloader.TMP_DIR_SUFFIX}")

        val sourceDirName = provider.getSourceDirName(source)
        val mangaDirName = provider.getMangaDirName(manga.ogTitle)

        val mangaDir = mockk<UniFile> {
            every { listFiles() } returns arrayOf(validFolder, validArchive, nomediaFile, orphanDir, tmpDir)
        }
        val sourceDir = mockk<UniFile> {
            every { findFile(mangaDirName) } returns mangaDir
        }
        val downloadsDir = mockk<UniFile> {
            every { findFile(sourceDirName) } returns sourceDir
        }
        val storageManager = mockk<StorageManager> {
            every { getDownloadsDirectory() } returns downloadsDir
        }
        val wiredProvider = DownloadProvider(
            context = mockk<Context>(),
            storageManager = storageManager,
            libraryPreferences = libraryPreferences,
            downloadPreferences = downloadPreferences,
        )

        val unmatched = wiredProvider.findUnmatchedChapterDirs(
            chapters = listOf(chapter1, chapter2),
            manga = manga,
            source = source,
        )

        unmatched shouldContainExactlyInAnyOrder listOf(orphanDir, tmpDir)
        // Must not issue O(N*M) per-chapter findFile IPC calls on mangaDir
        verify(exactly = 0) { mangaDir.findFile(any()) }
    }

    private fun mockFile(fileName: String) = mockk<UniFile> {
        every { name } returns fileName
    }
}
