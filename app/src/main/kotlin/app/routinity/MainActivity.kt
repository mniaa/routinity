package app.routinity

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.routinity.ui.RoutinityTheme
import app.routinity.ui.editor.TaskEditorDemo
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
        setContent { RoutinityTheme { TaskEditorDemo() } }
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
