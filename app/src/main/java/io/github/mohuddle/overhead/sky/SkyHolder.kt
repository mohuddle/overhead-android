package io.github.mohuddle.overhead.sky

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SkyHolder {
    private val state = MutableStateFlow(emptySky())
    val sky: StateFlow<SkyState> = state.asStateFlow()

    fun publish(sky: SkyState) {
        // Skip identical snapshots so Compose/collectors do not recompose on a no-op poll.
        if (state.value == sky) return
        state.value = sky
    }
}
