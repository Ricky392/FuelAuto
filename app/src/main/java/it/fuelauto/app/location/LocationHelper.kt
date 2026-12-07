package it.fuelauto.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import it.fuelauto.app.model.UserPreferences
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class Coordinates(
    val lat: Double,
    val lon: Double,
    val isFromGps: Boolean
)

class LocationHelper(private val context: Context) {

    private val fusedClient by lazy {
        LocationServices.getFusedLocationProviderClient(context)
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentCoordinatesOrFallback(
        fallbackLat: Double = UserPreferences.DEFAULT_FALLBACK_LAT,
        fallbackLon: Double = UserPreferences.DEFAULT_FALLBACK_LON
    ): Coordinates {
        if (!hasLocationPermission()) {
            return Coordinates(fallbackLat, fallbackLon, isFromGps = false)
        }

        // 1. Try cached fused lastLocation quickly
        val lastKnown: Location? = try {
            withTimeoutOrNull(1500L) {
                fusedClient.lastLocation.await()
            }
        } catch (_: Exception) {
            null
        }
        if (lastKnown != null && isValidCoordinate(lastKnown.latitude, lastKnown.longitude)) {
            return Coordinates(lastKnown.latitude, lastKnown.longitude, isFromGps = true)
        }

        // 2. Try fresh currentLocation with short timeout
        val cts = CancellationTokenSource()
        val current: Location? = try {
            withTimeoutOrNull(4000L) {
                fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token).await()
            }
        } catch (_: Exception) {
            null
        } finally {
            cts.cancel()
        }
        if (current != null && isValidCoordinate(current.latitude, current.longitude)) {
            return Coordinates(current.latitude, current.longitude, isFromGps = true)
        }

        // 3. Fallback to Android LocationManager lastKnownLocation (helpful on emulators)
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val lmLocation = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).firstNotNullOfOrNull { provider ->
            try {
                lm?.getLastKnownLocation(provider)
            } catch (_: Exception) {
                null
            }
        }
        if (lmLocation != null && isValidCoordinate(lmLocation.latitude, lmLocation.longitude)) {
            return Coordinates(lmLocation.latitude, lmLocation.longitude, isFromGps = true)
        }

        return Coordinates(fallbackLat, fallbackLon, isFromGps = false)
    }

    private fun isValidCoordinate(lat: Double, lon: Double): Boolean {
        return !lat.isNaN() && !lon.isNaN() && (lat != 0.0 || lon != 0.0)
    }
}
