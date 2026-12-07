package it.fuelauto.app.car

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import it.fuelauto.app.R
import it.fuelauto.app.model.FuelType
import it.fuelauto.app.model.StationWithPrice
import java.util.Locale

class StationDetailScreen(
    carContext: CarContext,
    private val station: StationWithPrice,
    private val fuelType: FuelType
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val priceSummary = buildList {
            station.selfPrice?.let {
                add("Self-Service: ${station.formattedPrice(it)}")
            }
            station.servitoPrice?.let {
                add("Servito: ${station.formattedPrice(it)}")
            }
        }.ifEmpty {
            listOf("${station.modeLabel}: ${station.formattedPrice()}")
        }.joinToString("  |  ")

        val distanceFormatted = String.format(Locale.ITALY, "%.1f km", station.distanceKm)

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle("${fuelType.displayName}: ${station.formattedPrice()}")
                    .addText(priceSummary)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(station.fullAddress.ifBlank { "Indirizzo non disponibile" })
                    .addText("Distanza: $distanceFormatted • Impianto ${station.tipoImpianto.ifBlank { "Stradale" }}")
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("Comunicazione MIMIT: ${station.dtComu}")
                    .addText("Gestore: ${station.gestore.ifBlank { station.bandiera }}")
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Vai a")
                    .setFlags(Action.FLAG_PRIMARY)
                    .setBackgroundColor(CarColor.GREEN)
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_navigation)
                        ).build()
                    )
                    .setOnClickListener { navigateToStation() }
                    .build()
            )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle(station.displayBrandAndName)
            .setHeaderAction(Action.BACK)
            .build()
    }

    private fun navigateToStation() {
        val uri = Uri.parse(
            "geo:0,0?q=${station.lat},${station.lon}(${Uri.encode(station.displayBrandAndName)})"
        )
        val intent = Intent(CarContext.ACTION_NAVIGATE, uri)
        try {
            carContext.startCarApp(intent)
        } catch (_: Exception) {
            CarToast.makeText(
                carContext,
                "Impossibile avviare Google Maps",
                CarToast.LENGTH_SHORT
            ).show()
        }
    }
}
