package com.spatialfab.app.content

import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.platform.HandController
import com.pico.spatial.ui.platform.HandControllerHapticType
import com.pico.spatial.ui.platform.LocalHandControllerHaptic
import com.spatialfab.app.game.BreathApp
import com.spatialfab.app.game.CRYSTAL_MODEL_PATHS
import com.spatialfab.app.game.EventLog
import com.spatialfab.app.game.FocusHalo
import com.spatialfab.app.game.GazeFocusSource
import com.spatialfab.app.game.HandPlacementGesture
import com.spatialfab.app.game.ROOM_MODEL_PATH
import com.spatialfab.app.game.RayDispatch
import com.spatialfab.app.game.RayPointerSource
import com.spatialfab.app.game.RoomShell
import com.spatialfab.app.game.SortBox
import com.spatialfab.app.game.SortScene
import com.spatialfab.app.game.SpatialAudioBus
import com.spatialfab.app.game.SpatialStage
import com.spatialfab.app.game.VirtualAim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val HUD_ID = "breath_hud"
private var frameCounter = 0

/** Stage 内自动一轮的步进间隔（毫秒）。 */
private const val STAGE_AUTO_STEP_MS = 1500L
private const val GESTURE_PLACEMENT_DELAY_MS = 150L

/** 没有位姿时（模拟器/自动化验收），手里的遗物悬停在这个胸前固定点。 */
private val CARRY_ANCHOR_FALLBACK = Vector3(0f, 1.15f, -0.85f)

/**
 * Full Space Stage 里的 3D 舞台：房间 + 32 件遗物 + 4 个分类箱，支持注视捏合拾取。
 *
 * HUD 用 AttachmentPanel 挂进场景——Full Space 里独立的 2D 覆盖层不会出现在场景中；
 * 状态走 [BreathApp] 单例，广播遥控（RemoteCommands）与 HUD 按钮同源。
 * 每 300 帧打一次 SPACE_TICK：HandTrackingProvider 数据异步到达，只在 initial 记
 * poseAvailable 会永远记成 false。
 *
 * 音频也在这里：箱子是点声源，空间音频必须挂在 Stage 的实体上。
 */
