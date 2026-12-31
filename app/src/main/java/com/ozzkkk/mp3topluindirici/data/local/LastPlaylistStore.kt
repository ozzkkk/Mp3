package com.ozzkkk.mp3topluindirici.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistDetails
import kotlinx.coroutines.flow.first

/**
 * Cihazda saklanan "son kullanılan liste" kaydı.
 * Liste bağlantısı, okunan parçalar ve seçim bilgisi birlikte tutulur; böylece ekran
 * yeniden açıldığında API kotası harcamadan önceki liste geri yüklenebilir.
 */
data class StoredPlaylist(
    val url: String,
    val playlist: PlaylistDetails,
    val selectedVideoIds: Set<String> = emptySet(),
    val savedAtMillis: Long = 0L,
)

/** Son listenin kalıcı deposu. */
interface LastPlaylistStore {
    suspend fun read(): StoredPlaylist?
    suspend fun save(value: StoredPlaylist)
    suspend fun saveSelection(videoIds: Set<String>)
    suspend fun clear()
}

/** Bellek içi yedek: önizleme ve birim testleri için. */
class InMemoryLastPlaylistStore(initial: StoredPlaylist? = null) : LastPlaylistStore {

    private var stored: StoredPlaylist? = initial

    val saved: StoredPlaylist? get() = stored

    override suspend fun read(): StoredPlaylist? = stored

    override suspend fun save(value: StoredPlaylist) {
        stored = value
    }

    override suspend fun saveSelection(videoIds: Set<String>) {
        stored = stored?.copy(selectedVideoIds = videoIds)
    }

    override suspend fun clear() {
        stored = null
    }
}

/** Tek örnek (singleton) DataStore: aynı dosyaya iki erişimci oluşturulmamalıdır. */
val Context.playlistDataStore: DataStore<Preferences> by preferencesDataStore(name = "last_playlist")

/**
 * DataStore (Preferences) tabanlı kalıcı depo. Oynatma listesi Gson ile JSON olarak saklanır,
 * seçimler ayrı ve küçük bir anahtarda tutulur (her seçimde tüm liste yeniden yazılmaz).
 * Bozuk/eksik kayıt durumunda `null` döner; uygulama çökmez.
 */
class DataStoreLastPlaylistStore(
    private val dataStore: DataStore<Preferences>,
    private val json: Gson = Gson(),
) : LastPlaylistStore {

    override suspend fun read(): StoredPlaylist? = runCatching {
        val preferences = dataStore.data.first()
        val url = preferences[URL_KEY].orEmpty()
        val payload = preferences[PAYLOAD_KEY].orEmpty()
        if (url.isBlank() || payload.isBlank()) return@runCatching null

        val playlist = json.fromJson(payload, PlaylistDetails::class.java) ?: return@runCatching null
        val tracks = playlist.tracks
        if (tracks.isNullOrEmpty()) return@runCatching null

        val knownIds = tracks.mapTo(mutableSetOf()) { it.videoId }
        val selected = preferences[SELECTION_KEY].orEmpty()
            .split(SELECTION_SEPARATOR)
            .filter { it.isNotBlank() && it in knownIds }
            .toSet()
        StoredPlaylist(
            url = url,
            playlist = playlist.copy(tracks = tracks),
            selectedVideoIds = selected,
            savedAtMillis = preferences[SAVED_AT_KEY]?.toLongOrNull() ?: 0L,
        )
    }.getOrNull()

    override suspend fun save(value: StoredPlaylist) {
        val payload = runCatching { json.toJson(value.playlist) }.getOrNull() ?: return
        dataStore.edit { preferences ->
            preferences[URL_KEY] = value.url
            preferences[PAYLOAD_KEY] = payload
            preferences[SELECTION_KEY] = value.selectedVideoIds.joinToString(SELECTION_SEPARATOR)
            preferences[SAVED_AT_KEY] = value.savedAtMillis.toString()
        }
    }

    override suspend fun saveSelection(videoIds: Set<String>) {
        dataStore.edit { preferences ->
            if (preferences[URL_KEY].isNullOrBlank()) return@edit
            preferences[SELECTION_KEY] = videoIds.joinToString(SELECTION_SEPARATOR)
        }
    }

    override suspend fun clear() {
        dataStore.edit { preferences -> preferences.clear() }
    }

    private companion object {
        val URL_KEY = stringPreferencesKey("last_playlist_url")
        val PAYLOAD_KEY = stringPreferencesKey("last_playlist_payload")
        val SELECTION_KEY = stringPreferencesKey("last_playlist_selection")
        val SAVED_AT_KEY = stringPreferencesKey("last_playlist_saved_at")

        /** YouTube video kimlikleri virgül içermez, ayırıcı olarak güvenlidir. */
        const val SELECTION_SEPARATOR = ","
    }
}
