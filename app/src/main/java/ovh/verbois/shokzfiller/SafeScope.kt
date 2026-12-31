package ovh.verbois.shokzfiller

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.plus

/**
 * A main-thread scope where an unforeseen failure ends its own task, not the application: it is
 * logged and said on screen. Tasks still report the failures they expect themselves.
 */
fun safeScope(context: () -> Context): CoroutineScope =
    MainScope() +
        CoroutineExceptionHandler { _, error ->
            Log.e("ShokzFiller", "A task failed", error)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context(), R.string.the_operation_failed, Toast.LENGTH_LONG).show()
            }
        }
