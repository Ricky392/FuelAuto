package it.fuelauto.app

import android.app.Application
import it.fuelauto.app.data.local.FuelDatabase
import it.fuelauto.app.data.mimit.MimitRepository
import it.fuelauto.app.data.preferences.UserPreferencesRepository
import it.fuelauto.app.location.LocationHelper
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class FuelAutoApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(application: Application) {
    val database: FuelDatabase by lazy { FuelDatabase.create(application) }
    val preferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(application)
    }
    val locationHelper: LocationHelper by lazy { LocationHelper(application) }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    val mimitRepository: MimitRepository by lazy {
        MimitRepository(
            fuelDao = database.fuelDao(),
            preferencesRepository = preferencesRepository,
            okHttpClient = okHttpClient
        )
    }
}
