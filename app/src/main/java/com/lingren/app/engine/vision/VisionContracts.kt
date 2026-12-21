package com.lingren.app.engine.vision

import android.graphics.Bitmap
import com.lingren.app.engine.model.LingRenPoint
import com.lingren.app.engine.model.LingRenRect
import com.lingren.app.engine.model.LingRenTextLanguage

/**
 * 屏幕帧。bitmap 必须是软件位图（ARGB_8888），模板匹配与 OCR 都要读像素。
 */
data class ScreenFrame(
    val bitmap: Bitmap,
    val timestampMs: Long,
) {
    val width: Int get() = bitmap.width
    val height: Int get() = bitmap.height

    /** 整屏区域。 */
    val fullRect: LingRenRect get() = LingRenRect(0, 0, bitmap.width, bitmap.height)
}

/** 屏幕帧来源。与手势执行器解耦，方便替换（无障碍截图 / 测试假实现）。 */
interface ScreenCaptureSource {
    fun isAvailable(): Boolean

    /** 截一帧；失败返回 null，不抛异常。 */
    suspend fun capture(): ScreenFrame?
}

/** 图像识别命中结果。center 是屏幕坐标。 */
data class ImageMatch(
    val center: LingRenPoint,
    val width: Int,
    val height: Int,
    /** 0.0..1.0。 */
    val confidence: Double,
)

/** OCR 识别出的一行文字。bounds 是屏幕坐标。 */
data class TextBlock(
    val text: String,
    val bounds: LingRenRect,
    val confidence: Double = 0.0,
) {
    val center: LingRenPoint get() = bounds.center
}

/** 视觉能力调用结果。 */
sealed interface VisionResult<out T> {
    /** 命中 / 成功。 */
    data class Found<T>(val value: T) : VisionResult<T>

    /** 当前这一帧没找到。调用方可以再试。 */
    data object NotFound : VisionResult<Nothing>

    /** 能力不可用或执行异常，重试无意义。 */
    data class Failure(val reason: String) : VisionResult<Nothing>
}

/**
 * LingRen 的视觉能力接口：图像识别（模板匹配）+ OCR（文字识别）。
 * UI 与控制器只认这个接口；具体实现（原生 Accessibility + ML Kit，或未来 Smart 的 ncnn 引擎）由后端提供。
 */
interface VisionExecutor {
    /** 视觉通道是否就绪（无障碍截图可用、识别引擎可创建）。 */
    fun isAvailable(): Boolean

    /** 在屏幕 region（null 为整屏）里找模板图。threshold 为 1..100。 */
    suspend fun findImage(
        templatePath: String,
        region: LingRenRect?,
        threshold: Int,
    ): VisionResult<ImageMatch>

    /** 识别屏幕 region 内所有文字。 */
    suspend fun recognizeText(
        region: LingRenRect?,
        language: LingRenTextLanguage,
    ): VisionResult<List<TextBlock>>

    /** 识别并匹配指定文字。fuzzy = true 用包含匹配，否则忽略首尾空白与大小写后相等。 */
    suspend fun findText(
        text: String,
        region: LingRenRect?,
        language: LingRenTextLanguage,
        fuzzy: Boolean,
    ): VisionResult<TextBlock>
}
