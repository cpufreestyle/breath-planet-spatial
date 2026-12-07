package com.spatialfab.app.game

import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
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
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.platform.HandController
import com.pico.spatial.tracking.DataProvider.DataListener
import com.pico.spatial.tracking.controller.ControllerTrackingData
import com.pico.spatial.tracking.controller.ControllerTrackingProvider
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hand.HandJoint

private const val HAND_TRACKING_PERMISSION = "com.picovr.permission.HAND_TRACKING"

/** 射线起点与方向。 */
data class PointerPose(val position: Vector3, val direction: Vector3, val rotation: Quat)

/**
 * 输入源抽象。
 *
 * 任务书要求「把输入拆开，不要绑死在某个输入 SDK」。两个实现：
 *  - [ClickPointerSource]：planar 容器内的 Compose 点击，模拟器 100% 可用，M1/M2 默认。
 *  - [RayPointerSource]：FullSpace 下的手柄/手势射线（真机用）。
 */
interface IPointerSource {
    /** 当前射线起点与方向；用不到射线的实现返回 null。 */
    fun currentPose(): PointerPose?
    /** 供 UI 显示当前输入模式。 */
    val label: String
}

/**
 * 模拟器与 planar 容器专用的点击输入源。
 *
 * Spatial SDK 的 `ControllerTrackingProvider` / `HandTrackingProvider` 都标注 `@RequiredFullSpace`，
 * 在 planar 容器里拿不到数据；Compose 点击在任何容器都能工作，所以它是默认实现。
 */
class ClickPointerSource : IPointerSource {
    override val label: String = "点击"

    private var confirmed = false

    override fun currentPose(): PointerPose? = null

    fun consumeConfirm(): Boolean {
        val v = confirmed
        confirmed = false
        return v
    }

    /** 由 UI 的 onClick 调用。 */
    fun onClick() {
        confirmed = true
    }
}

/**
 * FullSpace 手柄 / 手势射线源（真机与模拟器 Stage 用）。
 *
 * 位姿只驱动手持显示。真机确认由 SpatialView 的系统点击事件决定，
 * 不用 HandAim 再做一次命中，否则会覆盖系统注视高亮选中的实体。
 */
class RayPointerSource(private val referenceEntity: Entity) : IPointerSource {
    override val label: String = "空间点选"

    private data class PoseSample(val position: Vector3, val rotation: Quat, val receivedAtMs: Long)
    internal data class ContactProbe(val key: String, val position: Vector3, val radius: Float, val controller: HandController? = null)
    internal enum class HandSide { Left, Right }
    private data class HandSample(
        val palm: PoseSample?,
        val tips: List<Pair<HandJoint.Index, Vector3>>,
        val pinchAt: Long?,
        val pinchStrength: Float?,
    )
    private data class HandProbes(val left: HandSample, val right: HandSample, val at: Long) {
        operator fun get(side: HandSide) = if (side == HandSide.Left) left else right
    }
    private data class ControllerProbes(val left: PoseSample?, val right: PoseSample?)

    @Volatile private var handProbes: HandProbes? = null
    @Volatile private var controllerProbes = ControllerProbes(null, null)
    private val handPose get() = handProbes.let { it?.right?.palm.fresh() ?: it?.left?.palm.fresh() }
    private val controllerPose get() = controllerProbes.let { it.right.fresh() ?: it.left.fresh() }

    @Composable
    fun bind() {
        val context = LocalContext.current
        var handTrackingGranted by remember {
            mutableStateOf(
                ContextCompat.checkSelfPermission(context, HAND_TRACKING_PERMISSION) ==
                    PackageManager.PERMISSION_GRANTED,
            )
        }
        DisposableEffect(context) {
            val request = if (!handTrackingGranted && context is ComponentActivity) {
                context.activityResultRegistry.register(
                    HAND_TRACKING_PERMISSION,
                    ActivityResultContracts.RequestPermission(),
                ) { handTrackingGranted = it }.also { it.launch(HAND_TRACKING_PERMISSION) }
            } else null
            onDispose { request?.unregister() }
        }
        if (handTrackingGranted) bindHandTracking()
        bindControllerTracking()
    }

