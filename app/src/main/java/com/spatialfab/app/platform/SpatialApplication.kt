package com.spatialfab.app.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.spatialfab.app.game.RemoteCommands
import com.spatialfab.app.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        RemoteCommands.register(this)
        launch(::mainApp)
    }
}
