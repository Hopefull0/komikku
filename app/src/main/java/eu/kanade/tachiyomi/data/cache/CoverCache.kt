package eu.kanade.tachiyomi.data.cache

import android.content.Context
import eu.kanade.tachiyomi.util.storage.DiskUtil
import tachiyomi.domain.manga.model.Manga
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Class used to create cover cache.
 * It is used to store the covers of the library.
 * Names of files are created with the md5 of the thumbnail URL.
 *
 * @param context the application context.
 * @constructor creates an instance of the cover cache.
 */
class CoverCache(private val context: Context) {

    companion object {
        private const val COVERS_DIR = "covers"
        private const val CUSTOM_COVERS_DIR = "covers/custom"
    }

    /**
     * Cache directory used for cache management.
     */
    private val cacheDir = getCacheDir(COVERS_DIR)

    private val customCoverCacheDir = getCacheDir(CUSTOM_COVERS_DIR)

    /**
     * Returns the cover from cache.
     *
     * @param mangaThumbnailUrl thumbnail url for the manga.
     * @return cover image.
     */
    fun getCoverFile(mangaThumbnailUrl: String?): File? {
        return mangaThumbnailUrl?.let {
            File(cacheDir, DiskUtil.hashKeyForDisk(it))
        }
    }

    /**
     * Returns the custom cover from cache.
     *
     * @param mangaId the manga id.
     * @return cover image.
     */
    fun getCustomCoverFile(mangaId: Long?): File {
        return File(customCoverCacheDir, DiskUtil.hashKeyForDisk(mangaId.toString()))
    }

    /**
     * Saves the given stream as the manga's custom cover to cache.
     *
     * @param manga the manga.
     * @param inputStream the stream to copy.
     * @throws IOException if there's any error.
     */
    @Throws(IOException::class)
    fun setCustomCoverToCache(manga: Manga, inputStream: InputStream) {
        getCustomCoverFile(manga.id).outputStream().use {
            inputStream.copyTo(it)
        }
    }

    /**
     * Delete the cover files of the manga from the cache.
     *
     * @param manga the manga.
     * @param deleteCustomCover whether the custom cover should be deleted.
     * @return number of files that were deleted.
     */
    fun deleteFromCache(manga: Manga, deleteCustomCover: Boolean = false): Int {
        var deleted = 0

        getCoverFile(manga.thumbnailUrl)?.let {
            if (it.exists() && it.delete()) ++deleted
        }

        if (deleteCustomCover) {
            if (deleteCustomCover(manga.id)) ++deleted
        }

        return deleted
    }

    /**
     * Delete custom cover of the manga from the cache
     *
     * @param mangaId the manga id.
     * @return whether the cover was deleted.
     */
    fun deleteCustomCover(mangaId: Long?): Boolean {
        return getCustomCoverFile(mangaId).let {
            it.exists() && it.delete()
        }
    }

    // KMK -->
    val readableSize: String
        get() = android.text.format.Formatter.formatFileSize(
            context,
            DiskUtil.getDirectorySize(cacheDir),
        )

    data class OptimizeResult(
        val orphansDeleted: Int,
        val bytesSaved: Long,
    )

    /**
     * Deletes cover files that no longer belong to any library manga and optionally compresses
     * remaining oversized covers to WebP (max 1080px wide, quality 85).
     */
    fun optimizeCovers(
        favoriteThumbnailUrls: Set<String>,
        allMangaIds: Set<Long>,
        compress: Boolean,
    ): OptimizeResult {
        val validCoverHashes = favoriteThumbnailUrls.mapTo(HashSet(favoriteThumbnailUrls.size)) {
            DiskUtil.hashKeyForDisk(it)
        }
        val validCustomHashes = allMangaIds.mapTo(HashSet(allMangaIds.size)) {
            DiskUtil.hashKeyForDisk(it.toString())
        }

        var orphansDeleted = 0
        var bytesSaved = 0L

        cacheDir.listFiles().orEmpty().forEach { file ->
            if (!file.isFile) return@forEach
            if (file.name !in validCoverHashes) {
                val len = file.length().coerceAtLeast(0L)
                if (file.delete()) {
                    orphansDeleted++
                    bytesSaved += len
                }
            } else if (compress) {
                bytesSaved += tachiyomi.core.common.util.system.ImageUtil.compressFileToWebp(
                    file = file,
                    maxWidth = MAX_COVER_WIDTH_PX,
                    quality = COVER_WEBP_QUALITY,
                )
            }
        }

        customCoverCacheDir.listFiles().orEmpty().forEach { file ->
            if (!file.isFile) return@forEach
            if (file.name !in validCustomHashes) {
                val len = file.length().coerceAtLeast(0L)
                if (file.delete()) {
                    orphansDeleted++
                    bytesSaved += len
                }
            } else if (compress) {
                bytesSaved += tachiyomi.core.common.util.system.ImageUtil.compressFileToWebp(
                    file = file,
                    maxWidth = MAX_COVER_WIDTH_PX,
                    quality = COVER_WEBP_QUALITY,
                )
            }
        }

        return OptimizeResult(orphansDeleted = orphansDeleted, bytesSaved = bytesSaved)
    }

    fun compressCoverIfNeeded(file: File) {
        tachiyomi.core.common.util.system.ImageUtil.compressFileToWebp(
            file = file,
            maxWidth = MAX_COVER_WIDTH_PX,
            quality = COVER_WEBP_QUALITY,
        )
    }
    // KMK <--

    private fun getCacheDir(dir: String): File {
        return context.getExternalFilesDir(dir)
            ?: File(context.filesDir, dir).also { it.mkdirs() }
    }
}

// KMK -->
private const val MAX_COVER_WIDTH_PX = 1080
private const val COVER_WEBP_QUALITY = 85
// KMK <--