    @Composable
    private fun bindHandTracking() {
        val handProvider = remember { HandTrackingProvider() }
        val handListener = remember {
            DataListener<HandTrackingData> { data ->
                val at = SystemClock.elapsedRealtime()
                fun sample(side: HandSide): HandSample {
                    val hand = if (side == HandSide.Left) data.left else data.right
                    val pinch = if (side == HandSide.Left) data.leftPinch else data.rightPinch
                    val palm = hand?.joint(HandJoint.Index.PALM)?.let { samplePose(it.position, it.rotation) }
                    val tips = hand?.handJoints.orEmpty().mapNotNull { joint ->
                        if ((joint.index == HandJoint.Index.INDEX_TIP || joint.index == HandJoint.Index.THUMB_TIP) &&
                            joint.position.isFinite()) joint.index to joint.position else null
                    }
                    val pinchStrength = pinch?.takeIf { it.isReady }?.pinchValue
                    val pinchAt = if (pinchStrength != null && pinchStrength >= 0.75f) at
                        else handProbes?.get(side)?.pinchAt?.takeIf { palm != null }
                    return HandSample(palm, tips, pinchAt, pinchStrength)
                }
                handProbes = HandProbes(sample(HandSide.Left), sample(HandSide.Right), at)
            }
        }
        DisposableEffect(handProvider) {
            handProvider.start()
            handProvider.addListener(handListener)
            onDispose {
                handProvider.removeListener(handListener)
                handProvider.stop()
                handProbes = null
            }
        }
    }

    @Composable
    private fun bindControllerTracking() {
        val controllerProvider = remember { ControllerTrackingProvider() }
        val controllerListener = remember {
            DataListener<ControllerTrackingData> { data ->
                controllerProbes = ControllerProbes(
                    data.left?.let { samplePose(it.position, it.rotation) },
                    data.right?.let { samplePose(it.position, it.rotation) },
                )
            }
        }
        DisposableEffect(controllerProvider) {
            controllerProvider.start()
            controllerProvider.addListener(controllerListener)
            onDispose {
                controllerProvider.removeListener(controllerListener)
                controllerProvider.stop()
                controllerProbes = ControllerProbes(null, null)
            }
        }
    }

    private fun samplePose(position: Vector3, rotation: Quat): PoseSample? =
        if (position.isFinite() && rotation.isFinite()) PoseSample(position, rotation, SystemClock.elapsedRealtime()) else null

    private fun PoseSample?.fresh() = this?.takeIf { SystemClock.elapsedRealtime() - it.receivedAtMs <= POSE_TIMEOUT_MS }

    private fun PoseSample.local(): PointerPose {
        val localRotation = referenceEntity.convertRotationFrom(rotation, null)
        return PointerPose(referenceEntity.convertPositionFrom(position, null), localRotation.rotateVector(Vector3.BACK), localRotation)
    }

    override fun currentPose(): PointerPose? = (handPose.fresh() ?: controllerPose.fresh())?.local()

    internal fun carryAnchor(hand: HandSide? = null, controller: HandController? = null): Vector3? = when {
        hand != null -> handProbes?.get(hand)?.palm.fresh()
        controller == HandController.Left -> controllerProbes.left.fresh()
        controller == HandController.Right -> controllerProbes.right.fresh()
        else -> handPose ?: controllerPose
    }?.let {
        referenceEntity.convertPositionFrom(it.position, null) + Vector3(0f, 0.045f, 0f)
    }

    fun controllerRay(): AimRay? = controllerPose.fresh()?.local()?.let { AimRay(it.position, it.direction) }

    internal fun activeController(): HandController? = controllerProbes.let {
        when {
            it.right.fresh() != null -> HandController.Right
            it.left.fresh() != null -> HandController.Left
            else -> null
        }
    }

    internal fun contactProbes(now: Long): List<ContactProbe> = buildList {
        val hands = handProbes?.takeIf { now - it.at <= POSE_TIMEOUT_MS }
        HandSide.entries.forEach { side ->
            val hand = hands?.get(side) ?: return@forEach
            // 手也带上左右手柄通道：碰到家具时能触发对应侧的手部/手柄震动
            val sideController = if (side == HandSide.Left) HandController.Left else HandController.Right
            hand.palm?.let {
                add(ContactProbe("hand:$side", referenceEntity.convertPositionFrom(it.position, null), 0.027f, sideController))
            }
            hand.tips.forEach { (joint, position) ->
                add(ContactProbe("tip:$side:$joint", referenceEntity.convertPositionFrom(position, null), 0.010f, sideController))
            }
        }
        val controllers = controllerProbes
        controllers.left.fresh()?.let { add(ContactProbe("controller:left", it.local().position, 0.035f, HandController.Left)) }
        controllers.right.fresh()?.let { add(ContactProbe("controller:right", it.local().position, 0.035f, HandController.Right)) }
    }

    internal fun pinchingHand(now: Long): HandSide? {
        val hands = handProbes?.takeIf { now - it.at <= POSE_TIMEOUT_MS } ?: return null
        val pinching = pinchingSides(now)
        return when {
            pinching.size == 1 -> pinching.first()
            // 两只手都捏着时跟更用力那只，别让物品在两手之间乱跳
            pinching.size > 1 -> pinching.maxByOrNull { hands[it].pinchStrength ?: 0f }
            else -> HandSide.entries.singleOrNull { hands[it].palm != null }
        }
    }

