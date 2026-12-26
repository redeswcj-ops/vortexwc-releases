package com.vortexwc.app

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * A text kept as its resource and not as a string: what is on screen follows a change of language.
 *
 * @param quantity for the texts that depend on a count; [id] is then a plural
 */
data class Msg(val id: Int, val args: List<Any>, val quantity: Int?) {
    constructor(@StringRes id: Int, vararg args: Any) : this(id, args.toList(), null)

    /** @param context one that already speaks the chosen language, see [Language.localized] */
    fun text(context: Context): String {
        val values = args.map { if (it is Msg) it.text(context) else it }.toTypedArray()
        return if (quantity == null) {
            context.getString(id, *values)
        } else {
            context.resources.getQuantityString(id, quantity, *values)
        }
    }
}

@Composable
fun Msg.text(): String {
    LocalConfiguration.current // reads it again when the language changes
    return text(LocalContext.current)
}

/** Something failed and there is an explanation ready for the user. */
open class UserError(val msg: Msg, cause: Throwable? = null) : IOException(null, cause)

/** What to tell the user. The message of any other exception is technical and in English. */
internal fun Throwable.explanation(otherwise: Int): Msg = when (this) {
    is UserError -> msg
    is UnknownHostException, is ConnectException, is SocketTimeoutException -> Msg(R.string.error_network)
    else -> Msg(otherwise)
}
