package com.lingren.app.engine.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.lingren.app.engine.model.LingRenRect
import com.lingren.app.engine.model.LingRenTextLanguage
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * LingRen 原生视觉执行器：无障碍截图 + 纯 Kotlin 模板匹配 + ML Kit OCR。
 *
 * - 不依赖 OpenCV / ncnn / MediaProjection；
 * - 需要 Android 11（API 30）以上且无障碍服务已连接，否则 isAvailable() 为 false；
 * - OCR 引擎的客户端在 [close] 里释放，控制器或后端下线时调用。
 */
class LingRenVisionExecutor(
    private val context: Context,
    private val captureSource: ScreenCaptureSource = AccessibilityScreenCaptureSource(),
    private val ocrEngine: OcrEngine = MlKitOcrEngine(context),
) : VisionExecutor {

    private val appContext = context.applicationContext
    private val templateCache = ConcurrentHashMap<String, Bitmap>()

    override fun isAvailable(): Boolean = captureSource.isAvailable()

    override suspend fun findImage(
        templatePath: String,
        region: LingRenRect?,
        threshold: Int,
    ): VisionResult<ImageMatch> {
        if (!isAvailable()) return VisionResult.Failure("截屏能力不可用（需要 Android 11+ 并开启无障碍服务）")
        val template = loadTemplate(templatePath)
            ?: return VisionResult.Failure("模板图读取失败: $templatePath")

        val frame = captureSource.capture()
            ?: return VisionResult.Failure("截屏失败")
        return try {
            val area = clampRegion(region ?: frame.fullRect, frame.width, frame.height)
                ?: return VisionResult.Failure("检测区域无效")
            val match = TemplateMatcher.match(frame.bitmap, template, area, threshold)
            if (match != null) VisionResult.Found(match) else VisionResult.NotFound
        } finally {
            frame.bitmap.recycle()
        }
    }

    override suspend fun recognizeText(
        region: LingRenRect?,
        language: LingRenTextLanguage,
    ): VisionResult<List<TextBlock>> {
        if (!isAvailable()) return VisionResult.Failure("截屏能力不可用（需要 Android 11+ 并开启无障碍服务）")
        val frame = captureSource.capture()
            ?: return VisionResult.Failure("截屏失败")

        var cropped: Bitmap? = null
        return try {
            val area = clampRegion(region ?: frame.fullRect, frame.width, frame.height)
                ?: return VisionResult.Failure("识别区域无效")

            val source: Bitmap
            if (area.left == 0 && area.top == 0 && area.width == frame.width && area.height == frame.height) {
                source = frame.bitmap
            } else {
                cropped = Bitmap.createBitmap(frame.bitmap, area.left, area.top, area.width, area.height)
                source = cropped
            }

            val blocks = ocrEngine.recognize(source, language)
            if (blocks.isEmpty()) {
                return VisionResult.NotFound
            }
            // OCR 返回的是相对裁剪图的坐标，换算回屏幕坐标
            val shifted = blocks.map { block ->
                block.copy(
                    bounds = LingRenRect(
                        left = block.bounds.left + area.left,
                        top = block.bounds.top + area.top,
                        right = block.bounds.right + area.left,
                        bottom = block.bounds.bottom + area.top,
                    ),
                )
            }
            VisionResult.Found(shifted)
        } catch (t: Throwable) {
            VisionResult.Failure("文字识别异常: ${t.message ?: t.javaClass.simpleName}")
        } finally {
            cropped?.recycle()
            frame.bitmap.recycle()
        }
    }

    override suspend fun findText(
        text: String,
        region: LingRenRect?,
        language: LingRenTextLanguage,
        fuzzy: Boolean,
    ): VisionResult<TextBlock> {
        val query = text.trim()
        if (query.isEmpty()) return VisionResult.Failure("要查找的文字为空")

        return when (val result = recognizeText(region, language)) {
            is VisionResult.Failure -> result
            VisionResult.NotFound -> VisionResult.NotFound
            is VisionResult.Found -> {
                val hit = result.value.firstOrNull { block ->
                    val candidate = block.text.trim()
                    if (fuzzy) {
                        candidate.contains(query, ignoreCase = true)
                    } else {
                        candidate.equals(query, ignoreCase = true)
                    }
                }
                if (hit != null) VisionResult.Found(hit) else VisionResult.NotFound
            }
        }
    }

    /** 释放模板位图与 OCR 客户端。 */
    fun close() {
        templateCache.values.forEach { if (!it.isRecycled) it.recycle() }
        templateCache.clear()
        (ocrEngine as? MlKitOcrEngine)?.close()
    }

    private fun loadTemplate(path: String): Bitmap? {
        val key = path.trim()
        if (key.isEmpty()) return null
        templateCache[key]?.let { if (!it.isRecycled) return it }

        val decoded = try {
            when {
                key.startsWith("content://") -> {
                    appContext.contentResolver.openInputStream(Uri.parse(key))?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }
                key.startsWith("file://") -> BitmapFactory.decodeFile(Uri.parse(key).path)
                else -> {
                    val file = File(key)
                    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                }
            }
        } catch (_: Throwable) {
            null
        } ?: return null

        // 统一转成 ARGB_8888 软件位图，保证 getPixels 可读
        val readable = if (decoded.config == Bitmap.Config.ARGB_8888 && !decoded.isRecycled) {
            decoded
        } else {
            decoded.copy(Bitmap.Config.ARGB_8888, false)?.also { decoded.recycle() }
        } ?: return null

        // 缓存上限 16 张模板，超出直接复用旧缓存（不主动淘汰，模板图通常很小）
        if (templateCache.size < MAX_CACHED_TEMPLATES) {
            templateCache[key] = readable
        }
        return readable
    }

    private fun clampRegion(region: LingRenRect, width: Int, height: Int): LingRenRect? {
        val left = region.left.coerceIn(0, width)
        val top = region.top.coerceIn(0, height)
        val right = region.right.coerceIn(0, width)
        val bottom = region.bottom.coerceIn(0, height)
        if (right <= left || bottom <= top) return null
        return LingRenRect(left, top, right, bottom)
    }

    private companion object {
        const val MAX_CACHED_TEMPLATES = 16
    }
}
