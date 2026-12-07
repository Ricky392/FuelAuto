package it.fuelauto.app.car

import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import it.fuelauto.app.AppContainer
import it.fuelauto.app.model.StationWithPrice
import it.fuelauto.app.model.SyncStatus
import it.fuelauto.app.model.UserPreferences
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class FuelMapScreen(
    carContext: CarContext,
    private val container: AppContainer
) : Screen(carContext) {

    private var cachedPrefs: UserPreferences = UserPreferences()
    private var cachedStations: List<StationWithPrice> = emptyList()
    private var cachedSyncStatus: SyncStatus = SyncStatus()

    init {
        // Immediately load local Room cache (<100ms) and trigger background MIMIT sync
        lifecycleScope.launch {
            cachedPrefs = container.preferencesRepository.getSnapshot()
            cachedStations = container.mimitRepository.getNearbyStationsSnapshot()
            invalidate()

            val coords = container.locationHelper.getCurrentCoordinatesOrFallback(
                fallbackLat = cachedPrefs.lastLat,
                fallbackLon = cachedPrefs.lastLon
            )
            if (coords.isFromGps) {
                container.preferencesRepository.setLocation(coords.lat, coords.lon)
            }
            val updated = container.mimitRepository.syncIfNeeded(
                force = false,
                centerLat = coords.lat,
                centerLon = coords.lon
            )
            if (updated) {
                invalidate()
            }
        }

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                lifecycleScope.launch {
                    combine(
                        container.preferencesRepository.preferencesFlow,
                        container.mimitRepository.observeNearbyStations(),
                        container.mimitRepository.syncStatus
                    ) { prefs, stations, status ->
                        Triple(prefs, stations, status)
                    }.collect { (prefs, stations, status) ->
                        cachedPrefs = prefs
                        cachedStations = stations
                        cachedSyncStatus = status
                        invalidate()
                    }
                }
            }
        })
    }

    override fun onGetTemplate(): Template {
        val builder = PlaceListMapTemplate.Builder()
            .setTitle("${cachedPrefs.selectedFuel.displayName} • Entro ${cachedPrefs.radiusKm} km")
            .setHeaderAction(Action.APP_ICON)
            .setCurrentLocationEnabled(container.locationHelper.hasLocationPermission())
            .setAnchor(
                Place.Builder(
                    CarLocation.create(cachedPrefs.lastLat, cachedPrefs.lastLon)
                ).build()
            )
            .setActionStrip(buildActionStrip())

        if (cachedStations.isEmpty() && cachedSyncStatus.isSyncing) {
            builder.setLoading(true)
            return builder.build()
        }

        val maxItems = resolveMaxListItems()
        val visibleStations = cachedStations.take(maxItems)
        val cheapestPrice = visibleStations.firstOrNull()?.activePrice

        val itemListBuilder = ItemList.Builder()
            .setNoItemsMessage("Nessun distributore entro ${cachedPrefs.radiusKm} km")

        visibleStations.forEach { station ->
            val isCheapest = cheapestPrice != null && station.activePrice == cheapestPrice
            val badgeIcon = PriceBadgeGenerator.createPriceBadgeIcon(
                price = station.activePrice,
                isCheapest = isCheapest
            )
            val marker = PlaceMarker.Builder()
                .setIcon(badgeIcon, PlaceMarker.TYPE_IMAGE)
                .build()
            val place = Place.Builder(CarLocation.create(station.lat, station.lon))
                .setMarker(marker)
                .build()

            val detailText = SpannableString(
                "  • ${station.modeLabel} • ${station.indirizzo.ifBlank { station.comune }}"
            )
            detailText.setSpan(
                DistanceSpan.create(
                    Distance.create(station.distanceKm, Distance.UNIT_KILOMETERS)
                ),
                0,
                1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            val row = Row.Builder()
                .setTitle("${station.formattedPrice()} • ${station.displayBrandAndName}")
                .addText(detailText)
                .setMetadata(Metadata.Builder().setPlace(place).build())
                .setBrowsable(true)
                .setOnClickListener {
                    screenManager.push(
                        StationDetailScreen(
                            carContext = carContext,
                            station = station,
                            fuelType = cachedPrefs.selectedFuel
                        )
                    )
                }
                .build()

            itemListBuilder.addItem(row)
        }

        builder.setItemList(itemListBuilder.build())
        return builder.build()
    }

    private fun buildActionStrip(): ActionStrip {
        val nextFuel = cachedPrefs.selectedFuel.next()
        return ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle(nextFuel.shortName)
                    .setOnClickListener(
                        ParkedOnlyOnClickListener.create {
                            lifecycleScope.launch {
                                container.preferencesRepository.setSelectedFuel(nextFuel)
                            }
                        }
                    )
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Aggiorna")
                    .setOnClickListener(
                        ParkedOnlyOnClickListener.create {
                            CarToast.makeText(
                                carContext,
                                "Aggiornamento prezzi MIMIT...",
                                CarToast.LENGTH_SHORT
                            ).show()
                            lifecycleScope.launch {
                                val coords = container.locationHelper.getCurrentCoordinatesOrFallback(
                                    fallbackLat = cachedPrefs.lastLat,
                                    fallbackLon = cachedPrefs.lastLon
                                )
                                container.mimitRepository.syncIfNeeded(
                                    force = true,
                                    centerLat = coords.lat,
                                    centerLon = coords.lon
                                )
                                invalidate()
                            }
                        }
                    )
                    .build()
            )
            .build()
    }

    private fun resolveMaxListItems(): Int {
        return try {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST)
                .coerceIn(1, 6)
        } catch (_: Exception) {
            6
        }
    }
}
