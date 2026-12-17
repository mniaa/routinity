package app.routinity

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.routinity.model.Importance
import app.routinity.model.TodoItem
import app.routinity.storage.FileStorage
import app.routinity.ui.RoutinityTheme
import java.io.File
import java.io.IOException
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

        // A small synchronous round trip is part of homework 2.
        val showStorageError = BuildConfig.DEBUG && !runStorageDemo()
        setContent {
            RoutinityTheme {
                HelloScreen(showStorageError)
            }
        }
    }

    override fun onDestroy() {
        Timber.tag("MainActivity").d(
            "onDestroy instance=%x changingConfigurations=%s",
            System.identityHashCode(this),
            isChangingConfigurations,
        )
        super.onDestroy()
    }

    private fun runStorageDemo(): Boolean {
        val demoFile = File(filesDir, "homework-2-demo-todos.json")
        val expected = listOf(
            TodoItem(text = getString(R.string.demo_task_read), importance = Importance.NORMAL),
            TodoItem(text = getString(R.string.demo_task_logcat), importance = Importance.HIGH),
        )
        return try {
            val writer = FileStorage(demoFile)
            expected.forEach(writer::add)
            writer.save()

            val reader = FileStorage(demoFile)
            reader.load()
            val restored = reader.items
            if (restored == expected) {
                Timber.tag("MainActivity").i("FileStorage demo verified %d records", restored.size)
                true
            } else {
                Timber.tag("MainActivity").e(
                    "FileStorage demo mismatch: expected %d records, restored %d",
                    expected.size,
                    restored.size,
                )
                false
            }
        } catch (error: IOException) {
            Timber.tag("MainActivity").e(error, "FileStorage demo failed")
            false
        }
    }
}

@Composable
private fun HelloScreen(showStorageError: Boolean = false) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.hello_android),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            if (showStorageError) {
                Text(
                    text = stringResource(R.string.storage_demo_error),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun HelloScreenPreview() {
    RoutinityTheme {
        HelloScreen()
    }
}
