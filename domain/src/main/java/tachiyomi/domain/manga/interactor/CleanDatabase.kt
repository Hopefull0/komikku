package tachiyomi.domain.manga.interactor

import tachiyomi.domain.manga.repository.CustomMangaRepository
import tachiyomi.domain.manga.repository.MangaRepository

class CleanDatabase(
    private val mangaRepository: MangaRepository,
    private val customMangaRepository: CustomMangaRepository,
) {
    suspend fun await(runVacuum: Boolean = true): Long {
        return mangaRepository.cleanUnusedNonLibraryManga(
            excludedIds = customMangaRepository.getAllIds(),
            runVacuum = runVacuum,
        )
    }
}
