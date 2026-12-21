package com.lingren.app.engine.vision

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.lingren.app.engine.model.LingRenRect
import com.lingren.app.engine.model.LingRenTextLanguage
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** OCR 引擎抽象：把一张位图识别成文字行列表。 */
fun interface OcrEngine {
    /** 失败返回 emptyList，不抛异常。 */
    suspend fun recognize(bitmap: Bitmap, language: LingRenTextLanguage): List<TextBlock>
}

/**
 * ML Kit 文字识别实现（中文模型 + 拉丁模型，模型随 APK 打包，离线可用）。
 *
 * 坐标：传入的 bitmap 就是待识别区域裁出来的图，这里返回的 bounds 是相对该图左上角的坐标；
 * 调用方 [LingRenVisionExecutor] 负责再加回区域偏移，换算成屏幕坐标。
 */
class MlKitOcrEngine(context: Context) : OcrEngine {

    private val appContext = context.applicationContext

    private val chineseClient by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    private val latinClient by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    override suspend fun recognize(
        bitmap: Bitmap,
        language: LingRenTextLanguage,
    ): List<TextBlock> {
        val client = when (language) {
            LingRenTextLanguage.LATIN -> latinClient
            LingRenTextLanguage.CHINESE, LingRenTextLanguage.AUTO -> chineseClient
        }
        val image = InputImage.fromBitmap(bitmap, 0)
        val text = suspendCancellableCoroutine<Text?> { cont ->
            client.process(image)
                .addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                .addOnCanceledListener { if (cont.isActive) cont.resume(null) }
        } ?: return emptyList()
        return text.toBlocks()
    }

    private fun Text.toBlocks(): List<TextBlock> {
        val blocks = ArrayList<TextBlock>()
        for (block in textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox ?: continue
                val content = line.text.trim()
                if (content.isEmpty()) continue
                blocks.add(
                    TextBlock(
                        text = content,
                        bounds = LingRenRect(box.left, box.top, box.right, box.bottom),
                        confidence = lineConfidence(line),
                    ),
                )
            }
        }
        return blocks
    }

    /** ML Kit 的 Line 不保证有置信度，拿元素的置信度求平均，拿不到就记 0（未知）。 */
    private fun lineConfidence(line: Text.Line): Double {
        val elements = line.elements
        if (elements.isEmpty()) return 0.0
        var sum = 0.0
        var count = 0
        for (element in elements) {
            // ML Kit 的 Element.confidence 在不同版本里可能是可空 Float，这里显式按可空处理
            val c: Float? = element.confidence
            if (c != null && c >= 0f) {
                sum += c
                count++
            }
        }
        return if (count == 0) 0.0 else sum / count
    }

    /** 释放 ML Kit 客户端；控制器销毁或后端下线时调用。 */
    fun close() {
        chineseClient.close()
        latinClient.close()
    }

    @Suppress("unused")
    private val keepContext = appContext
}
