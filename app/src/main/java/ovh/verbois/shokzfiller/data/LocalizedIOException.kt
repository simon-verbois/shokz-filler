package ovh.verbois.shokzfiller.data

import android.content.Context
import androidx.annotation.StringRes
import java.io.IOException

/** An application error with a stable diagnostic message and a localized UI message. */
class LocalizedIOException(
    @StringRes val resource: Int,
    message: String,
    vararg val arguments: Any,
) : IOException(message)

class LocalizedArgumentException(@StringRes val resource: Int, message: String) :
    IllegalArgumentException(message)

fun Throwable.displayMessage(context: Context): String? = when (this) {
    is LocalizedIOException -> context.getString(resource, *arguments)
    is LocalizedArgumentException -> context.getString(resource)
    else -> message
}
