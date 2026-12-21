package com.lingren.app.engine.vision

import android.graphics.Bitmap
import com.lingren.app.engine.model.LingRenPoint
import com.lingren.app.engine.model.LingRenRect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 纯 Kotlin 模板匹配（不依赖 OpenCV / ncnn）。
 *
 * 第一版策略：
 * - 尺度固定 1:1（模板按原始像素找），不做多尺度缩放；
 * - 先按 step 粗扫，再在最佳点附近 step=1 精修；
 * - 相似度采样模板内均匀网格的像素（最多 14x14 个采样点），用 RGB 平均绝对差换算成 0..1 置信度。
 *
 * 这是为"可运行、可编译"服务的第一版实现，精度不如 Smart-AutoClicker 的 OpenCV 匹配，
 * 但接口相同，后续可以直接换 [VisionExecutor] 的后端实现。
 */
internal object TemplateMatcher {

    private const val SAMPLE_AXIS = 14
    private const val COARSE_MIN_STEP = 3

    fun match(
        screen: Bitmap,
        template: Bitmap,
        region: LingRenRect,
        threshold: Int,
    ): ImageMatch? {
        val rect = clampRegion(region, screen.width, screen.height) ?: return null
        val tw = template.width
        val th = template.height
        if (tw <= 0 || th <= 0 || tw > rect.width || th > rect.height) return null

        val screenPixels = IntArray(rect.width * rect.height)
        screen.getPixels(screenPixels, 0, rect.width, rect.left, rect.top, rect.width, rect.height)
        val templatePixels = IntArray(tw * th)
        template.getPixels(templatePixels, 0, tw, 0, 0, tw, th)

        val samples = buildSamples(tw, th)
        val maxOffsetX = rect.width - tw
        val maxOffsetY = rect.height - th
        val coarseStep = max(COARSE_MIN_STEP, minOf(tw, th) / 8)

        var bestX = 0
        var bestY = 0
        var bestScore = -1.0

        var oy = 0
        while (oy <= maxOffsetY) {
            var ox = 0
            while (ox <= maxOffsetX) {
                val score = similarity(screenPixels, rect.width, templatePixels, tw, samples, ox, oy)
                if (score > bestScore) {
                    bestScore = score
                    bestX = ox
                    bestY = oy
                }
                ox += coarseStep
            }
            oy += coarseStep
        }

        // 精修：在粗扫最优点 ±coarseStep 内逐像素找
        val refineLeft = max(0, bestX - coarseStep)
        val refineRight = minOf(maxOffsetX, bestX + coarseStep)
        val refineTop = max(0, bestY - coarseStep)
        val refineBottom = minOf(maxOffsetY, bestY + coarseStep)
        for (ry in refineTop..refineBottom) {
            for (rx in refineLeft..refineRight) {
                val score = similarity(screenPixels, rect.width, templatePixels, tw, samples, rx, ry)
                if (score > bestScore) {
                    bestScore = score
                    bestX = rx
                    bestY = ry
                }
            }
        }

        val confidencePct = (bestScore.coerceIn(0.0, 1.0)) * 100.0
        if (confidencePct < threshold) return null

        val centerX = rect.left + bestX + tw / 2
        val centerY = rect.top + bestY + th / 2
        return ImageMatch(
            center = LingRenPoint(centerX, centerY),
            width = tw,
            height = th,
            confidence = bestScore,
        )
    }

    /** 把区域裁到屏幕范围内；完全在屏幕外或非法时返回 null。 */
    fun clampRegion(region: LingRenRect, screenWidth: Int, screenHeight: Int): LingRenRect? {
        if (screenWidth <= 0 || screenHeight <= 0) return null
        val left = region.left.coerceIn(0, screenWidth)
        val top = region.top.coerceIn(0, screenHeight)
        val right = region.right.coerceIn(0, screenWidth)
        val bottom = region.bottom.coerceIn(0, screenHeight)
        if (right <= left || bottom <= top) return null
        return LingRenRect(left, top, right, bottom)
    }

    private fun buildSamples(tw: Int, th: Int): IntArray {
        val cols = minOf(SAMPLE_AXIS, tw)
        val rows = minOf(SAMPLE_AXIS, th)
        val points = ArrayList<Int>(cols * rows * 2)
        for (r in 0 until rows) {
            val y = if (rows == 1) th / 2 else (r * (th - 1)) / (rows - 1)
            for (c in 0 until cols) {
                val x = if (cols == 1) tw / 2 else (c * (tw - 1)) / (cols - 1)
                points.add(x)
                points.add(y)
            }
        }
        return points.toIntArray()
    }

    private fun similarity(
        screen: IntArray,
        screenWidth: Int,
        template: IntArray,
        templateWidth: Int,
        samples: IntArray,
        offsetX: Int,
        offsetY: Int,
    ): Double {
        var totalDiff = 0L
        var i = 0
        while (i < samples.size) {
            val sx = samples[i]
            val sy = samples[i + 1]
            val sp = screen[(offsetY + sy) * screenWidth + (offsetX + sx)]
            val tp = template[sy * templateWidth + sx]
            totalDiff += channelDiff(sp, tp)
            i += 2
        }
        val count = samples.size / 2
        if (count == 0) return 0.0
        val averageDiff = totalDiff.toDouble() / (count * 3.0)
        return 1.0 - averageDiff / 255.0
    }

    private fun channelDiff(a: Int, b: Int): Int {
        val dr = abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF))
        val dg = abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF))
        val db = abs((a and 0xFF) - (b and 0xFF))
        return dr + dg + db
    }

    /** 置信度换算成 0..100 的整数百分比，给日志/文案用。 */
    fun toPercent(confidence: Double): Int = (confidence.coerceIn(0.0, 1.0) * 100.0).roundToInt()
}
