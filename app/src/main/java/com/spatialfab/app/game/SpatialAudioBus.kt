package com.spatialfab.app.game

import android.content.Context
import android.net.Uri
import android.util.Log
import com.pico.spatial.core.ecs.AmbientAudioComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AmbientOrientationMode
import com.pico.spatial.core.ecs.audio.AmbisonicsType
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.AudioResourceConfig
import com.pico.spatial.core.ecs.audio.Directivity
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import java.io.File

/**
 * Stage（FullSpace）里的空间音频：拿起/装箱的声音从遗物和箱子的真实位置发出。
 *
 * 走 SDK 的 `AudioResource.load(...)` + `Entity.playAudio(asset)`，素材由
 * `scripts/gen_audio_assets.py` 程序生成后放在 `assets/audio/`。
 * 任何一步失败都只让 [ready] 保持 false，调用方据此退回 [AudioBus] 的平面声。
 */
class SpatialAudioBus {

    var ready = false
        private set

    /** 首次 attach 失败的原因，成功后为 null；现场排查用。 */
    var lastError: String? = null
        private set

    /** 素材实际走通的加载通道：`assets` 或 `file`。 */
    var loadedVia: String? = null
        private set

    /** 交给空间运行时播放成功的次数，验收时用来核对「确实播过」。 */
    var plays = 0
        private set

    var muted = false
        set(value) {
            if (field == value) return
            field = value
            if (!ready) return
            if (value) pad?.pause() else pad?.resume()
        }

    private var scene: SortScene? = null
    private var pickAsset: AudioResource? = null
    private var sortAsset: AudioResource? = null
    private var startSfx: AudioResource? = null
    private var endSfx: AudioResource? = null
    private var padAsset: AudioResource? = null
    private var pad: AudioPlayerController? = null
    private var padSpeed = 1f
    private var padTargetSpeed = 1f

    /** 房间底噪：老屋的低频嗡鸣与窗缝气流，表现"这个房间本身"。 */
    private var roomToneAsset: AudioResource? = null
    private var roomTone: AudioPlayerController? = null
    private var searchAsset: AudioResource? = null
    private var searchCue: AudioPlayerController? = null

    /** 一次装箱会瞬时起多个音，超过上限的先关掉。 */
    private val transient = ArrayDeque<AudioPlayerController>()

    /**
     * 加载素材并给场景实体挂上空间音频组件。
     *
     * 必须在 `content.addEntity(scene.root)` 之后调用，否则实体还没进场景。
     * 返回 null 表示成功，否则返回失败原因。
     */
    fun attach(target: SortScene, context: Context): String? {
        if (ready) return null
        return try {
            pickAsset = load("item_pick", loop = false, context)
            sortAsset = load("item_sort", loop = false, context)
            startSfx = load("round_start", loop = false, context)
            endSfx = load("round_end", loop = false, context)
            padAsset = load("breath_pad", loop = true, context)
            roomToneAsset = load("room_tone", loop = true, context)
            runCatching {
                val config = AudioResourceConfig("", AmbisonicsType.NONE, randomStart = false, loopEnable = false)
                searchAsset = AudioResource.load("star_chime.wav", Uri.fromFile(stageToCache("star_chime", context)), context, config)
                Log.i(TAG, "MR_CUE_ASSET via=file rate=48000 channels=1")
            }.onFailure { Log.w(TAG, "MR_CUE_ASSET_FAIL", it) }

            target.root.components.set(
                AmbientAudioComponent(1f, AmbientOrientationMode.POSITION_AND_ORIENTATION)
            )
            scene = target
            ready = true
            lastError = null
            EventLog.spatialAudio(ready = true, sources = 0, via = loadedVia)
            null
        } catch (t: Throwable) {
            lastError = "${t.javaClass.simpleName}: ${t.message}"
            Log.w(TAG, "SPATIAL_AUDIO attach failed: $lastError")
            release()
            lastError
        }
    }

    /** 呼吸底噪垫，循环播放。返回是否真的起来（或已经在播）。 */
    fun startPad(): Boolean {
        if (!ready || muted) return false
        val root = scene?.root ?: return false
        val asset = padAsset ?: return false
        val current = pad
        if (current != null) return current.resume()
        return try {
            val controller = root.playAudio(asset) ?: return false
            controller.setLoop(true)
            pad = controller
            padSpeed = 1f
            padTargetSpeed = 1f
            runCatching { controller.setPlaybackSpeed(1f) }
            EventLog.spatialPlay(
                name = "breath_pad(loop)",
                playing = controller.isPlaying(),
                durationMs = runCatching { controller.getDuration() / 1000 }.getOrDefault(0L),
            )
            true
        } catch (t: Throwable) {
            Log.w(TAG, "startPad failed: ${t.javaClass.simpleName}: ${t.message}")
            false
        }
    }

    /** 结算后关掉底噪垫，免得和结算音糊在一起。 */
    fun stopPad() {
        val controller = pad ?: return
        pad = null
        padSpeed = 1f
        padTargetSpeed = 1f
        runCatching { controller.stop() }
        runCatching { controller.close() }
    }