@Composable
fun BreathSpace(launchArgs: Bundle?) {
    val context = LocalContext.current
    val scene = remember { SortScene() }
    val pointer = remember { RayPointerSource(scene.root) }
    val gaze = remember { GazeFocusSource(scene.root) }
    val halo = remember { FocusHalo(scene.root) }
    val requestGazeAccess = gaze.bind()
    val spatialAudio = remember { SpatialAudioBus() }
    val haptics = LocalHandControllerHaptic.current
    val contactPulse = remember { HandControllerHapticType.custom(120, 125, 45) }
    val previousProbes = remember { mutableMapOf<String, Vector3>() }
    val activeContacts = remember { mutableSetOf<String>() }
    val lastContactAt = remember { mutableMapOf<String, Long>() }
    var contactHint by remember { mutableStateOf<String?>(null) }
    val hintUntil = remember { longArrayOf(0L) }
    val lastContactFrame = remember { longArrayOf(0L) }
    var carryHand by remember { mutableStateOf<RayPointerSource.HandSide?>(null) }
    var carryController by remember { mutableStateOf<HandController?>(null) }
    var handCarriedRelic by remember { mutableStateOf<Int?>(null) }
    // 左右手各一套手势：谁拿起谁放下，左手的物品只能由左手放下
    val gestureLeft = remember { HandPlacementGesture() }
    val gestureRight = remember { HandPlacementGesture() }
    val gesturePlaceAt = remember { longArrayOf(0L) }
    // 捏合去抖：捏住不重复触发，松开才重新武装
    val pinchLatched = remember { booleanArrayOf(false) }

    fun putDown(source: String, now: Long) {
        gesturePlaceAt[0] = 0L
        val placed = BreathApp.putDown(source)
        contactHint = if (placed) "已放下，可再次拿起" else "这里不能放下，试试靠近桌面、床面或地板"
        hintUntil[0] = now + 1800L
    }

    fun signalContact(label: String, controller: HandController?, now: Long) {
        val feedbackKey = controller?.name ?: "hands"
        if (now - (lastContactAt[feedbackKey] ?: -1000L) < 350L) return
        lastContactAt[feedbackKey] = now
        contactHint = "碰到$label · 请收回手"
        hintUntil[0] = now + 1000L
        BreathApp.audio.playContact()
        controller?.let {
            runCatching { haptics.feedback(contactPulse, it) }
                .onFailure { t -> Log.w("BREATH_", "HAPTIC_FAIL input=$feedbackKey err=$t") }
        }
        Log.i("BREATH_", "FURNITURE_CONTACT object=$label input=$feedbackKey haptic=${controller != null}")
    }
    // 房间 GLB（144MB 原件压到 22.4MB）解一次要好几秒，水晶虽小也是解 GLB，
    // 都放在 IO 线程解完再于 update（渲染循环）里挂载
    var pendingRoom by remember { mutableStateOf<Entity?>(null) }
    var pendingCrystals by remember { mutableStateOf<List<Pair<Int, Entity>>?>(null) }
    // update 回调在模拟器上每秒被调上千次而不是跟随 vsync，计时必须用真实时钟
    val lastFrame = remember { longArrayOf(0L) }
    // 官方 SpatialView 约定：update 只在「内部 Compose state 变化」时被调用，
    // 不是每帧回调。我们在 update 里只改 ECS（TransformComponent / enabled），
    // 不改 Compose state → 场景稳定后 SDK 就不再调用 update，动画和手持跟随停摆。
    // 按官方样例（每次 update 写 currentTime / roll）做心跳：写 Compose state
    // 让 update 自己维持下一次调用。这是「逐帧动画」的正确驱动方式。
    var framePulse by remember { mutableFloatStateOf(0f) }
    pointer.bind()

    // GLB 解码在 IO 线程独立于帧管线：即使模拟器上 Stage 帧回调冻结，加载也能完成，
    // 帧恢复后 update 里直接挂载。合并时误删过这段，房间/遗物会永远不出现。
    //
    // 房间与三颗水晶并行解码：串行时是 91.7 + 6.5 + 4.7 + 4.4 ≈ 107s，
    // 并行后总耗时约等于最慢的那一个（房间），省掉后面三段的串行等待。
    LaunchedEffect(Unit) {
        val roomJob = async(Dispatchers.IO) { scene.loadModel(context, ROOM_MODEL_PATH) }
        val crystalJob = async(Dispatchers.IO) {
            CRYSTAL_MODEL_PATHS.mapIndexedNotNull { slot, path ->
                scene.loadModel(context, path)?.let { slot to it }
            }
        }
        pendingRoom = roomJob.await()
        pendingCrystals = crystalJob.await()
    }

    DisposableEffect(Unit) {
        onDispose {
            SpatialStage.markDead()
            if (BreathApp.spatial === spatialAudio) BreathApp.unbindSpatial()
            BreathApp.bindScene(null)
            BreathApp.audio.release()
            scene.destroy()
        }
    }

    LaunchedEffect(Unit) {
        val autoRound = launchArgs?.getBoolean(EXTRA_AUTO_ROUND, false) == true
        val lightBoost = launchArgs?.getFloat(EXTRA_LIGHT, 0f) ?: 0f
        if (!autoRound && lightBoost <= 0f) return@LaunchedEffect
        EventLog.stageAutoRound(if (autoRound) "round" else "light_only")
        // 房间 GLB 解析完、遗物挂上才动手（模拟器慢，真机快）
        var waitedMs = 0L
        while ((BreathApp.scene?.relicCount() ?: 0) == 0 && waitedMs < 180_000) {
            delay(1000)
            waitedMs += 1000
        }
        if (lightBoost > 0f) BreathApp.scene?.setLightBoost(lightBoost)
        if (autoRound) {
            BreathApp.start()
            while (BreathApp.state.isSorting) {
                delay(STAGE_AUTO_STEP_MS)
                BreathApp.confirm("stage_auto")
            }
        }
    }

    SpatialView(
        modifier = Modifier.pointerInput(scene, context) {
            detectSpatialTapGesture(
                context = context,
                targetedToEntity = TargetEntity.any { scene.relicIndexAt(it) >= 0 || scene.boxIndexAt(it) >= 0 },
            ) { tap ->
                val target = tap.targetEntity ?: return@detectSpatialTapGesture
                if (BreathApp.scene !== scene) return@detectSpatialTapGesture
                val relic = scene.relicIndexAt(target)
                val handPinch = tap.interactionKind == InteractionKind.DirectPinch || tap.interactionKind == InteractionKind.GazePinch
                val accepted = if (relic >= 0) {
                    val now = SystemClock.elapsedRealtime()
                    val hand = if (handPinch) pointer.pinchingHand(now) else null
                    val blocked = handPinch && pointer.grabInsideFurniture(scene, hand)
                    if (blocked) {
                        contactHint = "请先把手移出家具，再捏合拿起"
                        hintUntil[0] = now + 1500L
                    }
                    (!blocked && BreathApp.pick(relic, "spatial_tap")).also { picked ->
                        if (picked) {
                            carryHand = hand
                            carryController = if (handPinch) null else pointer.activeController()
                            handCarriedRelic = relic.takeIf { handPinch }
                            gestureLeft.reset()
                            gestureRight.reset()
                            // 拿起来的那只手就是这只物品的主人：手一松开就放下
                            hand?.let {
                                val gesture = if (it == RayPointerSource.HandSide.Left) gestureLeft else gestureRight
                                gesture.beginGrab(pointer.handPalmPosition(it, now))
                            }
                            gesturePlaceAt[0] = 0L
                        }
                    }
                } else if (!handPinch && carryHand == null) {
                    BreathApp.sortInto(scene.boxIndexAt(target), "spatial_tap")
                } else {
                    false
                }
                Log.i("BREATH_", "SPATIAL_TAP kind=${tap.interactionKind} target=${target.getName()} accepted=$accepted")
            }
        },
        attachments = {
            AttachmentPanel(HUD_ID, size = IntSize(1400, 900)) {
                BreathGameScreen(
                    state = BreathApp.state,
                    onStart = {
                        BreathApp.start()
                        if (BreathApp.state.isSorting) requestGazeAccess()
                    },
                    onToggleMute = { BreathApp.toggleMute() },
                    mrMode = BreathApp.mrMode,
                    mrSurface = BreathApp.mrSurface,
                    onMrModeChange = BreathApp::setMrMode,
                    onPutDown = { putDown("hud", SystemClock.elapsedRealtime()) },
                    contactHint = contactHint,
                    // 确认：优先对 VirtualAim 射线做 rayCast（模拟器可玩的真实拾取链路），
                    // 场景还没准备好（scene/ray 为 null 或 root 失效）时退回自动拿
                    onPointerTap = {
                        val boundScene = BreathApp.scene
                        val ray = VirtualAim.ray
                        if (boundScene == null || ray == null || !RayDispatch.fire(boundScene, ray)) {
                            BreathApp.confirm("hud_tap")
                        }
                    },
                    onAimTurn = { dyaw, dpitch -> VirtualAim.turn(dyaw, dpitch) },
                    audioMode = if (BreathApp.spatial?.ready == true) "空间音频" else "平面音效",
                    stageHud = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
        initial = { content, attachments ->
            SpatialStage.markAlive()
            BreathApp.bindScene(scene)
            content.addEntity(scene.root)
            // 实体进了场景才能挂音频组件
            val audioError = spatialAudio.attach(scene, context)
            if (audioError == null) {
                BreathApp.bindSpatial(spatialAudio)
                // 房间底噪：进房间就有，随装箱进度一起变弱
                spatialAudio.startRoomTone()
            } else {
                EventLog.spatialAudio(ready = false, sources = 0, error = audioError)
            }
            // HUD 面板实体挂进场景（官方 stage 模板的做法），位置在视线前上方，不挡桌面遗物
            val hudEntity = attachments.entity(HUD_ID)
            hudEntity?.apply {
                components.get<TransformComponent>()?.apply {
                    position = Vector3(0f, 1.35f, -1.2f)
                }
                content.addEntity(this)
            }
            // 现场关键证据：entity=missing 说明 AttachmentPanel 没生成实体，真机上 HUD 会是黑的
            EventLog.hudMounted(
                id = HUD_ID,
                entityFound = hudEntity != null,
                position = "0,1.35,-1.2",
            )
            EventLog.xrReady(
                isSpatial = SpatialBuild.isSpatialPlatform(),
                entities = scene.relicCount(),
                hasScene = scene.root.scene != null,
                pointerLabel = pointer.label,
                pointerHasPose = pointer.currentPose() != null,
            )
        },
        update = { _, _ ->
            // 心跳：写 Compose state，让 SDK 在下一次重组时再次调用 update。
            // 没有它，稳定的场景不会再触发 update（官方 add-3d-content 文档的约定）。
            framePulse += 1f
            pendingRoom?.let {
                // 墙透明度可由启动参数覆盖（--ef breath_shell_alpha 0.2），真机上换 alpha 重启即可对比
                val alpha = launchArgs?.getFloat(EXTRA_SHELL_ALPHA, -1f) ?: -1f
                scene.attachRoom(it, if (alpha >= 0f) alpha else RoomShell.DEFAULT_ALPHA)
                BreathApp.syncTotal(scene.relicCount())
                EventLog.itemListed(scene.relicCount())
                pendingRoom = null
            }
            pendingCrystals?.let { list ->
                list.forEach { (slot, model) -> scene.attachCrystal(model, slot) }
                BreathApp.syncTotal(scene.relicCount())
                EventLog.itemListed(scene.relicCount())
                scene.logBoxLayout()
                pendingCrystals = null
            }
            val frame = frameCounter++
            val now = SystemClock.elapsedRealtime()
            // 模拟器回调是"突发+长停顿"，dt 不设上限才能让用时等于真实墙钟（渲染停顿也是玩家真实等待）
            val dt = if (lastFrame[0] == 0L) 1f / 60f else (now - lastFrame[0]) / 1000f
            lastFrame[0] = now
            val pose = pointer.currentPose()
            val eyeRay = gaze.currentRay(now)
            val virtualRay = VirtualAim.previewRay(now)
            halo.update(scene, eyeRay ?: virtualRay ?: pointer.controllerRay(), now, canFind = eyeRay != null || virtualRay != null)
            BreathApp.tick(dt)
            val state = BreathApp.state
            // 注视 + 捏合：系统的空间点击有时不来，用眼睛射线自己选。
            val pinch = pointer.pinchStrength(now)
            if (pinch >= 0.75f) {
                if (!pinchLatched[0] && eyeRay != null && state.isSorting && state.carried == null) {
                    val focus = RayDispatch.focusTarget(scene, eyeRay)
                    if (focus != null) {
                        val relic = scene.relicIndexAt(focus)
                        val accepted = if (relic >= 0) {
                            val hand = pointer.pinchingHand(now)
                            (hand != null && !pointer.grabInsideFurniture(scene, hand) && BreathApp.pick(relic, "gaze_pinch")).also { picked ->
                                if (picked) {
                                    carryHand = hand
                                    handCarriedRelic = relic
                                    gestureLeft.reset()
                                    gestureRight.reset()
                                    carryHand?.let {
                                        val gesture =
                                            if (it == RayPointerSource.HandSide.Left) gestureLeft else gestureRight
                                        gesture.beginGrab(pointer.handPalmPosition(it, now))
                                    }
                                    gesturePlaceAt[0] = 0L
                                }
                            }
                        } else {
                            false
                        }
                        Log.i("BREATH_", "GAZE_PICK target=${focus.getName()} relic=$relic accepted=$accepted")
                    }
                }
                pinchLatched[0] = true
            } else if (pinch < 0.5f) {
                pinchLatched[0] = false
            }
            val currentCarry = BreathApp.state.carried
            if (currentCarry == null) {
                carryHand = null
                carryController = null
            }
            if (currentCarry == null || currentCarry != handCarriedRelic) {
                handCarriedRelic = null
                gesturePlaceAt[0] = 0L
                gestureLeft.reset()
                gestureRight.reset()
            }
            val anchor = pointer.carryAnchor(carryHand, carryController)
                ?: if (carryHand == null && carryController == null) {
                    VirtualAim.ray?.let { it.position + it.direction * 0.5f } ?: CARRY_ANCHOR_FALLBACK
                } else null
            val carryContact = if (gesturePlaceAt[0] == 0L) anchor?.let { scene.updateCarry(it) } else null
            val hasPlacementPose = anchor != null || gesturePlaceAt[0] != 0L
            val releaseBox = if (hasPlacementPose && carryHand != null && handCarriedRelic != null) scene.carriedBoxTarget() else null
            scene.updatePlacementPreview(releaseBox, hasPlacementPose)
            if (hintUntil[0] != 0L && now >= hintUntil[0]) {
                hintUntil[0] = 0L
                contactHint = null
            }
            if (now - lastContactFrame[0] >= 24L) {
                if (now - lastContactFrame[0] > 350L) {
                    previousProbes.clear()
                    activeContacts.clear()
                }
                lastContactFrame[0] = now
                val seen = mutableSetOf<String>()
                val touching = mutableSetOf<String>()
                for (probe in pointer.contactProbes(now)) {
                    seen.add(probe.key)
                    val previous = previousProbes.put(probe.key, probe.position)
                    val contact = scene.handContact(previous, probe.position, probe.radius) ?: continue
                    touching.add(probe.key)
                    if (probe.key !in activeContacts) signalContact(contact.name, probe.controller, now)
                }
                previousProbes.keys.retainAll(seen)
                if (carryContact != null) {
                    touching.add("carry")
                    if ("carry" !in activeContacts) {
                        // 手拿着东西撞到家具：按拿东西的那一侧给震动
                        val hapticTarget = carryController ?: carryHand?.let {
                            if (it == RayPointerSource.HandSide.Left) HandController.Left else HandController.Right
                        }
                        signalContact(carryContact.name, hapticTarget, now)
                    }
                }
                activeContacts.clear()
                activeContacts.addAll(touching)
            }
            if (gesturePlaceAt[0] != 0L && now >= gesturePlaceAt[0]) {
                if (releaseBox != null && BreathApp.sortInto(releaseBox, "hand_release")) {
                    gesturePlaceAt[0] = 0L
                    contactHint = "已放入「${SortBox.entries[releaseBox].label}」"
                    hintUntil[0] = now + 1800L
                } else {
                    putDown("hand_release", now)
                }
            } else if (gesturePlaceAt[0] == 0L && handCarriedRelic != null) {
                // 只喂主人的那只手：左手拿的只能左手放下，右手碰一下不会误放
                val owner = carryHand
                val released = owner != null && pointer.updatePlacementGesture(
                    if (owner == RayPointerSource.HandSide.Left) gestureLeft else gestureRight,
                    owner,
                    now,
                )
                if (released) gesturePlaceAt[0] = now + GESTURE_PLACEMENT_DELAY_MS
            }
            scene.tickAnims(dt)

            if (frame % 300 == 0) {
                Log.i(
                    "BREATH_",
                    "SPACE_TICK frame=$frame poseAvailable=${pose != null} gazeAvailable=${eyeRay != null} phase=${state.phase} " +
                        "carried=${state.carried} sorted=${state.sortedCount}/${state.total} " +
                        "env=${scene.envScaleNow()} " +
                        "spatialAudio=${spatialAudio.ready} plays=${spatialAudio.plays} " +
                        "error=${spatialAudio.lastError}",
                )
            }

            if (scene.root.scene != null && VirtualAim.consumeTap()) {
                VirtualAim.ray?.let { RayDispatch.fire(scene, it) }
            }
        },
    )
}
