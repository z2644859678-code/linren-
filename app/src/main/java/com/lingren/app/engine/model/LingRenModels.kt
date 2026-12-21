package com.lingren.app.engine.model

/** 屏幕坐标点，单位 px。 */
data class LingRenPoint(val x: Int, val y: Int) {
    fun isValid(): Boolean = x >= 0 && y >= 0
}

/** 屏幕区域，单位 px；右下角为开区间。 */
data class LingRenRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val center: LingRenPoint get() = LingRenPoint(left + width / 2, top + height / 2)

    fun isValid(): Boolean = left >= 0 && top >= 0 && right > left && bottom > top
}

/** OCR 识别语言。AUTO 走中英混合识别（中文模型自带拉丁字母）。 */
enum class LingRenTextLanguage(val label: String) {
    AUTO("自动"),
    CHINESE("中文"),
    LATIN("拉丁"),
}

/** 单个动作的重复配置。 */
data class LingRenRepeat(
    val count: Int = 1,
    val infinite: Boolean = false,
    val intervalMs: Long = 0L,
) {
    fun isValid(): Boolean = infinite || count in 1..MAX_REPEAT_COUNT
}

/** 脚本级循环配置。 */
data class LingRenLoopConfig(
    val count: Int = 1,
    val infinite: Boolean = false,
    /** 每轮结束后的间隔。 */
    val intervalMs: Long = 0L,
    /** 单次运行的最长时长，0 表示不限。 */
    val maxDurationMs: Long = 0L,
) {
    fun isValid(): Boolean = infinite || count in 1..MAX_REPEAT_COUNT
}

/**
 * LingRen 自己的动作模型。
 * 不依赖 Smart-AutoClicker 的任何类型，UI 与控制器只认这一套。
 */
sealed interface LingRenAction {
    val id: String
    val name: String
    val repeat: LingRenRepeat

    fun isValid(): Boolean

    /** 单点点击 / 短按。 */
    data class Click(
        override val id: String,
        val point: LingRenPoint,
        override val name: String = "点击",
        override val repeat: LingRenRepeat = LingRenRepeat(),
        val pressDurationMs: Long = DEFAULT_PRESS_MS,
    ) : LingRenAction {
        override fun isValid(): Boolean = point.isValid() && pressDurationMs in 1..MAX_PRESS_MS && repeat.isValid()
    }

    /** 长按。 */
    data class LongPress(
        override val id: String,
        val point: LingRenPoint,
        override val name: String = "长按",
        override val repeat: LingRenRepeat = LingRenRepeat(),
        val pressDurationMs: Long = DEFAULT_LONG_PRESS_MS,
    ) : LingRenAction {
        override fun isValid(): Boolean = point.isValid() && pressDurationMs in 1..MAX_PRESS_MS && repeat.isValid()
    }

    /** 直线滑动。 */
    data class Swipe(
        override val id: String,
        val from: LingRenPoint,
        val to: LingRenPoint,
        override val name: String = "滑动",
        override val repeat: LingRenRepeat = LingRenRepeat(),
        val durationMs: Long = DEFAULT_SWIPE_MS,
    ) : LingRenAction {
        override fun isValid(): Boolean =
            from.isValid() && to.isValid() && durationMs in 1..MAX_GESTURE_MS && repeat.isValid()
    }

    /** 找图：在屏幕（或指定区域）里找模板图，命中后按配置点击命中点。 */
    data class FindImage(
        override val id: String,
        /** 模板图文件路径或 content URI 字符串。 */
        val templatePath: String,
        override val name: String = "找图",
        override val repeat: LingRenRepeat = LingRenRepeat(),
        /** null 表示整屏。 */
        val region: LingRenRect? = null,
        /** 0..100，越高越严格。 */
        val threshold: Int = DEFAULT_IMAGE_THRESHOLD,
        /** 在这么久之内反复找，超时视为失败。 */
        val timeoutMs: Long = DEFAULT_FIND_TIMEOUT_MS,
        /** 命中后是否点击命中点。 */
        val tapOnMatch: Boolean = true,
    ) : LingRenAction {
        override fun isValid(): Boolean =
            templatePath.isNotBlank() &&
                threshold in MIN_IMAGE_THRESHOLD..MAX_IMAGE_THRESHOLD &&
                timeoutMs in 1..MAX_FIND_TIMEOUT_MS &&
                (region == null || region.isValid()) &&
                repeat.isValid()
    }

    /** 找字（OCR）：识别区域内文字并匹配，命中后按配置点击命中点。 */
    data class FindText(
        override val id: String,
        val text: String,
        override val name: String = "找字",
        override val repeat: LingRenRepeat = LingRenRepeat(),
        /** null 表示整屏。 */
        val region: LingRenRect? = null,
        val language: LingRenTextLanguage = LingRenTextLanguage.AUTO,
        /** true 用包含匹配；false 要求整体相等（忽略首尾空白与大小写）。 */
        val fuzzy: Boolean = false,
        val timeoutMs: Long = DEFAULT_FIND_TIMEOUT_MS,
        val tapOnMatch: Boolean = true,
    ) : LingRenAction {
        override fun isValid(): Boolean =
            text.isNotBlank() &&
                timeoutMs in 1..MAX_FIND_TIMEOUT_MS &&
                (region == null || region.isValid()) &&
                repeat.isValid()
    }

    /** 等待。 */
    data class Wait(
        override val id: String,
        val durationMs: Long = DEFAULT_WAIT_MS,
        override val name: String = "等待",
        override val repeat: LingRenRepeat = LingRenRepeat(),
    ) : LingRenAction {
        override fun isValid(): Boolean = durationMs in 1..MAX_WAIT_MS
    }
}

/** 一份可执行的脚本。 */
data class LingRenScript(
    val id: String,
    val name: String,
    val actions: List<LingRenAction> = emptyList(),
    val loop: LingRenLoopConfig = LingRenLoopConfig(),
) {
    fun isValid(): Boolean = name.isNotBlank() && actions.isNotEmpty() && actions.all { it.isValid() } && loop.isValid()
}

const val MAX_REPEAT_COUNT: Int = 99999
const val DEFAULT_PRESS_MS: Long = 60L
const val DEFAULT_LONG_PRESS_MS: Long = 600L
const val DEFAULT_SWIPE_MS: Long = 300L
const val DEFAULT_WAIT_MS: Long = 1000L
const val MAX_PRESS_MS: Long = 10_000L
const val MAX_GESTURE_MS: Long = 59_000L
const val MAX_WAIT_MS: Long = 3_600_000L
const val DEFAULT_IMAGE_THRESHOLD: Int = 80
const val MIN_IMAGE_THRESHOLD: Int = 1
const val MAX_IMAGE_THRESHOLD: Int = 100
const val DEFAULT_FIND_TIMEOUT_MS: Long = 5_000L
const val MAX_FIND_TIMEOUT_MS: Long = 600_000L
const val FIND_RETRY_INTERVAL_MS: Long = 250L