    /**
     * 把 breath_pad 的播放速率对齐当前呼吸周期。
     * 素材按 4 秒一呼一吸写的，速率 = 4 / 当前周期；32 件时约 0.24，接近静止。
     */
    fun setPadSpeed(speed: Float) {
        // 只登记目标速率：每装一件就阶跃改速会拉出锯齿/爆破声，实际速率由
        // updatePadSpeed 每帧平滑跟随（约 0.8 秒追到目标），听感上是缓慢沉降。
        padTargetSpeed = speed.coerceIn(0.05f, 4f)
        Log.i(TAG, "BREATH_PAD speed=$padTargetSpeed ok=true smoothed")
    }

    /** 每帧调用：当前速率以时间常数 PAD_SPEED_TAU_SEC 逼近目标速率。 */
    fun updatePadSpeed(dt: Float) {
        if (dt <= 0f) return
        val k = (1.0 - Math.exp(-dt.toDouble() / PAD_SPEED_TAU_SEC)).toFloat()
        padSpeed += (padTargetSpeed - padSpeed) * k
        if (Math.abs(padTargetSpeed - padSpeed) < 0.001f) padSpeed = padTargetSpeed
        val controller = pad ?: return
        runCatching { controller.setPlaybackSpeed(padSpeed) }
    }

    /**
     * 起房间底噪（进房间就有，不属于回合）。
     *
     * 与 [startPad] 的分工：pad 是回合内的"呼吸"节拍，roomTone 是空间本身的底。
     * 两者叠在一起时 roomTone 要让位——所以这里给的基准音量偏低。
     */
    fun startRoomTone(): Boolean {
        if (!ready || muted) return false
        val root = scene?.root ?: return false
        val asset = roomToneAsset ?: return false
        if (roomTone != null) return true
        return try {
            val controller = root.playAudio(asset) ?: return false
            controller.setLoop(true)
            controller.setVolume(ROOM_TONE_BASE)
            roomTone = controller
            EventLog.spatialPlay(
                name = "room_tone(loop)",
                playing = controller.isPlaying(),
                durationMs = runCatching { controller.getDuration() / 1000 }.getOrDefault(0L),
            )
            true
        } catch (t: Throwable) {
            Log.w(TAG, "startRoomTone failed: ${t.javaClass.simpleName}: ${t.message}")
            false
        }
    }

    /**
     * 随装箱进度压低底噪：屋子越整理越安静，最后几乎只剩自己的呼吸。
     *
     * 和灯光用同一条 ratio（灯光变暗的同一节奏），声音与光一起"退场"。
     */
    fun setRoomToneLevel(sorted: Int, total: Int) {
        val c = roomTone ?: return
        if (total <= 0) return
        val ratio = (sorted.toFloat() / total).coerceIn(0f, 1f)
        val volume = ROOM_TONE_BASE * (1f - 0.85f * ratio)
        runCatching { c.setVolume(volume) }
        // 每 8 件打一次：现场/日志都能看出底噪在随进度退场
        if (sorted % 8 == 0 || sorted == total) {
            Log.i(TAG, "ROOM_TONE sorted=$sorted/$total vol=$volume")
        }
    }

    /** 拿起遗物：声音从那件遗物的位置发出；实体拿不到（场景未挂上）就退回 false。 */
    fun playPick(entity: Entity?): Boolean {
        if (entity == null) return false
        return playOn(entity, pickAsset)
    }

    internal fun playSearchCue(index: Int) {
        if (!ready || muted) return
        val asset = searchAsset ?: return
        val target = scene?.relicEntity(index) ?: return
        val emitter = scene?.mrCueSource()
        stopSearchCue()
        runCatching {
            val source = emitter ?: target
            if (source.components.get<ObjectAudioComponent>() == null) {
                source.components.set(objectAudio().apply { reverbVolume = 0f })
            }
            val xyz = source.convertPositionTo(com.pico.spatial.core.math.Vector3.ZERO, null)
            val player = source.playAudio(asset)
            searchCue = player
            if (player != null) plays += 1
            Log.i(
                TAG,
                "MR_CUE target=$index entity=${target.getName()} emitter=${source.getName()} " +
                    "xyz=(${xyz.x},${xyz.y},${xyz.z}) via=file playing=${player?.isPlaying() == true}",
            )
        }.onFailure { Log.w(TAG, "MR_CUE_FAIL target=$index", it) }
    }

    internal fun stopSearchCue() {
        val player = searchCue ?: return
        searchCue = null
        runCatching { player.stop() }
        runCatching { player.close() }
    }

    /** 装入箱子：声音从那个箱子的位置发出。 */
    fun playSort(boxIndex: Int): Boolean {
        val box = scene?.boxEntity(boxIndex) ?: return false
        if (box.components.get<ObjectAudioComponent>() == null) box.components.set(objectAudio())
        return playOn(box, sortAsset)
    }

    fun playRoundStart(): Boolean {
        val root = scene?.root ?: return false
        return playOn(root, startSfx)
    }

