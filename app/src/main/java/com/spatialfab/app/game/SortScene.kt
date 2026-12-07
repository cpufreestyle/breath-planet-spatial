package com.spatialfab.app.game

import android.os.SystemClock
import android.util.Log
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelFormat
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.SpotLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.min

const val ROOM_MODEL_PATH = "models/room.glb"
val ROOM_POSITION = Vector3(0f, 0f, 0f)
const val ROOM_SCALE = 1f

/** V2Fun 生成的三颗水晶，作为可拾取遗物放进房间（任务书：生成资产须参与玩法）。 */
val CRYSTAL_MODEL_PATHS = listOf("models/crystal_0.glb", "models/crystal_1.glb", "models/crystal_2.glb")

private val BOX_COLORS =
    listOf(Color4(1f, 0.82f, 0.35f, 1f), Color4(0.35f, 0.80f, 1f, 1f), Color4(0.45f, 0.90f, 0.50f, 1f), Color4(0.55f, 0.58f, 0.62f, 1f))

/**
 * 遗物清单：room.glb 里的 item:* 节点（世界坐标与《清空》网页版一致）。
 *
 * `move` 不为 null 的三件原本关在衣柜里（木盒嵌套），搬到玩家面前的地毯上；
 * wooden-box / cloth-tiger 是柜内嵌套的重网格（各 50 万面），留作静物不进清单。
 * 半径用于手持缩放及无模型边界时的碰撞回退。
 */
private data class RelicDef(
    val name: String,
    val display: String,
    val radius: Float,
    val move: Vector3? = null,
)

private val RELIC_DEFS = listOf(
    RelicDef("shirt-his", "他的衬衫", 0.16f),
    RelicDef("uniform-small", "他的制服", 0.14f),
    RelicDef("suitcase", "手提箱", 0.20f),
    RelicDef("sewing-kit", "针线盒", 0.10f),
    RelicDef("mug-award", "奖杯马克杯", 0.06f),
    RelicDef("book-tang", "旧课本", 0.06f),
    RelicDef("glasses-read", "老花镜", 0.06f),
    RelicDef("glass-water", "玻璃杯", 0.06f),
    RelicDef("pillbox", "药盒", 0.06f),
    RelicDef("radio", "半导体收音机", 0.13f),
    RelicDef("note-today", "今日便签", 0.06f),
    RelicDef("chair-cover", "椅套", 0.15f),
    RelicDef("photo-desk", "桌上的相框", 0.06f),
    RelicDef("cup-tea", "茶杯", 0.06f),
    RelicDef("shoes-his", "他的鞋", 0.09f),
    RelicDef("tin-box", "铁皮盒", 0.10f),
    RelicDef("pliers", "老虎钳", 0.06f),
    RelicDef("quilt", "折叠棉被", 0.14f),
    RelicDef("pillow-her", "她的枕头", 0.11f),
    RelicDef("album", "相册", 0.10f),
    RelicDef("medal", "奖章", 0.06f),
    RelicDef("lamp-oil", "煤油灯", 0.07f),
    RelicDef("shoes-hers", "她的鞋", 0.09f),
    RelicDef("bowl", "搪瓷碗", 0.06f),
    RelicDef("certificate", "墙上的奖状", 0.14f),
    RelicDef("wall-clock", "挂钟", 0.13f),
    RelicDef("tickets", "车票根", 0.06f, move = Vector3(-0.95f, 0.02f, -0.49f)),
    RelicDef("hair-lock", "一缕头发", 0.06f, move = Vector3(-0.70f, 0.04f, -0.54f)),
    RelicDef("note-unfinished", "未寄出的信", 0.06f, move = Vector3(-0.45f, 0.08f, -0.47f)),
)

private val CRYSTAL_DEFS = listOf(
    Triple("水晶摆件 · 一", Vector3(-0.15f, 0.17f, -0.51f), 0.12f),
    Triple("水晶摆件 · 二", Vector3(0.15f, 0.17f, -0.57f), 0.12f),
    Triple("水晶摆件 · 三", Vector3(0.45f, 0.17f, -0.49f), 0.12f),
)

/**
 * 遗物名录（29 件 GLB 遗物 + 3 颗水晶 = 32），顺序即 [SortState.sortedSet] 的下标。
 * 提到顶层是为了让「遗物手账」体积窗在没有 Stage / scene 时也能列出全部遗物——
 * 每个 WindowContainer 是独立 Activity，不能假设另一个容器的场景对象存在。
 */
val RELIC_NAMES: List<String> =
    (RELIC_DEFS.map { it.display } + CRYSTAL_DEFS.map { it.first }).also {
        check(it.size == SortState.TOTAL_RELICS) { "遗物名录与 TOTAL_RELICS 不一致" }
    }

private class Relic(
    val entity: Entity,
    val homeParent: Entity,
    val home: Vector3,
    val originalRotation: Quat,
    val originalScale: Vector3,
    val carryScale: Float,
)

/** 落箱动画：从手里的位置飘进箱子，落地后隐藏。 */
private class DropAnim(
    val entity: Entity,
    val from: Vector3,
    val aboveOpening: Vector3,
    val to: Vector3,
    var t: Float = 0f,
)

