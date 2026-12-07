package it.fuelauto.app.model

import java.util.Locale

/**
 * Standard fuel types normalized from MIMIT Open Data.
 */
enum class FuelType(
    val displayName: String,
    val shortName: String,
    val mimitName: String,
    val supportsSelfFilter: Boolean
) {
    BENZINA("Benzina", "Benzina", "benzina", true),
    DIESEL("Diesel", "Diesel", "gasolio", true),
    METANO("Metano", "Metano", "metano", false),
    GPL("GPL", "GPL", "gpl", false);

    fun next(): FuelType {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromMimitName(raw: String): FuelType? {
            val normalized = raw.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.mimitName == normalized }
        }

        fun fromStorageKey(key: String?): FuelType {
            return entries.firstOrNull { it.name == key } ?: BENZINA
        }
    }
}

/**
 * Domain model representing a fuel station matched with prices for the selected fuel type.
 */
data class StationWithPrice(
    val idImpianto: Long,
    val gestore: String,
    val bandiera: String,
    val tipoImpianto: String,
    val nomeImpianto: String,
    val indirizzo: String,
    val comune: String,
    val provincia: String,
    val lat: Double,
    val lon: Double,
    val distanceKm: Double,
    val activePrice: Double,
    val isSelf: Boolean,
    val selfPrice: Double?,
    val servitoPrice: Double?,
    val dtComu: String
) {
    val displayBrandAndName: String
        get() {
            val cleanBrand = bandiera.trim()
            val cleanName = nomeImpianto.trim()
            return when {
                cleanBrand.isNotEmpty() && cleanName.isNotEmpty() -> "$cleanBrand • $cleanName"
                cleanBrand.isNotEmpty() -> cleanBrand
                cleanName.isNotEmpty() -> cleanName
                else -> "Distributore #$idImpianto"
            }
        }

    val fullAddress: String
        get() = listOf(indirizzo.trim(), comune.trim(), provincia.trim())
            .filter { it.isNotEmpty() }
            .joinToString(", ")

    val modeLabel: String
        get() = if (isSelf) "Self" else "Servito"

    fun formattedPrice(price: Double = activePrice): String =
        String.format(Locale.ITALY, "%.3f €", price)
}

enum class ThemeMode(
    val displayName: String,
    val description: String
) {
    SYSTEM("Segui tema del telefono", "Usa automaticamente il tema chiaro o scuro di sistema"),
    LIGHT("Chiaro", "Interfaccia sempre con sfondo chiaro"),
    DARK("Scuro", "Interfaccia sempre con sfondo scuro");

    companion object {
        fun fromStorageKey(key: String?): ThemeMode {
            return entries.firstOrNull { it.name == key } ?: SYSTEM
        }
    }
}

data class UserPreferences(
    val selectedFuel: FuelType = FuelType.BENZINA,
    val selfOnly: Boolean = true,
    val radiusKm: Int = DEFAULT_RADIUS_KM,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val lastLat: Double = DEFAULT_FALLBACK_LAT,
    val lastLon: Double = DEFAULT_FALLBACK_LON,
    val lastSyncEpochMs: Long = 0L,
    val anagraficaEtag: String? = null,
    val anagraficaLastModified: String? = null,
    val prezziEtag: String? = null,
    val prezziLastModified: String? = null
) {
    companion object {
        const val MIN_RADIUS_KM = 2
        const val MAX_RADIUS_KM = 10
        const val DEFAULT_RADIUS_KM = 6
        const val DEFAULT_FALLBACK_LAT = 45.5950
        const val DEFAULT_FALLBACK_LON = 8.9150
    }
}

data class SyncStatus(
    val isSyncing: Boolean = false,
    val lastSyncEpochMs: Long = 0L,
    val lastError: String? = null
)
