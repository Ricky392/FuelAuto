package it.fuelauto.app.data.mimit

import it.fuelauto.app.data.local.FuelDao
import it.fuelauto.app.data.local.FuelPriceEntity
import it.fuelauto.app.data.local.StationEntity
import it.fuelauto.app.data.preferences.UserPreferencesRepository
import it.fuelauto.app.model.StationWithPrice
import it.fuelauto.app.model.SyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class MimitRepository(
    private val fuelDao: FuelDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val okHttpClient: OkHttpClient
) {
    companion object {
        const val ANAGRAFICA_URL =
            "https://www.mimit.gov.it/images/exportCSV/anagrafica_impianti_attivi.csv"
        const val PREZZI_URL =
            "https://www.mimit.gov.it/images/exportCSV/prezzo_alle_8.csv"
        private const val TWO_HOURS_MS = 2 * 60 * 60 * 1000L
    }

    private val syncMutex = Mutex()
    private val _syncStatus = MutableStateFlow(SyncStatus())
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    @Volatile
    private var lastSyncedLat: Double? = null
    @Volatile
    private var lastSyncedLon: Double? = null

    fun observeNearbyStations(): Flow<List<StationWithPrice>> {
        return combine(
            preferencesRepository.preferencesFlow,
            fuelDao.observeAllStationsWithPrices()
        ) { prefs, relations ->
            val stations = relations.map { it.station.toDomain() }
            val prices = relations.flatMap { rel -> rel.prices.map { it.toDomain() } }
            MimitCsvParser.selectAndSortStations(
                stations = stations,
                prices = prices,
                userLat = prefs.lastLat,
                userLon = prefs.lastLon,
                selectedFuel = prefs.selectedFuel,
                selfOnly = prefs.selfOnly,
                radiusKm = prefs.radiusKm
            )
        }.flowOn(Dispatchers.Default)
    }

    suspend fun getNearbyStationsSnapshot(): List<StationWithPrice> = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.getSnapshot()
        val relations = fuelDao.getAllStationsWithPrices()
        val stations = relations.map { it.station.toDomain() }
        val prices = relations.flatMap { rel -> rel.prices.map { it.toDomain() } }
        MimitCsvParser.selectAndSortStations(
            stations = stations,
            prices = prices,
            userLat = prefs.lastLat,
            userLon = prefs.lastLon,
            selectedFuel = prefs.selectedFuel,
            selfOnly = prefs.selfOnly,
            radiusKm = prefs.radiusKm
        )
    }

    /**
     * Synchronizes MIMIT CSVs in streaming mode.
     * Returns true if new data was written to Room.
     */
    suspend fun syncIfNeeded(
        force: Boolean = false,
        centerLat: Double? = null,
        centerLon: Double? = null
    ): Boolean = syncMutex.withLock {
        val prefs = preferencesRepository.getSnapshot()
        val lat = centerLat ?: prefs.lastLat
        val lon = centerLon ?: prefs.lastLon
        val now = System.currentTimeMillis()
        val existingCount = withContext(Dispatchers.IO) { fuelDao.getStationCount() }

        val movedSignificantly = lastSyncedLat?.let { prevLat ->
            lastSyncedLon?.let { prevLon ->
                MimitCsvParser.haversineKm(prevLat, prevLon, lat, lon) > 15.0
            }
        } ?: false

        val isFresh = prefs.lastSyncEpochMs > 0L && (now - prefs.lastSyncEpochMs) < TWO_HOURS_MS

        if (!force && existingCount > 0 && !movedSignificantly && isFresh) {
            _syncStatus.value = SyncStatus(
                isSyncing = false,
                lastSyncEpochMs = prefs.lastSyncEpochMs,
                lastError = null
            )
            return false
        }

        _syncStatus.value = _syncStatus.value.copy(isSyncing = true, lastError = null)

        try {
            if (!force && existingCount > 0 && !movedSignificantly) {
                val anagraficaChanged = hasRemoteChanged(
                    ANAGRAFICA_URL,
                    prefs.anagraficaEtag,
                    prefs.anagraficaLastModified
                )
                val prezziChanged = hasRemoteChanged(
                    PREZZI_URL,
                    prefs.prezziEtag,
                    prefs.prezziLastModified
                )
                if (!anagraficaChanged && !prezziChanged) {
                    preferencesRepository.updateSyncMetadata(
                        syncEpochMs = now,
                        anagraficaEtag = prefs.anagraficaEtag,
                        anagraficaLastModified = prefs.anagraficaLastModified,
                        prezziEtag = prefs.prezziEtag,
                        prezziLastModified = prefs.prezziLastModified
                    )
                    _syncStatus.value = SyncStatus(
                        isSyncing = false,
                        lastSyncEpochMs = now,
                        lastError = null
                    )
                    return false
                }
            }

            val result = withContext(Dispatchers.IO) {
                downloadAndPersist(lat, lon, now)
            }

            lastSyncedLat = lat
            lastSyncedLon = lon
            preferencesRepository.updateSyncMetadata(
                syncEpochMs = now,
                anagraficaEtag = result.anagraficaEtag,
                anagraficaLastModified = result.anagraficaLastModified,
                prezziEtag = result.prezziEtag,
                prezziLastModified = result.prezziLastModified
            )
            _syncStatus.value = SyncStatus(
                isSyncing = false,
                lastSyncEpochMs = now,
                lastError = null
            )
            return true
        } catch (e: Exception) {
            _syncStatus.value = SyncStatus(
                isSyncing = false,
                lastSyncEpochMs = prefs.lastSyncEpochMs,
                lastError = e.localizedMessage ?: "Errore aggiornamento dati MIMIT"
            )
            return false
        }
    }

    private suspend fun hasRemoteChanged(
        url: String,
        cachedEtag: String?,
        cachedLastModified: String?
    ): Boolean = withContext(Dispatchers.IO) {
        if (cachedEtag == null && cachedLastModified == null) return@withContext true
        val reqBuilder = Request.Builder().url(url).head()
        cachedEtag?.let { reqBuilder.header("If-None-Match", it) }
        cachedLastModified?.let { reqBuilder.header("If-Modified-Since", it) }

        try {
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 304) return@withContext false
                if (!resp.isSuccessful) return@withContext true
                val newEtag = resp.header("ETag")
                val newLastMod = resp.header("Last-Modified")
                val etagMatches = cachedEtag != null && newEtag == cachedEtag
                val lastModMatches = cachedLastModified != null && newLastMod == cachedLastModified
                !(etagMatches || lastModMatches)
            }
        } catch (_: Exception) {
            true
        }
    }

    private data class SyncHeaders(
        val anagraficaEtag: String?,
        val anagraficaLastModified: String?,
        val prezziEtag: String?,
        val prezziLastModified: String?
    )

    private suspend fun downloadAndPersist(
        lat: Double,
        lon: Double,
        nowEpochMs: Long
    ): SyncHeaders {
        var anagraficaEtag: String? = null
        var anagraficaLastMod: String? = null
        val stations: List<ParsedStation>

        val anagraficaReq = Request.Builder().url(ANAGRAFICA_URL).get().build()
        okHttpClient.newCall(anagraficaReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} su anagrafica MIMIT")
            }
            anagraficaEtag = resp.header("ETag")
            anagraficaLastMod = resp.header("Last-Modified")
            val body = resp.body ?: throw IOException("Body anagrafica vuoto")
            BufferedReader(InputStreamReader(body.byteStream(), StandardCharsets.UTF_8)).use { reader ->
                stations = MimitCsvParser.parseAnagraficaStream(
                    reader = reader,
                    centerLat = lat,
                    centerLon = lon,
                    maxRadiusKm = MimitCsvParser.MAX_CACHE_RADIUS_KM
                )
            }
        }

        val validIds = stations.mapTo(HashSet(stations.size)) { it.idImpianto }
        var prezziEtag: String? = null
        var prezziLastMod: String? = null
        val prices: List<ParsedPrice>

        val prezziReq = Request.Builder().url(PREZZI_URL).get().build()
        okHttpClient.newCall(prezziReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} su prezzi MIMIT")
            }
            prezziEtag = resp.header("ETag")
            prezziLastMod = resp.header("Last-Modified")
            val body = resp.body ?: throw IOException("Body prezzi vuoto")
            BufferedReader(InputStreamReader(body.byteStream(), StandardCharsets.UTF_8)).use { reader ->
                prices = MimitCsvParser.parsePrezziStream(
                    reader = reader,
                    validStationIds = validIds,
                    nowEpochMs = nowEpochMs,
                    maxAgeDays = MimitCsvParser.MAX_PRICE_AGE_DAYS
                )
            }
        }

        fuelDao.replaceAllData(
            stations = stations.map { StationEntity.fromDomain(it) },
            prices = prices.map { FuelPriceEntity.fromDomain(it) }
        )

        return SyncHeaders(
            anagraficaEtag = anagraficaEtag,
            anagraficaLastModified = anagraficaLastMod,
            prezziEtag = prezziEtag,
            prezziLastModified = prezziLastMod
        )
    }
}
