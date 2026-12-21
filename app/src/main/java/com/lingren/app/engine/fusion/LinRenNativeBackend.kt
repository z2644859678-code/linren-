package com.lingren.app.engine.fusion

import com.lingren.app.engine.GestureExecutor
import com.lingren.app.engine.LingRenAccessibilityService
import com.lingren.app.engine.gesture.AccessibilityGestureExecutor
import com.lingren.app.engine.vision.LingRenVisionExecutor
import com.lingren.app.engine.vision.VisionExecutor

/**
 * LingRen 原生后端：手势走 AccessibilityService.dispatchGesture，
 * 视觉走无障碍截图 + 纯 Kotlin 模板匹配 + ML Kit OCR。
 * 权重最高（priority 0），原生能做的都由它负责，Smart 后端只在它不具备的能力上兜底。
 */
class LinRenNativeBackend(
    private val executorFactory: () -> GestureExecutor = { AccessibilityGestureExecutor() },
    private val visionFactory: () -> VisionExecutor? = { defaultVision() },
) : EngineBackend {

    override val id: String = ID
    override val displayName: String = "LingRen 原生"
    override val priority: Int = PRIORITY
    override val capabilities: Set<EngineCapability> = setOf(
        EngineCapability.CLICK,
        EngineCapability.LONG_PRESS,
        EngineCapability.SWIPE,
        EngineCapability.WAIT,
        EngineCapability.IMAGE_DETECTION,
        EngineCapability.OCR,
        EngineCapability.SCREEN_CAPTURE,
    )

    private val cached: GestureExecutor by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { executorFactory() }

    @Volatile
    private var cachedVision: VisionExecutor? = null

    override fun isAvailable(): Boolean = true

    override fun executor(): GestureExecutor = cached

    override fun vision(): VisionExecutor? {
        cachedVision?.let { return it }
        val created = visionFactory() ?: return null
        cachedVision = created
        return created
    }

    companion object {
        const val ID = "lingren-native"
        const val PRIORITY = 0

        /**
         * 视觉执行器需要 Context 创建 ML Kit 客户端，而它只在无障碍服务已连接时有意义，
         * 所以从服务实例取 applicationContext；服务没连上时返回 null，OCR 会给出明确失败原因。
         */
        private fun defaultVision(): VisionExecutor? {
            val context = LingRenAccessibilityService.instance?.applicationContext ?: return null
            return LingRenVisionExecutor(context)
        }
    }
}
