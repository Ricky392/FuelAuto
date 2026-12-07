package it.fuelauto.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.fuelauto.app.FuelAutoApp
import it.fuelauto.app.model.FuelType
import it.fuelauto.app.model.StationWithPrice
import it.fuelauto.app.model.SyncStatus
import it.fuelauto.app.model.ThemeMode
import it.fuelauto.app.model.UserPreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val preferences: UserPreferences = UserPreferences(),
    val stations: List<StationWithPrice> = emptyList(),
    val syncStatus: SyncStatus = SyncStatus(),
    val hasLocationPermission: Boolean = false
) {
    val bestPrice: Double? get() = stations.firstOrNull()?.activePrice
    val bestStation: StationWithPrice? get() = stations.firstOrNull()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as FuelAutoApp).container
    private val prefsRepo = container.preferencesRepository
    private val mimitRepo = container.mimitRepository
    private val locationHelper = container.locationHelper

    val uiState: StateFlow<MainUiState> = combine(
        prefsRepo.preferencesFlow,
        mimitRepo.observeNearbyStations(),
        mimitRepo.syncStatus
    ) { prefs, stations, syncStatus ->
        MainUiState(
            preferences = prefs,
            stations = stations,
            syncStatus = syncStatus,
            hasLocationPermission = locationHelper.hasLocationPermission()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(hasLocationPermission = locationHelper.hasLocationPermission())
    )

    init {
        refreshLocationAndSync(force = false)
    }

    fun selectFuel(fuel: FuelType) {
        viewModelScope.launch {
            prefsRepo.setSelectedFuel(fuel)
        }
    }

    fun setSelfOnly(selfOnly: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSelfOnly(selfOnly)
        }
    }

    fun setRadiusKm(radiusKm: Int) {
        viewModelScope.launch {
            prefsRepo.setRadiusKm(radiusKm)
        }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch {
            prefsRepo.setThemeMode(themeMode)
        }
    }

    fun onLocationPermissionResult() {
        refreshLocationAndSync(force = false)
    }

    fun refreshNow() {
        refreshLocationAndSync(force = true)
    }

    private fun refreshLocationAndSync(force: Boolean) {
        viewModelScope.launch {
            val snapshot = prefsRepo.getSnapshot()
            val coords = locationHelper.getCurrentCoordinatesOrFallback(
                fallbackLat = snapshot.lastLat,
                fallbackLon = snapshot.lastLon
            )
            if (coords.isFromGps) {
                prefsRepo.setLocation(coords.lat, coords.lon)
            }
            mimitRepo.syncIfNeeded(
                force = force,
                centerLat = coords.lat,
                centerLon = coords.lon
            )
        }
    }
}
