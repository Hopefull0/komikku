package eu.kanade.tachiyomi.ui.library

import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.source.model.Source

internal const val LOCAL_SOURCE_ID_ALIAS = "local"

data class LibraryItem(
    val libraryManga: LibraryManga,
    val downloadCount: Long = -1,
    val unreadCount: Long = -1,
    val isLocal: Boolean = false,
    val sourceLanguage: String = "",
    // KMK -->
    val useLangIcon: Boolean = true,
    val source: Source? = null,
    // KMK <--
) {
    val id: Long = libraryManga.id
}
