package eu.kanade.tachiyomi.data.coil

import android.graphics.BitmapFactory
import androidx.palette.graphics.Palette
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.coil.MangaCoverMetadata.setRatioAndColors
import eu.kanade.tachiyomi.ui.manga.MangaScreenModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okio.BufferedSource
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.MangaCover
import uy.kohesive.injekt.injectLazy
import java.io.File

/**
 * Object that holds info about a covers size ratio + dominant colors
 * @author Jays2Kings
 */
object MangaCoverMetadata {
    private val preferences by injectLazy<LibraryPreferences>()
    private val coverCache by injectLazy<CoverCache>()

    // KMK -->
    // Shared bounded scope for cover palette extraction and persistence instead of one scope per fetcher
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))

    @Volatile
    private var isLoaded = false

    @Volatile
    private var isDirty = false
    // KMK <--

    fun load() {
        // KMK -->
        load(
            ratios = preferences.coverRatios.get(),
            colors = preferences.coverColors.get(),
        )
        // KMK <--
    }

    // KMK -->
    internal fun load(ratios: Set<String>, colors: Set<String>) {
        for (entry in ratios) {
            val sep = entry.indexOf('|')
            if (sep <= 0 || sep >= entry.lastIndex) continue
            val id = entry.substring(0, sep).toLongOrNull() ?: continue
            val ratio = entry.substring(sep + 1).toFloatOrNull() ?: continue
            MangaCover.coverRatioMap.putIfAbsent(id, ratio)
        }
        for (entry in colors) {
            val firstSep = entry.indexOf('|')
            if (firstSep <= 0 || firstSep >= entry.lastIndex) continue
            val id = entry.substring(0, firstSep).toLongOrNull() ?: continue
            val secondSep = entry.indexOf('|', firstSep + 1)
            val color = if (secondSep == -1) {
                entry.substring(firstSep + 1).toIntOrNull()
            } else {
                entry.substring(firstSep + 1, secondSep).toIntOrNull()
            } ?: continue
            val textColor = if (secondSep != -1 && secondSep < entry.lastIndex) {
                entry.substring(secondSep + 1).toIntOrNull() ?: 0
            } else {
                0
            }
            MangaCover.dominantCoverColorMap.putIfAbsent(id, color to textColor)
        }
        isLoaded = true
    }
    // KMK <--

    /**
     * [setRatioAndColors] generate cover's color & ratio by reading cover's bitmap from [CoverCache].
     * It's called along with [MangaCoverFetcher.fetch] everytime a cover is **displayed** (anywhere).
     *
     * When called:
     *  - It removes saved ratio & [MangaCover.dominantCoverColors] if manga is not favorite.
     *  - It only reads the bitmap if [needsColorUpdate], otherwise it returns without touching ratio or colors.
     *  E.g. a favorite manga which already restored [MangaCover.dominantCoverColors] is skipped, unless its
     *  [MangaCover.vibrantCoverColor] is wanted too (not [onlyDominantColor]) and not loaded yet.
     *
     * Set [MangaCover.dominantCoverColors] and ratio for favorite manga only.
     * Set [MangaCover.vibrantCoverColor] for all mangas.
     *
     * @param bufferedSource if not null then it will load bitmap from [BufferedSource], regardless of [ogFile]
     * @param ogFile if not null then it will load bitmap from [File]. If it's null then it will try to load bitmap
     *  from [CoverCache] using either [CoverCache.customCoverCacheDir] or [CoverCache.cacheDir]
     * @param force if true then it will re-calculate ratio & colors even if they are known, except in the cases
     *  where [needsColorUpdate] always skips.
     *
     * This is only for loading color first time it appears on Library/Browse. Any new colors caused by loading new
     * cover when open a manga detail or change cover will be updated separately on [MangaScreenModel.setPaletteColor].
     *
     * @author Jays2Kings, cuong-tran
     */
    fun setRatioAndColors(
        mangaCover: MangaCover,
        bufferedSource: BufferedSource? = null,
        ogFile: File? = null,
        onlyDominantColor: Boolean = true,
        force: Boolean = false,
    ) {
        if (!mangaCover.isMangaFavorite) {
            mangaCover.remove()
        }

        // Ratio isn't used yet, so it's not worth decoding even the bounds when no color is needed
        if (!needsColorUpdate(mangaCover, onlyDominantColor, force)) return

        val options = BitmapFactory.Options().apply { inSampleSize = SUB_SAMPLE }

        val bitmap = if (bufferedSource != null) {
            bufferedSource.inputStream().use { inputStream ->
                BitmapFactory.decodeStream(
                    inputStream,
                    null,
                    options,
                )
            }
        } else {
            val file = ogFile
                ?: coverCache.getCustomCoverFile(mangaCover.mangaId).takeIf { it.exists() }
                ?: coverCache.getCoverFile(mangaCover.url)
            if (file == null || !file.exists()) return
            // if the file exists and there was still an error then the file is corrupted
            BitmapFactory.decodeFile(file.path, options)
        }

        bitmap?.let {
            Palette.from(it).generate { palette ->
                // KMK -->
                try {
                    // KMK <--
                    if (palette == null) return@generate
                    if (mangaCover.isMangaFavorite) {
                        palette.dominantSwatch?.let { swatch ->
                            mangaCover.dominantCoverColors = swatch.rgb to swatch.titleTextColor
                            // KMK -->
                            isDirty = true
                            // KMK <--
                        }
                    }
                    val vibrantCoverColor = palette.getBestColor() ?: return@generate
                    mangaCover.vibrantCoverColor = vibrantCoverColor
                    // KMK -->
                } finally {
                    if (!it.isRecycled) it.recycle()
                }
                // KMK <--
            }
        }
        if (mangaCover.isMangaFavorite && options.outWidth != -1 && options.outHeight != -1) {
            mangaCover.ratio = options.outWidth / options.outHeight.toFloat()
            // KMK -->
            isDirty = true
            // KMK <--
        }
    }

    /**
     * Whether [setRatioAndColors] would actually decode the cover's bitmap to extract colors:
     *  - Non-favorite manga: if it has no [MangaCover.vibrantCoverColor] yet, and that is wanted (not
     *  [onlyDominantColor]) or [force]d.
     *  - Favorite manga with [onlyDominantColor]: if it has no [MangaCover.dominantCoverColors] yet (ignores [force]).
     *  - Other favorite manga: if it misses either color, or if [force]d.
     *
     * Callers can use this to avoid opening or buffering a source which would never be read.
     */
    fun needsColorUpdate(
        mangaCover: MangaCover,
        onlyDominantColor: Boolean = true,
        force: Boolean = false,
    ): Boolean {
        return when {
            !mangaCover.isMangaFavorite -> mangaCover.vibrantCoverColor == null && (!onlyDominantColor || force)
            onlyDominantColor -> mangaCover.dominantCoverColors == null
            else -> mangaCover.dominantCoverColors == null || mangaCover.vibrantCoverColor == null || force
        }
    }

    fun MangaCover.remove() {
        // KMK -->
        val removedRatio = MangaCover.coverRatioMap.remove(mangaId) != null
        val removedColor = MangaCover.dominantCoverColorMap.remove(mangaId) != null
        if (removedRatio || removedColor) {
            isDirty = true
        }
        // KMK <--
    }

    fun savePrefs() {
        // KMK -->
        if (!isLoaded || !isDirty) return
        isDirty = false
        scope.launch {
            val mapCopy = MangaCover.coverRatioMap.toMap()
            preferences.coverRatios.set(mapCopy.mapTo(HashSet(mapCopy.size)) { "${it.key}|${it.value}" })
            val mapColorCopy = MangaCover.dominantCoverColorMap.toMap()
            preferences.coverColors.set(
                mapColorCopy.mapTo(HashSet(mapColorCopy.size)) { "${it.key}|${it.value.first}|${it.value.second}" },
            )
        }
        // KMK <--
    }

    private const val SUB_SAMPLE = 4
}
