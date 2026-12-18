package app.routinity

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModelProvider
import app.routinity.ui.RoutinityTheme
import app.routinity.ui.RoutinityApp
import app.routinity.tasks.TaskListViewModel
import timber.log.Timber

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        Timber.tag("MainActivity").d("onCreate instance=%x", System.identityHashCode(this))
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val graph = (application as RoutinityApplication).graph
        val tasks = ViewModelProvider(this, graph.viewModelFactory)[TaskListViewModel::class.java]
        setContent { RoutinityTheme { RoutinityApp(tasks.store) } }
    }

    override fun onDestroy() {
        Timber.tag("MainActivity").d(
            "onDestroy instance=%x changingConfigurations=%s",
            System.identityHashCode(this),
            isChangingConfigurations,
        )
        super.onDestroy()
    }
}