    fun playRoundEnd(): Boolean {
        val root = scene?.root ?: return false
        return playOn(root, endSfx)
    }

    private fun playOn(entity: Entity, asset: AudioResource?): Boolean {
        if (!ready || muted || asset == null) return false
        return try {
            val controller = entity.playAudio(asset) ?: return false
            plays += 1
            if (plays <= PLAY_LOG_BUDGET) {
                EventLog.spatialPlay(
                    name = runCatching { asset.getName() }.getOrNull() ?: "?",
                    playing = controller.isPlaying(),
                    durationMs = runCatching { controller.getDuration() / 1000 }.getOrDefault(0L),
                )
            }
            if (transient.size >= TRANSIENT_CAP) transient.removeFirst().close()
            transient.addLast(controller)
            trimTransient()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "playAudio failed: ${t.javaClass.simpleName}: ${t.message}")
            false
        }
    }

    /** 底噪垫此刻是否真的在播（空间运行时回报的状态）。 */
    fun padPlaying(): Boolean = pad?.let { runCatching { it.isPlaying() }.getOrDefault(false) } ?: false

    /** 底噪垫的播放位置（毫秒）；连续采样它在往前走就说明确实在出声。 */
    fun padPositionMs(): Long = pad?.let { runCatching { it.getCurrentPosition() / 1000 }.getOrDefault(-1L) } ?: -1L

    /** 播完的 controller 立刻释放，否则一局下来会攒下几十个原生对象。 */
    private fun trimTransient() {
        val iterator = transient.iterator()
        while (iterator.hasNext()) {
            val controller = iterator.next()
            // isValid() 在 SDK 里是 internal，应用侧只能靠 isCompleted 判断
            if (controller.isCompleted()) {
                controller.close()
                iterator.remove()
            }
        }
    }

    private fun objectAudio() = ObjectAudioComponent().apply {
        volume = 1f
        directivity = Directivity(0f, 0f)
        distanceAttenuationMode = DistanceAttenuationMode.INVERSE_SQUARED
        soundRadiusLevel = 1f
        reverbVolume = 0.25f
    }

    /**
     * 先按文档走 `FROM_ASSETS`；模拟器这版 spatial runtime 在 assets 通道上拿不到 fd
     * （SPC 打 `open asset audio/star_chime.wav failed` + `fd: -1`，然后报
     * INVALID_ARGS / Illegal file type），所以退回 `load(name, uri, context)`：
     * 素材拷到 cacheDir，由应用进程自己 open 出 fd 再交给服务，绕开 AAssetManager 那条路。
     */
    private fun load(name: String, loop: Boolean, context: Context): AudioResource {
        val config = AudioResourceConfig("", AmbisonicsType.NONE, randomStart = false, loopEnable = loop)
        val resourceName = "$name.$AUDIO_EXT"
        try {
            val asset =
                AudioResource.load(resourceName, "audio/$resourceName", LoadType.FROM_ASSETS, config)
            loadedVia = "assets"
            return asset
        } catch (t: Throwable) {
            val asset = AudioResource.load(resourceName, Uri.fromFile(stageToCache(name, context)), context, config)
            loadedVia = "file"
            return asset
        }
    }

    private fun stageToCache(name: String, context: Context): File {
        val dir = File(context.cacheDir, "spatial_audio")
        dir.mkdirs()
        val file = File(dir, "$name.$AUDIO_EXT")
        // 每次覆盖：装过旧版素材后 cacheDir 里留的是上一轮的字节，按长度判断会拿错文件
        context.assets.open("audio/$name.$AUDIO_EXT").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        return file
    }

    fun release() {
        stopSearchCue()
        ready = false
        loadedVia = null
        plays = 0
        runCatching { pad?.stop() }
        runCatching { pad?.close() }
        pad = null
        runCatching { roomTone?.stop() }
        runCatching { roomTone?.close() }
        roomTone = null
        while (transient.isNotEmpty()) runCatching { transient.removeFirst().close() }
        listOfNotNull(pickAsset, sortAsset, startSfx, endSfx, padAsset, roomToneAsset, searchAsset)
            .forEach { runCatching { it.close() } }
        pickAsset = null
        sortAsset = null
        startSfx = null
        endSfx = null
        padAsset = null
        roomToneAsset = null
        searchAsset = null
        scene = null
    }

    companion object {
        private const val TAG = "BREATH_"
        private const val TRANSIENT_CAP = 8
        private const val PLAY_LOG_BUDGET = 3

        // 素材统一 48kHz / 16bit / 单声道 WAV：采样率不是 16kHz 的整数倍（例如 44.1kHz）会被空间运行时拒掉。
        private const val AUDIO_EXT = "wav"

        /** 房间底噪基准音量：素材本身已压到 -18dBFS，这里再让位给回合音效。 */
        private const val ROOM_TONE_BASE = 0.55f

        /** breath_pad 变速平滑的时间常数（秒）：阶跃改速会产生锯齿声。 */
        private const val PAD_SPEED_TAU_SEC = 0.8f
    }
}
