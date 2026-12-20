package tachiyomi.domain.storage.service

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.storage.FolderProvider

class StoragePreferences(
    folderProvider: FolderProvider,
    preferenceStore: PreferenceStore,
) {

    // Storing URI of the directory (either file:/// or storage://
    val baseStorageDirectory: Preference<String> = preferenceStore.getString(
        Preference.appStateKey("storage_dir"),
        folderProvider.path(),
    )

    // KMK -->
    val autoCleanDatabase: Preference<Boolean> = preferenceStore.getBoolean("pref_auto_clean_database", true)

    val compressCovers: Preference<Boolean> = preferenceStore.getBoolean("pref_compress_covers", false)
    // KMK <--
}
