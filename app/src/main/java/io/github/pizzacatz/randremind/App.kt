package io.github.pizzacatz.randremind

import android.app.Application
import io.github.pizzacatz.randremind.data.Store
import io.github.pizzacatz.randremind.sched.Engine
import io.github.pizzacatz.randremind.sched.Geo
import io.github.pizzacatz.randremind.sched.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Engine.init(this)
        Engine.launch { refresh(); Geo.sync(this@App) }
    }
}
