package it.fuelauto.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import it.fuelauto.app.model.FuelType
import it.fuelauto.app.model.ThemeMode
import it.fuelauto.app.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "fuelauto_prefs")

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val SELECTED_FUEL = stringPreferencesKey("selected_fuel")
        val SELF_ONLY = booleanPreferencesKey("self_only")
        val RADIUS_KM = intPreferencesKey("radius_km")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LAST_LAT = doublePreferencesKey("last_lat")
        val LAST_LON = doublePreferencesKey("last_lon")
        val LAST_SYNC_EPOCH_MS = longPreferencesKey("last_sync_epoch_ms")
        val ANAGRAFICA_ETAG = stringPreferencesKey("anagrafica_etag")
        val ANAGRAFICA_LAST_MODIFIED = stringPreferencesKey("anagrafica_last_modified")
        val PREZZI_ETAG = stringPreferencesKey("prezzi_etag")
        val PREZZI_LAST_MODIFIED = stringPreferencesKey("prezzi_last_modified")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            selectedFuel = FuelType.fromStorageKey(prefs[Keys.SELECTED_FUEL]),
            selfOnly = prefs[Keys.SELF_ONLY] ?: true,
            radiusKm = (prefs[Keys.RADIUS_KM] ?: UserPreferences.DEFAULT_RADIUS_KM)
                .coerceIn(UserPreferences.MIN_RADIUS_KM, UserPreferences.MAX_RADIUS_KM),
            themeMode = ThemeMode.fromStorageKey(prefs[Keys.THEME_MODE]),
            lastLat = prefs[Keys.LAST_LAT] ?: UserPreferences.DEFAULT_FALLBACK_LAT,
            lastLon = prefs[Keys.LAST_LON] ?: UserPreferences.DEFAULT_FALLBACK_LON,
            lastSyncEpochMs = prefs[Keys.LAST_SYNC_EPOCH_MS] ?: 0L,
            anagraficaEtag = prefs[Keys.ANAGRAFICA_ETAG],
            anagraficaLastModified = prefs[Keys.ANAGRAFICA_LAST_MODIFIED],
            prezziEtag = prefs[Keys.PREZZI_ETAG],
            prezziLastModified = prefs[Keys.PREZZI_LAST_MODIFIED]
        )
    }

    suspend fun getSnapshot(): UserPreferences = preferencesFlow.first()

    suspend fun setSelectedFuel(fuel: FuelType) {
        context.dataStore.edit { it[Keys.SELECTED_FUEL] = fuel.name }
    }

    suspend fun setSelfOnly(selfOnly: Boolean) {
        context.dataStore.edit { it[Keys.SELF_ONLY] = selfOnly }
    }

    suspend fun setRadiusKm(radiusKm: Int) {
        context.dataStore.edit {
            it[Keys.RADIUS_KM] = radiusKm.coerceIn(
                UserPreferences.MIN_RADIUS_KM,
                UserPreferences.MAX_RADIUS_KM
            )
        }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setLocation(lat: Double, lon: Double) {
        context.dataStore.edit {
            it[Keys.LAST_LAT] = lat
            it[Keys.LAST_LON] = lon
        }
    }

    suspend fun updateSyncMetadata(
        syncEpochMs: Long,
        anagraficaEtag: String?,
        anagraficaLastModified: String?,
        prezziEtag: String?,
        prezziLastModified: String?
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_EPOCH_MS] = syncEpochMs
            if (anagraficaEtag != null) prefs[Keys.ANAGRAFICA_ETAG] = anagraficaEtag else prefs.remove(Keys.ANAGRAFICA_ETAG)
            if (anagraficaLastModified != null) prefs[Keys.ANAGRAFICA_LAST_MODIFIED] = anagraficaLastModified else prefs.remove(Keys.ANAGRAFICA_LAST_MODIFIED)
            if (prezziEtag != null) prefs[Keys.PREZZI_ETAG] = prezziEtag else prefs.remove(Keys.PREZZI_ETAG)
            if (prezziLastModified != null) prefs[Keys.PREZZI_LAST_MODIFIED] = prezziLastModified else prefs.remove(Keys.PREZZI_LAST_MODIFIED)
        }
    }
}
