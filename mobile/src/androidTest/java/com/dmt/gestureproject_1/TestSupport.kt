package com.dmt.gestureproject_1

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.Sample
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

/**
 * Helpers for the instrumented tests. They run inside the app's own process, so every test gets its own
 * temporary template directory and preferences file and never touches the user's recorded templates.
 */
object TestSupport {

    val app: Application get() = ApplicationProvider.getApplicationContext()

    fun string(id: Int, vararg args: Any): String = app.getString(id, *args)

    /** A fresh, empty directory under the app's cache, deleted with [cleanUp]. */
    fun tempDir(): File = File(app.cacheDir, "test-${UUID.randomUUID()}").apply { mkdirs() }

    fun isolatedStore(dir: File = tempDir()) = TemplateStore(app, recordedDir = dir, exportDir = File(dir, "export"))

    private val createdPrefs = mutableMapOf<String, SharedPreferences>()

    fun isolatedPrefs(): SharedPreferences {
        val name = "test-${UUID.randomUUID()}"
        return app.getSharedPreferences(name, Context.MODE_PRIVATE).also { synchronized(createdPrefs) { createdPrefs[name] = it } }
    }

    fun isolatedViewModel(store: TemplateStore = isolatedStore(), prefs: SharedPreferences = isolatedPrefs()) =
        GestureViewModel(app, store, prefs)

    fun cleanUp() {
        app.cacheDir.listFiles { f -> f.name.startsWith("test-") }?.forEach { it.deleteRecursively() }
        synchronized(createdPrefs) {
            createdPrefs.forEach { (name, prefs) ->
                // commit() runs after any pending apply() from the ViewModel, so nothing recreates the file afterwards
                prefs.edit().clear().commit()
                app.deleteSharedPreferences(name)
            }
            createdPrefs.clear()
        }
        GestureRepository.reset()
    }

    /** A wrist circle as the watch records it: 100 Hz, 0.8 s, gravity on z, plus a little drift so it isn't periodic. */
    fun circleCapture(radius: Double = 8.0): GestureCapture {
        val accel = List(80) { i ->
            val phase = 2 * Math.PI * (i / 100.0) / 0.75
            Sample(1_000_000_000L + i * 10_000_000L, (radius * cos(phase)).toFloat(), (radius * sin(phase) + i * 0.01).toFloat(), 9.81f)
        }
        return GestureCapture(mapOf(Channel.ACCELEROMETER to accel))
    }

    /** Waits (up to 5 s) for the ViewModel state to satisfy [predicate]. */
    fun GestureViewModel.awaitState(predicate: (MobileUiState) -> Boolean): MobileUiState =
        runBlocking { withTimeout(5_000) { uiState.first(predicate) } }
}
