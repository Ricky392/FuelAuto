package it.fuelauto.app.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import it.fuelauto.app.data.mimit.ParsedPrice
import it.fuelauto.app.data.mimit.ParsedStation
import it.fuelauto.app.model.FuelType
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "stations")
data class StationEntity(
    @androidx.room.PrimaryKey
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
) {
    fun toDomain(): ParsedStation = ParsedStation(
        idImpianto = idImpianto,
        gestore = gestore,
        bandiera = bandiera,
        tipoImpianto = tipoImpianto,
        nomeImpianto = nomeImpianto,
        indirizzo = indirizzo,
        comune = comune,
        provincia = provincia,
        lat = lat,
        lon = lon
    )

    companion object {
        fun fromDomain(s: ParsedStation): StationEntity = StationEntity(
            idImpianto = s.idImpianto,
            gestore = s.gestore,
            bandiera = s.bandiera,
            tipoImpianto = s.tipoImpianto,
            nomeImpianto = s.nomeImpianto,
            indirizzo = s.indirizzo,
            comune = s.comune,
            provincia = s.provincia,
            lat = s.lat,
            lon = s.lon
        )
    }
}

@Entity(
    tableName = "fuel_prices",
    primaryKeys = ["idImpianto", "fuelType", "isSelf"]
)
data class FuelPriceEntity(
    val idImpianto: Long,
    val fuelType: FuelType,
    val price: Double,
    val isSelf: Boolean,
    val dtComu: String,
    val dtComuEpochMs: Long
) {
    fun toDomain(): ParsedPrice = ParsedPrice(
        idImpianto = idImpianto,
        fuelType = fuelType,
        price = price,
        isSelf = isSelf,
        dtComu = dtComu,
        dtComuEpochMs = dtComuEpochMs
    )

    companion object {
        fun fromDomain(p: ParsedPrice): FuelPriceEntity = FuelPriceEntity(
            idImpianto = p.idImpianto,
            fuelType = p.fuelType,
            price = p.price,
            isSelf = p.isSelf,
            dtComu = p.dtComu,
            dtComuEpochMs = p.dtComuEpochMs
        )
    }
}

data class StationWithPricesRelation(
    @Embedded val station: StationEntity,
    @Relation(
        parentColumn = "idImpianto",
        entityColumn = "idImpianto"
    )
    val prices: List<FuelPriceEntity>
)

class FuelTypeConverter {
    @TypeConverter
    fun fromFuelType(value: FuelType): String = value.name

    @TypeConverter
    fun toFuelType(value: String): FuelType = FuelType.fromStorageKey(value)
}

@Dao
interface FuelDao {
    @Transaction
    @Query("SELECT * FROM stations")
    fun observeAllStationsWithPrices(): Flow<List<StationWithPricesRelation>>

    @Transaction
    @Query("SELECT * FROM stations")
    suspend fun getAllStationsWithPrices(): List<StationWithPricesRelation>

    @Query("SELECT COUNT(*) FROM stations")
    suspend fun getStationCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStations(stations: List<StationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrices(prices: List<FuelPriceEntity>)

    @Query("DELETE FROM fuel_prices")
    suspend fun deleteAllPrices()

    @Query("DELETE FROM stations")
    suspend fun deleteAllStations()

    @Transaction
    suspend fun replaceAllData(
        stations: List<StationEntity>,
        prices: List<FuelPriceEntity>
    ) {
        deleteAllPrices()
        deleteAllStations()
        insertStations(stations)
        insertPrices(prices)
    }
}

@Database(
    entities = [StationEntity::class, FuelPriceEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(FuelTypeConverter::class)
abstract class FuelDatabase : RoomDatabase() {
    abstract fun fuelDao(): FuelDao

    companion object {
        fun create(context: Context): FuelDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                FuelDatabase::class.java,
                "fuel_auto.db"
            ).build()
        }
    }
}
