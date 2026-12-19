package dev.cardiag.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Reads a value again every [everyMs], but only while the screen can be seen. */
@Composable
fun <T> ticking(everyMs: Long, vararg keys: Any?, read: () -> T): State<T> {
    val owner = LocalLifecycleOwner.current
    return produceState(read(), owner, *keys) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { value = read(); delay(everyMs) } }
    }
}
