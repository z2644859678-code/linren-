package com.lingren.app.engine.fusion

import com.lingren.app.engine.GestureExecutor
import com.lingren.app.engine.GestureResult
import com.lingren.app.engine.model.LingRenPoint
import com.lingren.app.engine.model.LingRenRect
import com.lingren.app.engine.model.LingRenScript
import com.lingren.app.engine.model.LingRenTextLanguage
import com.lingren.app.engine.vision.ImageMatch
import com.lingren.app.engine.vision.TextBlock
import com.lingren.app.engine.vision.VisionExecutor
import com.lingren.app.engine.vision.VisionResult

/**
 * 融合层的执行路由器：控制器只认这一个 GestureExecutor，具体手势交给当前选中的后端。
 *
 * 选择规则：
 * 1. start(script) 时调用 [prepareFor]，按脚本所需能力从注册表里挑权重最高的可用后端并记住；
 * 2. 每次派发前再确认该后端仍可用且支持此能力，否则退回注册表按能力重新选（不再记得旧结果）；
 * 3. 没有任何后端支持时返回 Failure，控制器会进入 ERROR 并显示原因，不会静默不动。
 *
 * 所有权重判断都由 [EngineBackendRegistry] 负责，这里不写死任何后端名字。
 */
class BackendRouterExecutor(
    private val registry: EngineBackendRegistry,
) : GestureExecutor, BackendAwareExecutor, VisionExecutor {

    @Volatile
    private var selected: EngineBackend? = null

    @Volatile
    override var selectionReason: String? = null
        private set

    /** 当前选中的后端 id，没有则为 null。给诊断用。 */
    val activeBackendId: String?
        get() = selected?.id

    override fun prepareFor(script: LingRenScript): Boolean {
        val required = script.requiredCapabilities()
        val picked = registry.select(required)
        selected = picked
        selectionReason = if (picked != null) {
            "「${script.name}」由 ${picked.displayName} 执行（所需能力: ${required.joinToString { it.label }}）"
        } else {
            "没有任何可用后端同时支持: ${required.joinToString { it.label }}"
        }
        return picked != null
    }

    override fun isReady(): Boolean {
        val current = selected
        if (current != null && current.isAvailable() && current.executor()?.isReady() == true) return true
        return registry.available().any { it.executor()?.isReady() == true }
    }

    override suspend fun click(point: LingRenPoint): GestureResult =
        dispatch(EngineCapability.CLICK) { it.click(point) }

    override suspend fun longPress(point: LingRenPoint, durationMs: Long): GestureResult =
        dispatch(EngineCapability.LONG_PRESS) { it.longPress(point, durationMs) }

    override suspend fun swipe(
        start: LingRenPoint,
        end: LingRenPoint,
        durationMs: Long,
    ): GestureResult = dispatch(EngineCapability.SWIPE) { it.swipe(start, end, durationMs) }

    // ---- 视觉能力（图像识别 / OCR）路由 ----

    override fun isAvailable(): Boolean {
        val current = selected
        if (current != null && current.vision()?.isAvailable() == true) return true
        return registry.available().any { it.vision()?.isAvailable() == true }
    }

    override suspend fun findImage(
        templatePath: String,
        region: LingRenRect?,
        threshold: Int,
    ): VisionResult<ImageMatch> =
        dispatchVision(EngineCapability.IMAGE_DETECTION) { it.findImage(templatePath, region, threshold) }

    override suspend fun recognizeText(
        region: LingRenRect?,
        language: LingRenTextLanguage,
    ): VisionResult<List<TextBlock>> =
        dispatchVision(EngineCapability.OCR) { it.recognizeText(region, language) }

    override suspend fun findText(
        text: String,
        region: LingRenRect?,
        language: LingRenTextLanguage,
        fuzzy: Boolean,
    ): VisionResult<TextBlock> =
        dispatchVision(EngineCapability.OCR) { it.findText(text, region, language, fuzzy) }

    /** 当前融合状态快照，供诊断/日志使用。 */
    fun report(): EngineFusionReport = registry.report(activeBackendId)

    private fun visionBackendFor(capability: EngineCapability): EngineBackend? {
        val current = selected
        if (current != null && current.isAvailable() && current.capabilities.contains(capability) && current.vision() != null) {
            return current
        }
        return registry.available().firstOrNull {
            it.capabilities.contains(capability) && it.vision() != null
        }
    }

    private suspend fun <T> dispatchVision(
        capability: EngineCapability,
        call: suspend (VisionExecutor) -> VisionResult<T>,
    ): VisionResult<T> {
        val backend = visionBackendFor(capability)
            ?: return VisionResult.Failure("没有可用的执行后端支持「${capability.label}」")
        val vision = backend.vision()
            ?: return VisionResult.Failure("后端 ${backend.displayName} 尚未接入视觉能力")
        if (!vision.isAvailable()) {
            return VisionResult.Failure("${backend.displayName} 的视觉能力当前不可用（需要 Android 11+ 且无障碍服务已连接）")
        }
        return call(vision)
    }

    private fun backendFor(capability: EngineCapability): EngineBackend? {
        val current = selected
        if (current != null && current.isAvailable() && current.capabilities.contains(capability)) {
            return current
        }
        return registry.select(setOf(capability))
    }

    private suspend fun dispatch(
        capability: EngineCapability,
        call: suspend (GestureExecutor) -> GestureResult,
    ): GestureResult {
        val backend = backendFor(capability)
            ?: return GestureResult.Failure("没有可用的执行后端支持「${capability.label}」")
        val executor = backend.executor()
            ?: return GestureResult.Failure("后端 ${backend.displayName} 尚未接入执行器")
        if (!executor.isReady()) return GestureResult.ServiceUnavailable
        return call(executor)
    }
}
