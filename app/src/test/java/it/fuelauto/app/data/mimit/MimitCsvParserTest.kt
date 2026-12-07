package it.fuelauto.app.data.mimit

import it.fuelauto.app.model.FuelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.StringReader
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MimitCsvParserTest {

    private val legnanoLat = 45.5950
    private val legnanoLon = 8.9150
    private val nowMs = Instant.parse("2026-12-06T09:00:00Z").toEpochMilli()

    private fun formatDaysAgo(daysAgo: Long): String {
        val dt = Instant.ofEpochMilli(nowMs - daysAgo * 86_400_000L)
            .atZone(ZoneId.of("Europe/Rome"))
            .toLocalDateTime()
        return dt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"))
    }

    @Test
    fun `parseAnagraficaStream skips row 1 and row 2, filters bounding box and 30km radius`() {
        val csv = """
            Estrazione del 2026-12-05
            idImpianto|Gestore|Bandiera|Tipo Impianto|Nome Impianto|Indirizzo|Comune|Provincia|Latitudine|Longitudine
            101|Rossi Srl|Agip Eni|Stradale|Legnano Centro|Via Roma 1|Legnano|MI|45.5960|8.9160
            102|Bianchi Srl|Q8|Stradale|Busto Arsizio|Corso Italia 5|Busto Arsizio|VA|45.6120|8.8510
            103|Lontano Srl|IP|Stradale|Roma Nord|Via Salaria 10|Roma|RM|41.9500|12.5100
            104|Estero Srl|Shell|Stradale|Fuori Italia|Rue 1|Paris|FR|48.8566|2.3522
            105|Invalido Srl|Tamoil|Stradale|Senza Coord|Via X|Milano|MI|NULL|8.9000
        """.trimIndent()

        val stations = MimitCsvParser.parseAnagraficaStream(
            reader = BufferedReader(StringReader(csv)),
            centerLat = legnanoLat,
            centerLon = legnanoLon,
            maxRadiusKm = 30.0
        )

        assertEquals(2, stations.size)
        assertEquals(listOf(101L, 102L), stations.map { it.idImpianto })
        assertEquals("Agip Eni", stations[0].bandiera)
    }

    @Test
    fun `parsePrezziStream skips row 1, normalizes standard fuels only, and discards prices older than 7 days`() {
        val freshDate = formatDaysAgo(1)
        val staleDate = formatDaysAgo(8)

        val csv = """
            Estrazione del 2026-12-05
            idImpianto|descCarburante|prezzo|isSelf|dtComu
            101|Benzina|1.819|1|$freshDate
            101|Benzina Special 100|2.099|1|$freshDate
            101|Gasolio|1.729|1|$freshDate
            101|Blue Diesel|1.899|0|$freshDate
            101|Metano|1.399|0|$freshDate
            101|GPL|0.719|0|$freshDate
            102|Benzina|1.799|1|$staleDate
            999|Benzina|1.500|1|$freshDate
        """.trimIndent()

        val prices = MimitCsvParser.parsePrezziStream(
            reader = BufferedReader(StringReader(csv)),
            validStationIds = setOf(101L, 102L),
            nowEpochMs = nowMs,
            maxAgeDays = 7L
        )

        assertEquals(4, prices.size)
        assertEquals(
            setOf(FuelType.BENZINA, FuelType.DIESEL, FuelType.METANO, FuelType.GPL),
            prices.map { it.fuelType }.toSet()
        )
        assertNull(FuelType.fromMimitName("Benzina Special 100"))
        assertNull(FuelType.fromMimitName("Blue Diesel"))
    }

    @Test
    fun `selectAndSortStations enforces selfOnly for Benzina but includes servito for Metano and GPL`() {
        val freshDate = formatDaysAgo(0)
        val stations = listOf(
            ParsedStation(1, "G1", "Eni", "Stradale", "Station A", "Via 1", "Legnano", "MI", 45.5960, 8.9160),
            ParsedStation(2, "G2", "Q8", "Stradale", "Station B", "Via 2", "Legnano", "MI", 45.5970, 8.9170),
            ParsedStation(3, "G3", "IP", "Stradale", "Station C", "Via 3", "Milano", "MI", 45.4642, 9.1900) // ~26km away
        )
        val prices = listOf(
            ParsedPrice(1, FuelType.BENZINA, 1.859, isSelf = false, dtComu = freshDate, dtComuEpochMs = nowMs),
            ParsedPrice(2, FuelType.BENZINA, 1.799, isSelf = true, dtComu = freshDate, dtComuEpochMs = nowMs),
            ParsedPrice(1, FuelType.BENZINA, 1.759, isSelf = true, dtComu = freshDate, dtComuEpochMs = nowMs),
            ParsedPrice(1, FuelType.GPL, 0.729, isSelf = false, dtComu = freshDate, dtComuEpochMs = nowMs),
            ParsedPrice(2, FuelType.GPL, 0.699, isSelf = false, dtComu = freshDate, dtComuEpochMs = nowMs),
            ParsedPrice(3, FuelType.BENZINA, 1.499, isSelf = true, dtComu = freshDate, dtComuEpochMs = nowMs)
        )

        // Benzina with selfOnly=true within 6 km: Station 3 excluded by radius, Station 1 cheapest (1.759)
        val benzinaSelf = MimitCsvParser.selectAndSortStations(
            stations = stations,
            prices = prices,
            userLat = legnanoLat,
            userLon = legnanoLon,
            selectedFuel = FuelType.BENZINA,
            selfOnly = true,
            radiusKm = 6
        )
        assertEquals(2, benzinaSelf.size)
        assertEquals(1L, benzinaSelf[0].idImpianto)
        assertEquals(1.759, benzinaSelf[0].activePrice, 0.0001)
        assertTrue(benzinaSelf[0].isSelf)
        assertEquals(2L, benzinaSelf[1].idImpianto)
        assertEquals(1.799, benzinaSelf[1].activePrice, 0.0001)

        // GPL with selfOnly=true STILL shows servito prices (isSelf=0) and sorts ascending
        val gplStations = MimitCsvParser.selectAndSortStations(
            stations = stations,
            prices = prices,
            userLat = legnanoLat,
            userLon = legnanoLon,
            selectedFuel = FuelType.GPL,
            selfOnly = true,
            radiusKm = 6
        )
        assertEquals(2, gplStations.size)
        assertEquals(2L, gplStations[0].idImpianto)
        assertEquals(0.699, gplStations[0].activePrice, 0.0001)
        assertFalse(gplStations[0].isSelf)
        assertEquals(1L, gplStations[1].idImpianto)
        assertEquals(0.729, gplStations[1].activePrice, 0.0001)
    }

    @Test
    fun `haversineKm computes accurate distance between Legnano and Milano`() {
        val km = MimitCsvParser.haversineKm(45.5950, 8.9150, 45.4642, 9.1900)
        assertTrue("Expected ~25-27 km, got $km", km in 24.0..28.0)
    }
}
