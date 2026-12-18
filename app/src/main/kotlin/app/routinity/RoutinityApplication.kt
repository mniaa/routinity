package app.routinity

import android.app.Application
import java.io.File
import java.time.Clock
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import timber.log.Timber

class RoutinityApplication : Application() {
    private val taskScope = CoroutineScope(Job() + Dispatchers.Default + CoroutineName("ApplicationTasks"))
    internal lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        graph = AppGraph(File(filesDir, "todos.json"), Dispatchers.IO, Clock.systemUTC(), taskScope)
    }

    override fun onTerminate() {
        taskScope.cancel()
        super.onTerminate()
    }
}