/**
 * 《清空 · MR》舞台：房间 GLB + 32 件可拾取遗物 + 4 个分类箱。
 *
 * 射线只会命中挂了 CollisionComponent 的实体（遗物碰撞球、分类箱），
 * 家具和箱子的搬运碰撞单独计算，不给家具添加会挡住瞄准的 ECS 碰撞体。
 * 玩家站在房间原点（桌面墙在 -Z 正前方），走动砍掉，全部遗物在一臂射线内。
 */
class SortScene {
    val root: Entity = Entity().apply { setName("SortRoot") }

    private val relics = arrayOfNulls<Relic>(RELIC_DEFS.size + CRYSTAL_DEFS.size)
    private val entityToRelic = HashMap<Entity, Int>()
    private val boxEntities = mutableListOf<Entity>()
    private val boxToIndex = HashMap<Entity, Int>()
    private var boxVisuals: SortBoxVisuals? = null
    private var boxCenters = SortBox.entries.indices.map(SortBoxLayout::center)

    private var carried: Relic? = null
    private var carriedIndex = -1
    private var dropAnim: DropAnim? = null
    private var furniture = FurnitureCollision(emptyList())
    private var furnitureVolumes = emptyList<FurnitureVolume>()
    private var roomModel: Entity? = null
    private var mrCueEntity: Entity? = null
    private var mrMode = false
    private var mrTableCenter = Vector3.ZERO
    private var mrTarget: Int? = null
    private var placementPreview: PlacementPreview? = null
    private var carryLower = Vector3.ZERO
    private var carryUpper = Vector3.ZERO

    // 结尾「关灯」：环境亮度降到 0.35，两盏点光与太阳光按时间轴关掉
    private var env: EnvironmentLightingSettingsComponent? = null
    private var windowLight: Entity? = null
    private var lampNear: Entity? = null
    private var lampFar: Entity? = null
    private var endingT = -1f

    // 环境光太强会把低饱和贴图冲成灰白；1.4 让木色/墙纸色回来
    private val envScaleHome = 1.4f

    // 外部触发器设置的灯光倍率，reset 与结尾动画都保持它
    private var lightBoost = 1f

    // 装箱进度 0..1。呼吸节拍在这条基线上起伏，不另写一套亮度。
    private var progressRatio = 0f

    fun relicCount(): Int = relics.count { it != null }

    fun relicName(index: Int): String =
        when {
            index < RELIC_DEFS.size -> RELIC_DEFS[index].display
            index - RELIC_DEFS.size < CRYSTAL_DEFS.size -> CRYSTAL_DEFS[index - RELIC_DEFS.size].first
            else -> "?"
        }

    fun relicEntity(index: Int): Entity? = relics.getOrNull(index)?.entity

    internal fun nextUnsorted(sorted: Set<Int>): Int? = relics.indices.firstOrNull { relics[it] != null && it !in sorted }

    fun relicIndexAt(entity: Entity): Int {
        var current: Entity? = entity
        while (current != null && current != root) {
            entityToRelic[current]?.let { return it }
            current = current.getParent()
        }
        return -1
    }

    fun boxIndexAt(entity: Entity): Int = boxToIndex[entity] ?: -1

    fun canSelect(entity: Entity, state: SortState): Boolean = when {
        !state.isSorting -> false
        state.carried != null -> boxIndexAt(entity) >= 0
        else -> relicIndexAt(entity).let { it >= 0 && it !in state.sortedSet && (!mrMode || it == mrTarget) }
    }

