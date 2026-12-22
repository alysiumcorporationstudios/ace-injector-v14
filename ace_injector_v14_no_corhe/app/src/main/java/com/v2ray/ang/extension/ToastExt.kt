package com.v2ray.ang.extension

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast

// ACE: upstream routes every toast through AppNotificationManager (a coroutine
// SharedFlow collected by v2rayNG's Compose UI). Ace Injector has no Compose
// layer, so the dispatcher below shows plain Android toasts on the main
// thread instead. All function signatures are unchanged, so every copied
// caller keeps working unmodified.

private val MAIN_LOOPER_HANDLER = Handler(Looper.getMainLooper())

private fun Context.dispatchToast(message: CharSequence, long: Boolean) {
    val ctx = this
    MAIN_LOOPER_HANDLER.post {
        try {
            Toast.makeText(ctx.applicationContext, message,
                if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }
}

/**
 * Shows a toast message with the given resource ID.
 */
fun Context.toast(message: Int, long: Boolean = false) {
    dispatchToast(getString(message), long)
}

/**
 * Shows a toast message with the given text.
 */
fun Context.toast(message: CharSequence, long: Boolean = false) {
    dispatchToast(message, long)
}

/**
 * Shows a success toast message with the given resource ID.
 */
fun Context.toastSuccess(message: Int, long: Boolean = false) {
    dispatchToast(getString(message), long)
}

/**
 * Shows a success toast message with the given text.
 */
fun Context.toastSuccess(message: CharSequence, long: Boolean = false) {
    dispatchToast(message, long)
}

/**
 * Shows an error toast message with the given resource ID.
 */
fun Context.toastError(message: Int, long: Boolean = false) {
    dispatchToast(getString(message), long)
}

/**
 * Shows an error toast message with the given text.
 */
fun Context.toastError(message: CharSequence, long: Boolean = false) {
    dispatchToast(message, long)
}

/**
 * Shows an info toast message with the given resource ID.
 */
fun Context.toastInfo(message: Int, long: Boolean = false) {
    dispatchToast(getString(message), long)
}

/**
 * Shows an info toast message with the given text.
 */
fun Context.toastInfo(message: CharSequence, long: Boolean = false) {
    dispatchToast(message, long)
}

/**
 * App notification helper methods (kept for upstream API compatibility;
 * type is ignored and the message is shown as a normal toast).
 */
fun Context.showNotification(
    message: CharSequence,
    @Suppress("UNUSED_PARAMETER") type: Int = 0
) {
    dispatchToast(message, false)
}
