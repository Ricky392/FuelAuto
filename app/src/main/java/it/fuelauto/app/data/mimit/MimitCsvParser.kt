package it.fuelauto.app.data.mimit

import it.fuelauto.app.model.FuelType
import it.fuelauto.app.model.StationWithPrice
import java.io.BufferedReader
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class ParsedStation(
    val idImpianto: Long,
    val gestore: String,
    val bandiera: String,
    val tipoImpianto: String,
    val nomeImpianto: String,
    val indirizzo: String,
    val comune: String,
    val provincia: String,
    val lat: Double,
    val lon: Double
)

data class ParsedPrice(
    val idImpianto: Long,
    val fuelType: FuelType,
    val price: Double,
    val isSelf: Boolean,
    val dtComu: String,
    val dtComuEpochMs: Long
)

object MimitCsvParser {

    const val MAX_CACHE_RADIUS_KM = 30.0
    const val MAX_PRICE_AGE_DAYS = 7L

    private const val EARTH_RADIUS_KM = 6371.0
    private val ROME_ZONE: ZoneId = ZoneId.of("Europe/Rome")
    private val DT_FORMAT_FULL: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
    private val DT_FORMAT_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    private val DATE_ONLY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    /**
     * Streams MIMIT `anagrafica_impianti_attivi.csv`, skipping row 1 ("Estrazione del ...")
     * and row 2 (headers), keeping only valid Italian coordinates within [maxRadiusKm].
     */
    fun parseAnagraficaStream(
        reader: BufferedReader,
        centerLat: Double,
        centerLon: Double,
        maxRadiusKm: Double = MAX_CACHE_RADIUS_KM
    ): List<ParsedStation> {
        val result = ArrayList<ParsedStation>(512)
        // Row 1: "Estrazione del YYYY-MM-DD" -> ALWAYS SKIP
        reader.readLine() ?: return emptyList()
        // Row 2: Column headers -> SKIP
        reader.readLine() ?: return emptyList()

        while (true) {
            val line = reader.readLine() ?: break
            if (line.isBlank()) continue
            val parts = line.split("|")
            if (parts.size < 10) continue

            val idImpianto = parts[0].trim().toLongOrNull() ?: continue
            val lat = parts[8].trim().replace(',', '.').toDoubleOrNull() ?: continue
            val lon = parts[9].trim().replace(',', '.').toDoubleOrNull() ?: continue

            if (!isInItalianBoundingBox(lat, lon)) continue
            if (haversineKm(centerLat, centerLon, lat, lon) > maxRadiusKm) continue

            result.add(
                ParsedStation(
                    idImpianto = idImpianto,
                    gestore = cleanText(parts[1]),
                    bandiera = cleanText(parts[2]),
                    tipoImpianto = cleanText(parts[3]),
                    nomeImpianto = cleanText(parts[4]),
                    indirizzo = cleanText(parts[5]),
                    comune = cleanText(parts[6]),
                    provincia = cleanText(parts[7]),
                    lat = lat,
                    lon = lon
                )
            )
        }
        return result
    }

    /**
     * Streams MIMIT `prezzo_alle_8.csv`, skipping row 1 and row 2, keeping only prices
     * for [validStationIds], standard fuels, and communications not older than [maxAgeDays].
     */
    fun parsePrezziStream(
        reader: BufferedReader,
        validStationIds: Set<Long>,
        nowEpochMs: Long = System.currentTimeMillis(),
        maxAgeDays: Long = MAX_PRICE_AGE_DAYS
    ): List<ParsedPrice> {
        if (validStationIds.isEmpty()) return emptyList()

        // Keyed by (idImpianto, fuelType, isSelf) to deduplicate keeping the newest communication
        val deduped = HashMap<Triple<Long, FuelType, Boolean>, ParsedPrice>(validStationIds.size * 2)
        val minAllowedEpochMs = nowEpochMs - maxAgeDays * 86_400_000L

        // Row 1: "Estrazione del YYYY-MM-DD" -> ALWAYS SKIP
        reader.readLine() ?: return emptyList()
        // Row 2: Column headers -> SKIP
        reader.readLine() ?: return emptyList()

        while (true) {
            val line = reader.readLine() ?: break
            if (line.isBlank()) continue
            val parts = line.split("|")
            if (parts.size < 5) continue

            val idImpianto = parts[0].trim().toLongOrNull() ?: continue
            if (idImpianto !in validStationIds) continue

            val fuelType = FuelType.fromMimitName(parts[1]) ?: continue
            val price = parts[2].trim().replace(',', '.').toDoubleOrNull() ?: continue
            if (price <= 0.0 || price > 10.0) continue

            val isSelf = when (parts[3].trim()) {
                "1" -> true
                "0" -> false
                else -> continue
            }

            val dtComuRaw = parts[4].trim()
            val dtComuEpochMs = parseDtComuEpochMs(dtComuRaw) ?: continue
            if (dtComuEpochMs < minAllowedEpochMs) continue

            val key = Triple(idImpianto, fuelType, isSelf)
            val existing = deduped[key]
            if (existing == null || dtComuEpochMs >= existing.dtComuEpochMs) {
                deduped[key] = ParsedPrice(
                    idImpianto = idImpianto,
                    fuelType = fuelType,
                    price = price,
                    isSelf = isSelf,
                    dtComu = dtComuRaw,
                    dtComuEpochMs = dtComuEpochMs
                )
            }
        }
        return deduped.values.toList()
    }

