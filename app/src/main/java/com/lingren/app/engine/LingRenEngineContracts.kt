package com.lingren.app.engine

import android.content.Context
import android.provider.Settings
import com.lingren.app.engine.model.LingRenAction
import com.lingren.app.engine.model.LingRenPoint
import com.lingren.app.engine.model.LingRenScript
import kotlinx.coroutines.flow.StateFlow

/** 引擎当前所处阶段。 */
enum class EngineStatus { IDLE, RUNNING, PAUSED, STOPPED, ERROR }

/** 对外可观察的运行状态，UI 只读这一份。 */
data class LingRenEngineState(
    val status: EngineStatus = EngineStatus.IDLE,
    val scriptId: String? = null,
    val loopIndex: Int = 0,
    val actionIndex: Int = 0,
    val actionName: String? = null,
    val message: String? = null,
)

/** 运行统计。 */
data class LingRenEngineStats(
    val elapsedMs: Long = 0L,
    val loopCount: Int = 0,
    val actionCount: Int = 0,
    val failedCount: Int = 0,
)

/** 手势执行结果。 */
sealed interface GestureResult {
    data object Success : GestureResult
    data object ServiceUnavailable : GestureResult
    data class Failure(val reason: String) : GestureResult
}

/**
 * LingRen 自己的手势执行器抽象。
 * 目前由原生 dispatchGesture 实现；Smart-AutoClicker 的引擎以后接在这里，UI 与控制器无感知。
 */
interface GestureExecutor {
    fun isReady(): Boolean

    /** 普通点击。不再通过时长隐含长按语义。 */
    suspend fun click(point: LingRenPoint): GestureResult

    /** 长按，durationMs 为按住时长。 */
    suspend fun longPress(point: LingRenPoint, durationMs: Long): GestureResult

    /** 直线滑动，durationMs 为从起点到终点的时长。 */
    suspend fun swipe(start: LingRenPoint, end: LingRenPoint, durationMs: Long): GestureResult
}

/** 可测试时钟：控制器不直接依赖 SystemClock。 */
interface EngineClock {
    fun elapsedRealtime(): Long
}

/** 控制器：开始、暂停、继续、停止、重置。 */
interface ClickEngineController {
    val state: StateFlow<LingRenEngineState>
    val stats: StateFlow<LingRenEngineStats>

    fun start(script: LingRenScript)
    fun pause()
    fun resume()
    fun stop()
    fun reset()
}

/** 脚本仓库，先只给内存实现，不打数据库。 */
interface ScriptRepository {
    fun list(): List<LingRenScript>
    fun get(id: String): LingRenScript?
    fun save(script: LingRenScript)
    fun delete(id: String)
}

/** 无障碍服务是否已在系统设置中开启。 */
fun isAccessibilityEnabled(context: Context): Boolean {
    val expected = context.packageName + "/" + LingRenAccessibilityService::class.java.name
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ) ?: return false
    return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
}
