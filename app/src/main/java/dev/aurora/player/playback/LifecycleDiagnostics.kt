package dev.aurora.player.playback

import android.content.Context
import android.os.Process
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Process-independent bounded diagnostic history, without track names or paths. */
object LifecycleDiagnostics {
    private const val TAG = "AURORA_LIFECYCLE"
    private const val LIMIT = 120
    private var context: Context? = null
    private val events = ArrayDeque<String>()
    @Synchronized fun initialize(app: Context) {
        context = app.applicationContext
        events.clear()
        context!!.getSharedPreferences("lifecycle_diagnostics", Context.MODE_PRIVATE).getString("events", "")
            ?.lineSequence()?.filter { it.isNotBlank() }?.takeLastSafe(LIMIT)?.forEach(events::addLast)
    }
    @Synchronized fun record(message: String, error: Throwable? = null) {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())
        val line = "$time pid=${Process.myPid()} $message${error?.let { " error=${it.javaClass.simpleName}: ${it.message}" } ?: ""}"
        if (error == null) Log.i(TAG, line) else Log.e(TAG, line, error)
        events.addLast(line); while (events.size > LIMIT) events.removeFirst()
        context?.getSharedPreferences("lifecycle_diagnostics", Context.MODE_PRIVATE)?.edit()?.putString("events", events.joinToString("\n"))?.apply()
    }
    @Synchronized fun history(): List<String> = events.toList()
    private fun <T> Sequence<T>.takeLastSafe(count: Int): List<T> = toList().takeLast(count)
}