    /** 此刻真正捏住的两只手；左右手都能拿放的基础。 */
    internal fun pinchingSides(now: Long): List<HandSide> {
        val hands = handProbes?.takeIf { now - it.at <= POSE_TIMEOUT_MS } ?: return emptyList()
        return HandSide.entries.filter { side ->
            val hand = hands[side]
            hand.palm != null && (hand.pinchStrength ?: 0f) >= PINCH_LEVEL &&
                hand.pinchAt?.let { now - it <= PINCH_TIMEOUT_MS } == true
        }
    }

    /** 当前最强的捏合力度（0..1），用来做「注视 + 捏合」的自定义拾取。 */
    internal fun pinchStrength(now: Long): Float {
        val hands = handProbes?.takeIf { now - it.at <= POSE_TIMEOUT_MS } ?: return 0f
        return HandSide.entries.mapNotNull { hands[it].pinchStrength }.maxOrNull() ?: 0f
    }

    /** 某只手此刻的掌心位置（原始坐标，与放置手势同一套空间）。 */
    internal fun handPalmPosition(hand: HandSide, now: Long): Vector3? =
        handProbes?.takeIf { now - it.at <= POSE_TIMEOUT_MS }?.get(hand)?.palm?.fresh()?.position

    internal fun updatePlacementGesture(gesture: HandPlacementGesture, hand: HandSide, now: Long): Boolean {
        val sample = handProbes?.takeIf { now - it.at <= GESTURE_TIMEOUT_MS }?.get(hand)
        return gesture.update(sample?.pinchStrength, sample?.palm?.position)
    }

    internal fun grabInsideFurniture(scene: SortScene, side: HandSide?): Boolean {
        val hands = handProbes?.takeIf { SystemClock.elapsedRealtime() - it.at <= POSE_TIMEOUT_MS } ?: return false
        val tracked = (side?.let { listOf(hands[it]) } ?: HandSide.entries.map { hands[it] }).filter { it.palm != null }
        return tracked.isNotEmpty() && tracked.any { hand ->
            (sequenceOf(hand.palm!!.position) + hand.tips.asSequence().map { it.second })
                .any { scene.insideFurniture(referenceEntity.convertPositionFrom(it, null), 0.015f) }
        }
    }

    companion object {
        private const val POSE_TIMEOUT_MS = 350L
        private const val PINCH_TIMEOUT_MS = 220L
        private const val GESTURE_TIMEOUT_MS = 150L
        private const val PINCH_LEVEL = 0.75f
    }
}

/** 只需要起点与方向的射线查询；[VirtualAim] 用它绕开 Quat 构造。 */
data class AimRay(val position: Vector3, val direction: Vector3)

/**
 * 模拟器"虚拟头显"：Windows 侧没有 pico-cli 注入真实眼手位姿，
 * 广播 AIM（yaw/pitch 度）等效转头、TAP 等效捏合，走与真机完全相同的 rayCast 链路。
 */
object VirtualAim {
    const val EYE_HEIGHT = 1.6f

    @Volatile
    var ray: AimRay? = null
        private set

    /** 当前朝向（度），HUD 方向按钮在此基础上增减。 */
    private var yawDeg = 0.0
    private var pitchDeg = -20.0

    private val tapPending = java.util.concurrent.atomic.AtomicBoolean(false)
    private var aimAt = -10_000L

    init {
        rebuild()
    }

    fun aim(yaw: Double, pitch: Double) {
        yawDeg = yaw
        pitchDeg = pitch
        rebuild()
        aimAt = SystemClock.elapsedRealtime()
    }

    fun previewRay(now: Long): AimRay? = ray.takeIf { now - aimAt in 0L..3000L }

    /** HUD 方向按钮：增量转头（度），pitch 限制在 ±85 防止翻转。 */
    fun turn(dyaw: Double, dpitch: Double) {
        aim(yawDeg + dyaw, (pitchDeg + dpitch).coerceIn(-85.0, 85.0))
    }

    private fun rebuild() {
        val yaw = Math.toRadians(yawDeg)
        val pitch = Math.toRadians(pitchDeg)
        ray = AimRay(
            Vector3(0f, EYE_HEIGHT, 0f),
            Vector3(
                (Math.sin(yaw) * Math.cos(pitch)).toFloat(),
                Math.sin(pitch).toFloat(),
                (-Math.cos(yaw) * Math.cos(pitch)).toFloat(),
            ),
        )
    }

    fun requestTap() = tapPending.set(true)

    fun consumeTap(): Boolean = tapPending.getAndSet(false)
}
