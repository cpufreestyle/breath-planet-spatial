package com.spatialfab.app.platform

import android.content.Intent
import android.os.Bundle
import com.pico.spatial.ui.platform.containers.openWindowContainer
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import com.spatialfab.app.HOME_WINDOW_ID

const val EXTRA_AUTO_STAGE = "breath_auto_stage"

internal fun Intent.shouldEnterBreathSpace(): Boolean = getBooleanExtra(EXTRA_AUTO_STAGE, true)

class LaunchActivity : SpatialLaunchActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && !intent.shouldEnterBreathSpace()) {
            openWindowContainer(id = HOME_WINDOW_ID, tag = "home", bundle = intent.extras)
            finish()
        }
    }
}
