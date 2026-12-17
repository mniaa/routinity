package app.routinity

import android.app.Application
import timber.log.Timber

class RoutinityApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
    }
}
