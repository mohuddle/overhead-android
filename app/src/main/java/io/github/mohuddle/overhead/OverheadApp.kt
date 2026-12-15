package io.github.mohuddle.overhead

import android.app.Application
import io.github.mohuddle.overhead.data.OverheadStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class OverheadApp : Application() {
    lateinit var store: OverheadStore
        private set

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        store = OverheadStore.create(this)
    }
}