    fun isInItalianBoundingBox(lat: Double, lon: Double): Boolean {
        return lat in 35.0..48.0 && lon in 6.0..19.0
    }

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_KM * c
    }

    fun parseDtComuEpochMs(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return try {
            LocalDateTime.parse(trimmed, DT_FORMAT_FULL)
                .atZone(ROME_ZONE)
                .toInstant()
                .toEpochMilli()
        } catch (_: Exception) {
            try {
                LocalDateTime.parse(trimmed, DT_FORMAT_SHORT)
                    .atZone(ROME_ZONE)
                    .toInstant()
                    .toEpochMilli()
            } catch (_: Exception) {
                try {
                    LocalDate.parse(trimmed, DATE_ONLY_FORMAT)
                        .atStartOfDay(ROME_ZONE)
                        .toInstant()
                        .toEpochMilli()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    /**
     * Filters stations within [radiusKm], applies fuel & self-service rules
     * (automatically including servito prices for Metano and GPL), and sorts strictly by ascending price.
     */
    fun selectAndSortStations(
        stations: List<ParsedStation>,
        prices: List<ParsedPrice>,
        userLat: Double,
        userLon: Double,
        selectedFuel: FuelType,
        selfOnly: Boolean,
        radiusKm: Int
    ): List<StationWithPrice> {
        val pricesByStation = prices
            .asSequence()
            .filter { it.fuelType == selectedFuel }
            .groupBy { it.idImpianto }

        val effectiveSelfOnly = selfOnly && selectedFuel.supportsSelfFilter
        val maxRadius = radiusKm.toDouble()

        return stations.mapNotNull { station ->
            val distanceKm = haversineKm(userLat, userLon, station.lat, station.lon)
            if (distanceKm > maxRadius) return@mapNotNull null

            val stationPrices = pricesByStation[station.idImpianto] ?: return@mapNotNull null
            val selfEntry = stationPrices.filter { it.isSelf }.minByOrNull { it.price }
            val servitoEntry = stationPrices.filter { !it.isSelf }.minByOrNull { it.price }

            val chosenEntry = if (effectiveSelfOnly) {
                selfEntry
            } else {
                listOfNotNull(selfEntry, servitoEntry).minWithOrNull(
                    compareBy<ParsedPrice> { it.price }.thenByDescending { it.isSelf }
                )
            } ?: return@mapNotNull null

            StationWithPrice(
                idImpianto = station.idImpianto,
                gestore = station.gestore,
                bandiera = station.bandiera,
                tipoImpianto = station.tipoImpianto,
                nomeImpianto = station.nomeImpianto,
                indirizzo = station.indirizzo,
                comune = station.comune,
                provincia = station.provincia,
                lat = station.lat,
                lon = station.lon,
                distanceKm = distanceKm,
                activePrice = chosenEntry.price,
                isSelf = chosenEntry.isSelf,
                selfPrice = selfEntry?.price,
                servitoPrice = servitoEntry?.price,
                dtComu = chosenEntry.dtComu
            )
        }.sortedWith(
            compareBy<StationWithPrice> { it.activePrice }.thenBy { it.distanceKm }
        )
    }

    private fun cleanText(value: String): String {
        return value.replace('\t', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
