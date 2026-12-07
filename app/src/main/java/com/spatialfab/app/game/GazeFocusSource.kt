package com.spatialfab.app.game

import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider.DataListener
import com.pico.spatial.tracking.eye.EyePose
import com.pico.spatial.tracking.eye.EyeTrackingData
import com.pico.spatial.tracking.eye.EyeTrackingProvider

private const val EYE_PERMISSION = "com.picovr.permission.EYE_TRACKING"

internal class GazeFocusSource(private val root: Entity) {
    private data class Sample(val pose: EyePose, val receivedAt: Long)

    @Volatile private var sample: Sample? = null

    @Composable
    fun bind(): () -> Unit {
        val context = LocalContext.current
        var granted by remember(context) {
            mutableStateOf(ContextCompat.checkSelfPermission(context, EYE_PERMISSION) == PackageManager.PERMISSION_GRANTED)
        }
        var requested by remember { mutableStateOf(false) }
        var permission by remember { mutableStateOf<ActivityResultLauncher<String>?>(null) }
        DisposableEffect(context) {
            val launcher = (context as? ComponentActivity)?.activityResultRegistry?.register(
                EYE_PERMISSION,
                ActivityResultContracts.RequestPermission(),
            ) { accepted ->
                granted = accepted
                Log.i("BREATH_", "EYE_PERMISSION granted=$accepted")
            }
            permission = launcher
            onDispose { launcher?.unregister() }
        }
        if (granted) {
            DisposableEffect(this) {
                val provider = EyeTrackingProvider()
                val listener = DataListener<EyeTrackingData> { data ->
                    val pose = data.eyePose
                    sample = if (pose.position.isFinite() && pose.rotation.isFinite() && pose.rotation.length() > 0.5f) {
                        Sample(pose, SystemClock.elapsedRealtime())
                    } else null
                }
                val result = provider.start()
                provider.addListener(listener)
                Log.i("BREATH_", "EYE_PROVIDER result=$result support=${provider.supportState}")
                onDispose {
                    provider.removeListener(listener)
                    provider.stop()
                    sample = null
                }
            }
        }
        return {
            if (!granted && !requested) {
                permission?.let {
                    requested = true
                    it.launch(EYE_PERMISSION)
                }
            }
        }
    }

    fun currentRay(now: Long): AimRay? {
        val pose = sample?.takeIf { now - it.receivedAt <= 250L }?.pose ?: return null
        return AimRay(
            root.convertPositionFrom(pose.position, null),
            root.convertRotationFrom(pose.rotation, null).rotateVector(Vector3.BACK),
        )
    }
}