    /** 虚拟头显用：每件遗物/箱子的方位角（yaw/pitch 度，从眼睛 0,1.6,0 出发），供广播 SCAN 打印。 */
    fun aimScan(): List<String> {
        val eye = Vector3(0f, VirtualAim.EYE_HEIGHT, 0f)
        fun line(tag: String, index: Int, name: String, target: Vector3): String {
            val dx = (target.x - eye.x).toDouble()
            val dy = (target.y - eye.y).toDouble()
            val dz = (target.z - eye.z).toDouble()
            val yaw = Math.toDegrees(Math.atan2(dx, -dz))
            val pitch = Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)))
            return "AIM_SCAN $tag=$index name=$name yaw=${"%.1f".format(yaw)} pitch=${"%.1f".format(pitch)}"
        }
        val out = mutableListOf<String>()
        relics.forEachIndexed { i, relic ->
            if (relic != null) {
                val entity = relic.entity
                val bounds = entity.getVisualBounds(root)
                val center = if (bounds.isEmpty()) entity.convertPositionTo(Vector3.ZERO, root) else bounds.center
                out.add(line("relic", i, relicName(i), center))
            }
        }
        boxEntities.forEachIndexed { index, entity ->
            out.add(line("box", index, SortBox.entries[index].label, entity.convertPositionTo(Vector3.ZERO, root)))
        }
        return out
    }

    fun boxEntity(index: Int): Entity? = boxEntities.getOrNull(index)

    /**
     * 后台线程解 GLB（22.4MB 的房间约 4 秒，绝不能放在渲染线程上）。
     * 返回 null 表示失败，调用方在 update 回调里用 [attachRoom] 挂进场景。
     */
    fun loadModel(context: android.content.Context, assetPath: String): Entity? =
        try {
            val startedAt = SystemClock.elapsedRealtime()
            val model = context.assets.open(assetPath).use { Entity.load(it, ModelFormat.GLTF) }
            EventLog.modelLoaded(assetPath, SystemClock.elapsedRealtime() - startedAt)
            model
        } catch (t: Throwable) {
            EventLog.modelFailed(assetPath, t.toString())
            null
        }

    /**
     * 房间壳体透光器：把墙 / 天花板改成半透明，让真房间从墙后透进来。
     *
     * 见 [RoomShell]。透明度可在真机上用广播实时调（`com.spatialfab.app.SHELL`），
     * 不用重打包——真机窗口只有 7 天，现场调比重编译值钱。
     */
    val shell = RoomShell()

    /**
     * 地面锚定器：把房间落到玩家的真实地板上。
     *
     * 见 [RoomAnchor]。模拟器上拿不到平面，会安静降级（房间留在原点），
     * 不影响已有的壳体透光与玩法链路。
     */
    val anchor = RoomAnchor()

    /** 房间 GLB 挂载的 holder —— 锚定命中后要移动它。 */
    private var roomHolder: Entity? = null

    /**
     * 把房间挂上舞台并建好灯光；遗物在房间子树里就地找出来挂碰撞。
     *
     * @param shellAlpha 墙 / 天花板透明度 0..1（1 = 不透明）
     */
    fun attachRoom(model: Entity, shellAlpha: Float = RoomShell.DEFAULT_ALPHA) {
        val holder = Entity().apply {
            setName("Model_room")
            components.set(
                TransformComponent().apply {
                    position = ROOM_POSITION
                    scaleVector = Vector3(ROOM_SCALE, ROOM_SCALE, ROOM_SCALE)
                }
            )
        }
        hideTemplateLeftovers(model)
        holder.addChild(model)
        root.addChild(holder)
        roomHolder = holder
        roomModel = model
        placementPreview = PlacementPreview(holder)
        val volumes = buildList {
            fun addMesh(label: String, entity: Entity?, supportsPlacement: Boolean = false) {
                val bounds = entity?.getVisualBounds(holder, recursive = false) ?: return
                if (!bounds.min.isFinite() || !bounds.max.isFinite() || bounds.min.x >= bounds.max.x ||
                    bounds.min.z >= bounds.max.z || bounds.min.y > bounds.max.y) return
                val minimum = Vector3(bounds.min.x, minOf(bounds.min.y, bounds.max.y - 0.005f), bounds.min.z)
                add(FurnitureVolume(label, minimum, bounds.max, supportsPlacement))
            }
            fun addFurniture(name: String, label: String, surfaces: Set<String>, solids: List<String>) {
                val parent = findNamed(holder, "furniture:$name") ?: return
                solids.forEach { addMesh(label, findNamed(parent, it), it in surfaces) }
            }
            addFurniture("desk", "桌子", setOf("Mesh_128"), listOf("Mesh_128", "Mesh_129", "Mesh_148", "Mesh_149", "Mesh_150"))
            addFurniture("bed", "床", setOf("mattress", "Mesh_259", "Mesh_260"), listOf("mattress", "Mesh_248", "Mesh_249", "Mesh_250", "Mesh_251", "Mesh_259", "Mesh_260", "Mesh_261"))
            addFurniture("nightstand", "床头柜", setOf("Mesh_235"), listOf("Mesh_235", "Mesh_236", "Mesh_237", "Mesh_238", "Mesh_239", "Mesh_240"))
            addFurniture("chair", "椅子", setOf("Mesh_188"), listOf("Mesh_188", "Mesh_189", "Mesh_190", "Mesh_191", "Mesh_192", "Mesh_193", "Mesh_196"))
            addMesh("地板", findNamed(holder, "floor"), supportsPlacement = true)
            addMesh("地毯", findNamed(holder, "rug"), supportsPlacement = true)
        }
        furnitureVolumes = volumes
        updateFurniture(volumes)
        Log.i("BREATH_", "FURNITURE_READY count=${volumes.size} surfaces=${volumes.filter { it.supportsPlacement }.map { it.name }.distinct()}")

        env = EnvironmentLightingSettingsComponent(envScaleHome).also { root.components.set(it) }
        windowLight = Entity().apply {
            setName("WindowDaylight")
            components.set(TransformComponent().apply {
                position = Vector3(-0.90f, 2.40f, -2.06f)
                setEulerAngles(EulerAngles(-70f, -168f, 0f))
            })
            components.set(SpotLightComponent(Color4(1f, 0.94f, 0.85f, 1f), WINDOW_LUMENS, 3.5f, 16f, 56f))
        }.also { holder.addChild(it) }
        updateWindowLight()
        Log.i("BREATH_", "WINDOW_DAYLIGHT mode=soft_spot attached=true")
        // 房间 GLB 是带贴图的 PBR，不吃光就整屋漆黑；空间运行时按物理光度走，点光要给到几百
        listOf(
            Vector3(0f, 2.8f, -0.8f) to 350f,
            Vector3(0f, 1.8f, 0.4f) to 120f,
        ).forEachIndexed { i, (at, intensity) ->
            val lamp = Entity().apply {
                setName("RoomLamp_$i")
                components.set(TransformComponent().apply { position = at })
                components.set(PointLightComponent(Color4(1f, 0.88f, 0.72f, 1f), intensity, 14f))
            }
            root.addChild(lamp)
            if (i == 0) lampFar = lamp else lampNear = lamp
        }

        attachRelics(holder)
        spawnBoxes(holder)
        // 壳体透光：墙 / 天花板改半透明，真房间从墙后透进来（"嵌在现实里的房间"）
        shell.apply(holder, shellAlpha)
        val thinSheets = makeLeftSheetsDoubleSided(model, holder)
        Log.i("BREATH_", "BOX_LEFT_SHEETS culling=NONE meshes=$thinSheets")
        val touched = IntArray(1)
        countMaterials(holder, touched)
        EventLog.modelMaterials("room", touched[0])
        // 地面锚定：把整个房间落到玩家真实地板上（真机才有平面，模拟器安静降级）
        startAnchoring()
    }

    /**
     * 启动地面扫描，命中后把房间移到真实地板。
     *
     * 刻意不在 [attachRoom] 里直接调 [RoomAnchor.start]——平面扫描是异步的，
     * 回调可能早于/晚于房间挂载，交给 [onFloorLocked] 做幂等处理。
     */
    private fun startAnchoring() {
        anchor.start(
            onFloor = { placement -> onFloorLocked(placement) },
            onFail = { reason -> EventLog.anchorFailed(reason) },
        )
    }

    /**
     * 拿到真实地板 → 房间落位。
     *
     * 幂等：同一个落位重复回调不会重复移动房间。
     */
    private fun onFloorLocked(placement: RoomAnchor.FloorPlacement) {
        val holder = roomHolder ?: return
        if (mrMode) return
        val applied = anchorApplied
        if (applied && lastPlacement == placement) return
        lastPlacement = placement
        anchorApplied = true
        anchoredToFloor = true
        anchor.applyTo(holder, placement, keepOriginalRotation = true)
    }

    /** 房间是否已经落到真实地板（供广播 / UI 查询）。 */
    var anchoredToFloor: Boolean = false
        private set

    private var anchorApplied = false
    private var lastPlacement: RoomAnchor.FloorPlacement? = null

    /** 手动把房间放回原点（真机上做 A/B 对照用）。 */
    fun resetAnchor() {
        val holder = roomHolder ?: return
        holder.components.get<TransformComponent>()?.let { tc ->
            tc.position = ROOM_POSITION
        }
        anchoredToFloor = false
        anchorApplied = false
        lastPlacement = null
        EventLog.anchorApplied(0f, 0f, 0f, 0f)
    }

    /** 重启平面扫描（真机上房间没落位时手动触发一次）。 */
    fun rescanAnchors() {
        anchorApplied = false
        lastPlacement = null
        startAnchoring()
    }

    /**
     * 外部触发器（LIGHT 广播 / breath_light 启动参数）：太阳、两盏屋灯、环境光整体乘倍数。
     * 模拟器画面冻结在首帧，只有启动参数里带进来的倍率能被看到；广播调灯供真机用。
     */
    fun setLightBoost(boost: Float) {
        if (boost <= 0f) return
        lightBoost = boost
        updateWindowLight()
        lampFar?.components?.set(PointLightComponent(Color4(1f, 0.88f, 0.72f, 1f), 350f * boost, 14f))
        lampNear?.components?.set(PointLightComponent(Color4(1f, 0.88f, 0.72f, 1f), 120f * boost, 14f))
        env?.scale = envBaseline()
        Log.i("BREATH_", "LIGHT_SET boost=$boost")
    }

    /**
     * 按装箱进度渐进调光：让空间在整理过程中持续变化，而不是只在结尾突变。
     *
     * 背景：32 次装箱如果环境一动不动，玩家只会看到数字在跳，会觉得
     * "这个空间是死的"。这里按比例压低环境光与两盏屋灯——装到一半抬头，
     * 屋子应该明显暗了一截。真正熄灭仍交给 [startEnding] 的收尾三段。
     *
     * 全部系数乘在 [lightBoost] 之上，验收用的整体调亮依然成立。
     */
    fun applyProgress(sorted: Int, total: Int) {
        if (total <= 0) return
        val ratio = (sorted.toFloat() / total).coerceIn(0f, 1f)
        progressRatio = ratio

        // 环境光 1.0 → 0.52。呼吸节拍下一帧会在这条基线上轻轻抬一下。
        env?.scale = envBaseline()

        updateWindowLight()

        // 远处灯：前 16 件线性降到熄灭
        val farFactor = if (ratio < 0.5f) 1f - ratio / 0.5f else 0f
        lampFar?.apply {
            enabled = farFactor > 0.02f
            components.set(
                PointLightComponent(Color4(1f, 0.88f, 0.72f, 1f), 350f * lightBoost * farFactor, 14f),
            )
        }

        // 近处灯：撑到 75% 才开始衰减，保证中段还看得清手里那件
        val nearFactor = if (ratio < 0.75f) 1f else 1f - (ratio - 0.75f) / 0.25f * 0.65f
        lampNear?.apply {
            components.set(
                PointLightComponent(Color4(1f, 0.88f, 0.72f, 1f), 120f * lightBoost * nearFactor, 14f),
            )
        }
    }

    private fun updateWindowLight() {
        windowLight?.components?.get<SpotLightComponent>()?.intensity =
            WINDOW_LUMENS * lightBoost * (1f - 0.35f * progressRatio)
    }

    /** 进度压暗之后的环境光，呼吸起伏和调光广播都乘在它上面。 */
    private fun envBaseline(): Float =
        envScaleHome * lightBoost * (1f - 0.48f * progressRatio)

    /**
     * 呼吸节拍的一帧。只动环境光和墙透明度，不改灯的熄灭进度，也不碰整理状态。
     * 结尾关灯开始后让路，避免和 [tickAnims] 的三段收尾抢同一盏环境光。
     */
    fun applyBreath(envLift: Float, alphaLift: Float) {
        if (endingT >= 0f) return
        env?.scale = envBaseline() * (1f + envLift)
        shell.pulseAroundBase(alphaLift)
    }

    /** 回合结束：墙回到基准透明度。结尾动画已经接管环境光时不去改它。 */
    fun releaseBreath() {
        shell.pulseAroundBase(0f)
        if (endingT < 0f) env?.scale = envBaseline()
    }

    private fun attachRelics(roomHolder: Entity) {
        RELIC_DEFS.forEachIndexed { i, def ->
            val entity = findNamed(roomHolder, "item:${def.name}")
            if (entity == null) {
                EventLog.itemMissing(def.name)
                return@forEachIndexed
            }
            val tc = entity.components.get<TransformComponent>()
            if (tc == null) {
                EventLog.itemMissing(def.name)
                return@forEachIndexed
            }
            // 柜子里够不着的三件搬到面前地毯上；convertPositionFrom 负责父链换算
            def.move?.let { target ->
                entity.getParent()?.let { parent -> tc.position = parent.convertPositionFrom(target, root) }
            }
            val parent = entity.getParent() ?: return@forEachIndexed
            entity.addPickShape(def.radius)
            relics[i] = Relic(entity, parent, tc.position, tc.quaternion, tc.scaleVector, carryScaleFor(def.radius * 2f))
            entityToRelic[entity] = i
        }
    }

    /** 水晶是独立 GLB，挂到房间坐标系内，与箱子和其他遗物一起锚定。 */
    fun attachCrystal(model: Entity, slot: Int) {
        val index = RELIC_DEFS.size + slot
        if (index >= relics.size || relics[index] != null) {
            model.destroy(true)
            return
        }
        val (display, at, radius) = CRYSTAL_DEFS[slot]
        model.setName("Crystal_$slot")
        val transform = (model.components.get<TransformComponent>() ?: TransformComponent().also { model.components.set(it) }).apply {
            position = at
            scaleVector = Vector3(1f, 1f, 1f)
        }
        val parent = roomHolder ?: root
        parent.addChild(model)
        model.addPickShape(radius)
        relics[index] = Relic(model, parent, at, transform.quaternion, transform.scaleVector, 1f)
        entityToRelic[model] = index
        EventLog.modelMaterials(display, materialCount(model))
    }

    private fun Entity.addPickShape(fallbackRadius: Float) {
        val bounds = getVisualBounds(this)
        val shape = if (bounds.isEmpty()) {
            ShapeResource.createSphere(fallbackRadius)
        } else {
            val size = bounds.size
            val minThickness = maxOf(size.x, size.y, size.z) * 0.15f
            ShapeResource.createBox(
                Vector3(
                    (size.x * 1.15f).coerceAtLeast(minThickness),
                    (size.y * 1.15f).coerceAtLeast(minThickness),
                    (size.z * 1.15f).coerceAtLeast(minThickness),
                ),
            ).offsetByTranslation(bounds.center)
        }
        components.set(CollisionComponent(listOf(shape), PhysicsMaterialResource()))
    }

    private fun spawnBoxes(holder: Entity) {
        val size = Vector3(SortBoxLayout.SIZE, SortBoxLayout.SIZE, SortBoxLayout.SIZE)
        val visuals = SortBoxVisuals().also { boxVisuals = it }
        SortBox.entries.forEachIndexed { index, box ->
            val entity = Entity().apply {
                setName("SortBox_${box.name}")
                components.set(
                    TransformComponent().apply { position = boxCenters[index] }
                )
                components.set(
                    CollisionComponent(
                        listOf(ShapeResource.createBox(size)),
                        PhysicsMaterialResource(),
                    )
                )
            }
            visuals.attach(entity, box.label, BOX_COLORS[index])
            holder.addChild(entity)
            boxEntities.add(entity)
            boxToIndex[entity] = index
        }
        Log.i("BREATH_", "SORT_BOXES model=open_top labels=${SortBox.entries.size}")
    }

    private fun makeLeftSheetsDoubleSided(entity: Entity, holder: Entity): Int {
        val materials = entity.components.get<ModelComponent>()?.materials
        val count = if (materials != null && materials.size > 0) {
            val bounds = entity.getVisualBounds(holder, recursive = false)
            if (!bounds.isEmpty() && bounds.center.x < -0.93f &&
                minOf(bounds.size.x, bounds.size.y, bounds.size.z) <= 0.012f
            ) {
                var changed = false
                for (material in materials) {
                    when (material) {
                        is PhysicallyBasedMaterial -> material.setCullingMode(MaterialCullingMode.NONE)
                        is UnlitMaterial -> material.setCullingMode(MaterialCullingMode.NONE)
                        else -> continue
                    }
                    changed = true
                }
                if (changed) 1 else 0
            } else 0
        } else 0
        return count + entity.getChildren().sumOf { makeLeftSheetsDoubleSided(it, holder) }
    }

    internal fun setMrMode(enabled: Boolean): String {
        val holder = roomHolder ?: return "loading"
        mrMode = enabled
        reset()
        val transform = holder.components.get<TransformComponent>() ?: return "loading"
        if (!enabled) {
            anchorApplied = false
            anchor.floor?.let(::onFloorLocked) ?: resetAnchor()
            updateFurniture(furnitureVolumes)
            return "room"
        }

        val floor = anchor.trackedFloor?.let { root.convertPositionFrom(it.position, null).y } ?: ROOM_POSITION.y
        transform.position = Vector3(0f, floor, 0f)
        val table = anchor.frontTable(holder)
        mrTableCenter = table?.let { Vector3((it.min.x + it.max.x) * 0.5f, it.max.y, (it.min.z + it.max.z) * 0.5f) }
            ?: Vector3(0f, 0f, -1.40f)
        val floorSurface = FurnitureVolume("地板", Vector3(-3f, -0.035f, -3f), Vector3(3f, 0f, 2f), true)
        updateFurniture(listOfNotNull(floorSurface, table), Vector3(0f, 0f, 0.40f))
        return if (table != null) "tracked" else "fallback"
    }

    private fun updateFurniture(volumes: List<FurnitureVolume>, boxOffset: Vector3 = Vector3.ZERO) {
        boxCenters = SortBox.entries.indices.map { SortBoxLayout.center(it) + boxOffset }
        boxCenters.forEachIndexed { index, center ->
            boxEntity(index)?.components?.get<TransformComponent>()?.position = center
        }
        furniture = FurnitureCollision(volumes + boxCenters.flatMapIndexed(SortBoxLayout::solids))
    }

    internal fun showMrTarget(index: Int?) {
        mrTarget = index
        if (index == null) {
            mrCueEntity?.enabled = false
            return
        }
        val relic = relics[index] ?: return
        val holder = roomHolder ?: return
        val transform = relic.entity.components.get<TransformComponent>() ?: return
        val spot = mrSearchSpot(index, mrTableCenter)
        relic.entity.enabled = true
        // 包围盒与实体位置都在 holder 空间：整体平移，让底面正好落在落点上
        val bounds = relic.entity.getVisualBounds(holder)
        val current = relic.entity.convertPositionTo(Vector3.ZERO, holder)
        val offset = if (bounds.isEmpty()) {
            Vector3(spot.x - current.x, spot.y - current.y, spot.z - current.z)
        } else {
            Vector3(
                spot.x - bounds.center.x,
                spot.y - bounds.min.y + 0.006f,
                spot.z - bounds.center.z,
            )
        }
        transform.position = current + offset
        val source = relic.entity.convertPositionTo(Vector3.ZERO, null)
        // 落位后重算：声源要落在遗物现在的视觉中心，而不是移动前的旧包围盒
        val visual = relic.entity.getVisualBounds(holder).center
        updateMrCueEntity(holder, visual)
        val emitter = mrCueEntity?.convertPositionTo(Vector3.ZERO, null)
        Log.i(
            "BREATH_",
            "MR_TARGET_POSITION target=$index entity=${relic.entity.getName()} " +
                "xyz=(${source.x},${source.y},${source.z}) visual=(${visual.x},${visual.y},${visual.z}) " +
                "emitter=(${emitter?.x},${emitter?.y},${emitter?.z})",
        )
    }

    /** 音频侧要拿到实体所在的空间来算视觉中心。 */
    internal fun roomHolderForAudio(): Entity? = roomHolder

    /**
     * 提示音的专用声源：挂在遗物视觉中心，而不是模型枢轴。
     *
     * 遗物 GLB 的枢轴普遍在模型上方（衬衫的枢轴比视觉中心高 0.5m），
     * 直接用遗物实体发声，头转过去听到的方位就偏了。
     */
    private fun updateMrCueEntity(holder: Entity, visual: Vector3) {
        val emitter = mrCueEntity ?: Entity().apply {
            setName("MrSearchCue")
            components.set(TransformComponent())
            holder.addChild(this)
            mrCueEntity = this
        }
        emitter.components.get<TransformComponent>()?.position = visual
        emitter.enabled = true
    }

    /** 提示音声源实体；未找到目标时为 null 或已禁用。 */
    internal fun mrCueSource(): Entity? = mrCueEntity?.takeIf { it.enabled }

    internal fun logBoxLayout() {
        val holder = roomHolder ?: return
        val boxes = SortBox.entries.indices.map(SortBoxLayout::bounds)
        val objects = furnitureVolumes + relics.mapIndexedNotNull { index, relic ->
            val bounds = relic?.entity?.getVisualBounds(holder) ?: return@mapIndexedNotNull null
            if (bounds.isEmpty()) null else FurnitureVolume(relicName(index), bounds.min, bounds.max)
        }
        val overlaps = boxes.flatMapIndexed { index, box ->
            (objects + boxes.drop(index + 1)).filter(box::overlaps).map { "${box.name}/${it.name}" }
        }
        Log.i("BREATH_", "BOX_LAYOUT boxes=${boxes.size} checked=${objects.size} overlaps=${overlaps.size} pairs=$overlaps")
    }

    /** 当前环境光强度（供日志取证：验证渐进调光真的在跟着装箱进度走）。 */
    fun envScaleNow(): Float = env?.scale ?: -1f

    /** 空间音频的收音源：把环境声挂在 root 上由调用方设置。 */
    fun audioRoot(): Entity = root

    // ---- 拿起 / 落箱 ----

    fun onCarried(index: Int) {
        val relic = relics.getOrNull(index) ?: return
        settleDropInstant()
        carried = relic
        carriedIndex = index
        relic.entity.components.get<TransformComponent>()?.let { transform ->
            if (!mrMode) transform.scaleVector = relic.originalScale * relic.carryScale
        }
        val holder = roomHolder ?: return
        val pivot = relic.entity.convertPositionTo(Vector3.ZERO, holder)
        val bounds = relic.entity.getVisualBounds(holder)
        carryLower = if (bounds.isEmpty()) Vector3(-0.04f, -0.04f, -0.04f) else bounds.min - pivot
        carryUpper = if (bounds.isEmpty()) Vector3(0.04f, 0.04f, 0.04f) else bounds.max - pivot
    }

    internal fun updateCarry(anchor: Vector3): FurnitureContact? {
        val relic = carried ?: return null
        if (dropAnim != null) return null
        val holder = roomHolder
        var contact: FurnitureContact? = null
        val finalAnchor = if (holder != null) {
            val previous = relic.entity.convertPositionTo(Vector3.ZERO, holder)
            val desired = holder.convertPositionFrom(anchor, root)
            val motion = furniture.move(previous, desired, carryLower, carryUpper)
            contact = motion.contact
            holder.convertPositionTo(motion.position, root)
        } else anchor
        relic.entity.getParent()?.let { parent ->
            relic.entity.components.get<TransformComponent>()?.position = parent.convertPositionFrom(finalAnchor, root)
        }
        return contact
    }

    internal fun handContact(previous: Vector3?, position: Vector3, radius: Float): FurnitureContact? {
        val holder = roomHolder ?: return null
        return furniture.touch(previous?.let { holder.convertPositionFrom(it, root) }, holder.convertPositionFrom(position, root), radius)
    }

    /** 手是否伸进了家具（margin 给一点容差，手指贴面也算伸进去了）。 */
    internal fun insideFurniture(position: Vector3, margin: Float = 0f): Boolean = roomHolder?.let {
        furniture.inside(it.convertPositionFrom(position, root), margin)
    } ?: false

    private fun placementPivot(holder: Entity, relic: Relic): Vector3? =
        furniture.placement(relic.entity.convertPositionTo(Vector3.ZERO, holder), carryLower, carryUpper)

    internal fun carriedBoxTarget(): Int? {
        val relic = carried ?: return null
        val holder = roomHolder ?: return null
        if (dropAnim != null) return null
        val pivot = relic.entity.convertPositionTo(Vector3.ZERO, holder)
        return boxCenters.indices.firstOrNull { index ->
            SortBoxLayout.acceptsDrop(boxCenters[index], pivot, carryLower, carryUpper)
        }
    }

    internal fun updatePlacementPreview(box: Int?, hasPlacementPose: Boolean) {
        val relic = carried
        val holder = roomHolder
        val footprint = when {
            !hasPlacementPose || relic == null || holder == null || dropAnim != null -> null
            box != null -> {
                val center = boxCenters[box]
                val rim = Vector3(center.x, SortBoxLayout.rimY(center) + 0.004f, center.z)
                PlacementFootprint(rim, SortBoxLayout.opening, SortBoxLayout.opening)
            }
            else -> placementPivot(holder, relic)?.let { PlacementFootprint.at(it, carryLower, carryUpper) }
        }
        placementPreview?.update(footprint)
    }

    internal fun putDown(index: Int): Boolean {
        val relic = carried ?: return putDownFailed(index, "not_carried")
        if (index != carriedIndex || dropAnim != null) return putDownFailed(index, "state_mismatch")
        val holder = roomHolder ?: return putDownFailed(index, "no_room")
        val parent = relic.entity.getParent() ?: return putDownFailed(index, "no_parent")
        val transform = relic.entity.components.get<TransformComponent>() ?: return putDownFailed(index, "no_transform")
        val rest = placementPivot(holder, relic) ?: return putDownFailed(index, "no_surface")
        transform.position = parent.convertPositionFrom(rest, holder)
        placementPreview?.update(null)
        carried = null
        carriedIndex = -1
        return true
    }

    /** 放不下时留下原因，真机 logcat 里一眼看出是被哪一步挡住的。 */
    private fun putDownFailed(index: Int, reason: String): Boolean {
        Log.i("BREATH_", "PUT_DOWN_FAIL index=$index reason=$reason")
        return false
    }

    fun dropInto(index: Int, box: Int) {
        if (index != carriedIndex) return
        val relic = carried ?: return
        val center = boxCenters.getOrNull(box) ?: return
        val holder = roomHolder ?: return
        val parent = relic.entity.getParent() ?: return
        val current = relic.entity.convertPositionTo(Vector3.ZERO, holder)
        val midpointOffset = (carryLower + carryUpper) * 0.5f
        val targetX = center.x - midpointOffset.x
        val targetZ = center.z - midpointOffset.z
        val above = Vector3(targetX, maxOf(current.y, SortBoxLayout.rimY(center) - carryLower.y + 0.002f), targetZ)
        val inside = Vector3(targetX, SortBoxLayout.baseY(center) - carryLower.y + 0.002f, targetZ)
        placementPreview?.update(null)
        dropAnim = DropAnim(
            relic.entity,
            parent.convertPositionFrom(current, holder),
            parent.convertPositionFrom(above, holder),
            parent.convertPositionFrom(inside, holder),
        )
    }

    /**
     * 广播线程直接结算落箱：瞬移到箱心并隐藏。
     * 模拟器的 update 帧回调会被运行时停摆，tickAnims 推不进去，
     * 表现为"HUD 装箱了、画面里遗物还在原地"；广播路径用它跳过动画。
     */
    fun settleDropInstant() {
        val anim = dropAnim ?: return
        anim.entity.components.get<TransformComponent>()?.position = anim.to
        anim.entity.enabled = false
        dropAnim = null
        carried = null
        carriedIndex = -1
    }

    /** 落箱与结尾动画推进；dt 秒。 */
    fun tickAnims(dt: Float) {
        dropAnim?.let { anim ->
            anim.t += dt / DROP_SECONDS
            if (anim.t >= 1f) {
                anim.entity.components.get<TransformComponent>()?.position = anim.to
                anim.entity.enabled = false
                dropAnim = null
                carried = null
                carriedIndex = -1
            } else {
                val alignDuration = 0.4f
                val position = if (anim.t < alignDuration) {
                    anim.from + (anim.aboveOpening - anim.from) * (anim.t / alignDuration)
                } else {
                    anim.aboveOpening + (anim.to - anim.aboveOpening) * ((anim.t - alignDuration) / (1f - alignDuration))
                }
                anim.entity.components.get<TransformComponent>()?.position = position
            }
        }
        if (endingT >= 0f) {
            endingT += dt
            when {
                endingT > 2.4f -> {
                    env?.scale = 0.35f
                    windowLight?.enabled = false
                }
                endingT > 0.9f -> {
                    env?.scale = 0.8f
                    lampFar?.enabled = false
                }
                endingT > 0.3f -> lampNear?.enabled = false
            }
        }
    }

    fun startEnding() {
        endingT = 0f
    }

    /** 再来一轮：遗物回原位、重新可见，灯全部点亮。 */
    fun reset() {
        placementPreview?.update(null)
        dropAnim = null
        carried = null
        carriedIndex = -1
        endingT = -1f
        // applyProgress 改过灯的强度，重玩必须一并复位，否则第二轮一开局就是暗的
        applyProgress(0, relics.size)
        windowLight?.enabled = true
        lampNear?.enabled = true
        lampFar?.enabled = true
        roomModel?.enabled = true
        mrTarget = null
        val holder = roomHolder
        relics.filterNotNull().forEach { relic ->
            val entity = relic.entity
            val transform = entity.components.get<TransformComponent>() ?: return@forEach
            if (entity.getParent() != relic.homeParent) entity.setParent(relic.homeParent)
            transform.position = relic.home
            transform.quaternion = relic.originalRotation
            transform.scaleVector = relic.originalScale
            entity.enabled = true
            if (mrMode && holder != null) {
                val scale = entity.convertScaleTo(Vector3.ONE, holder)
                val rotation = entity.convertRotationTo(Quat.identity(), holder)
                if (entity.getParent() != holder) entity.setParent(holder)
                transform.quaternion = rotation
                transform.scaleVector = scale
                val bounds = entity.getVisualBounds(holder)
                if (!bounds.isEmpty()) {
                    val size = maxOf(bounds.size.x, bounds.size.y, bounds.size.z)
                    if (size > 0.30f) transform.scaleVector = scale * (0.30f / size)
                }
                entity.enabled = false
            }
        }
        roomModel?.enabled = !mrMode
    }

    fun syncInteraction(state: SortState) {
        val canPick = state.isSorting && state.carried == null
        relics.forEachIndexed { index, relic ->
            relic?.entity?.setInteractable(canPick && index !in state.sortedSet && (!mrMode || index == mrTarget))
        }
        boxEntities.forEach { it.setInteractable(state.isSorting && state.carried != null) }
    }

    private fun Entity.setInteractable(interactable: Boolean) {
        val active = components.get<InteractableComponent>() != null
        if (active == interactable) return
        if (interactable) components.set(InteractableComponent())
        else components.remove(InteractableComponent::class.java)
    }

    private fun carryScaleFor(maxDim: Float): Float = if (maxDim <= 0f) 1f else min(1f, 0.38f / maxDim)

    private fun findNamed(entity: Entity, name: String): Entity? {
        if (entity.getName() == name) return entity
        for (child in entity.getChildren()) findNamed(child, name)?.let { return it }
        return null
    }

    /**
     * 隐藏建模工具留下的默认体。
     *
     * room.glb 的场景根节点里混着一个 Blender 默认立方体 `Cube`（2×2×2 米，浅灰无贴图）。
     * 它不是 `room` 子树的一部分，所以壳体透光改造覆盖不到它：玩家会看到一整块
     * 灰白色方板压在真实地板上，还挡在收纳箱前面。它跟作品内容无关，直接藏掉。
     */
    private fun hideTemplateLeftovers(model: Entity) {
        val hidden = mutableListOf<String>()
        for (child in model.getChildren()) {
            if (child.getName() in TemplateLeftovers.NODES) {
                child.enabled = false
                hidden += child.getName()
            }
        }
        if (hidden.isNotEmpty()) {
            Log.i("BREATH_", "TEMPLATE_LEFTOVERS hidden=$hidden")
        }
    }

    private fun countMaterials(entity: Entity, into: IntArray) {
        into[0] += entity.components.get<ModelComponent>()?.materials?.size ?: 0
        for (child in entity.getChildren()) countMaterials(child, into)
    }

    private fun materialCount(entity: Entity): Int {
        var n = entity.components.get<ModelComponent>()?.materials?.size ?: 0
        for (child in entity.getChildren()) n += materialCount(child)
        return n
    }

    fun destroy() {
        anchor.stop()
        root.destroy(true)
        boxVisuals?.close()
        boxVisuals = null
    }

    companion object {
        private const val DROP_SECONDS = 0.4f
        private const val WINDOW_LUMENS = 240f
    }
}
