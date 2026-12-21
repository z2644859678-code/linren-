package com.lingren.app.engine

import com.lingren.app.engine.fusion.BackendAwareExecutor
import com.lingren.app.engine.model.FIND_RETRY_INTERVAL_MS
import com.lingren.app.engine.model.LingRenAction
import com.lingren.app.engine.model.LingRenScript
import com.lingren.app.engine.vision.TextBlock
import com.lingren.app.engine.vision.VisionExecutor
import com.lingren.app.engine.vision.VisionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * LingRen 的调度状态机：循环、暂停、继续、停止、重置、统计。
 * 只用 LingRen 自己的模型与 GestureExecutor，不接触 Smart-AutoClicker 的任何类型。
 *
 * 设计约定：
 * - 所有公开方法都可以在主线程连续调用，重复调用是幂等的（防连点）。
 * - runToken 用来隔离旧协程：stop()/reset() 之后旧协程的 finally 不会覆盖新状态。
 * - 手势返回 Failure 时立即中止并进入 ERROR，UI 一定回到可操作状态。
 */
class ClickEngineControllerImpl(
    private val executor: GestureExecutor,
    private val clock: EngineClock = SystemEngineClock(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    /** 视觉执行器；默认复用实现了 [VisionExecutor] 的融合层路由器。 */
    private val vision: VisionExecutor? = executor as? VisionExecutor,
) : ClickEngineController {

    private val _state = MutableStateFlow(LingRenEngineState())
    override val state: StateFlow<LingRenEngineState> = _state.asStateFlow()

    private val _stats = MutableStateFlow(LingRenEngineStats())
    override val stats: StateFlow<LingRenEngineStats> = _stats.asStateFlow()

    /** true 表示暂停闸门关闭，动作开始前挂起。 */
    private val paused = MutableStateFlow(false)

    /** 每次 start / stop / reset 递增；旧协程收尾时凭它判断自己是否已过期。 */
    @Volatile
    private var runToken: Int = 0

    private var job: Job? = null
    private var startedAtMs: Long = 0L
    private var pausedAtMs: Long = 0L
    private var pausedTotalMs: Long = 0L

    override fun start(script: LingRenScript) {
        val current = _state.value.status
        if (current == EngineStatus.RUNNING || current == EngineStatus.PAUSED) return

        if (!script.isValid()) {
            _state.value = LingRenEngineState(
                status = EngineStatus.ERROR,
                scriptId = script.id,
                message = "脚本无效",
            )
            return
        }

        // 融合层：按脚本内容选定后端（LingRen 原生优先，Smart-AutoClicker 次之）。
        if (executor is BackendAwareExecutor && !executor.prepareFor(script)) {
            _state.value = LingRenEngineState(
                status = EngineStatus.ERROR,
                scriptId = script.id,
                message = executor.selectionReason ?: "当前没有可用执行后端支持该脚本",
            )
            return
        }

        if (!executor.isReady()) {
            _state.value = LingRenEngineState(
                status = EngineStatus.ERROR,
                scriptId = script.id,
                message = "无障碍服务未就绪，请确认已开启无障碍权限",
            )
            return
        }

        val token = ++runToken
        job?.cancel()
        paused.value = false
        pausedAtMs = 0L
        pausedTotalMs = 0L
        startedAtMs = clock.elapsedRealtime()
        _stats.value = LingRenEngineStats()
        _state.value = LingRenEngineState(
            status = EngineStatus.RUNNING,
            scriptId = script.id,
            message = (executor as? BackendAwareExecutor)?.selectionReason,
        )
        job = scope.launch { runScript(script, token) }
    }

    override fun pause() {
        if (_state.value.status != EngineStatus.RUNNING) return
        pausedAtMs = clock.elapsedRealtime()
        paused.value = true
        refreshElapsed()
        _state.update { it.copy(status = EngineStatus.PAUSED, message = "已暂停") }
    }

    override fun resume() {
        if (_state.value.status != EngineStatus.PAUSED) return
        if (pausedAtMs > 0L) {
            pausedTotalMs += clock.elapsedRealtime() - pausedAtMs
            pausedAtMs = 0L
        }
        paused.value = false
        _state.update { it.copy(status = EngineStatus.RUNNING, message = null) }
    }

    override fun stop() {
        val status = _state.value.status
        if (status != EngineStatus.RUNNING && status != EngineStatus.PAUSED) return

        if (pausedAtMs > 0L) {
            pausedTotalMs += clock.elapsedRealtime() - pausedAtMs
            pausedAtMs = 0L
        }
        paused.value = false
        runToken++
        refreshElapsed()
        job?.cancel()
        job = null
        _state.update { it.copy(status = EngineStatus.STOPPED, message = "已停止") }
    }

    override fun reset() {
        runToken++
        job?.cancel()
        job = null
        paused.value = false
        pausedAtMs = 0L
        pausedTotalMs = 0L
        startedAtMs = 0L
        _state.value = LingRenEngineState()
        _stats.value = LingRenEngineStats()
    }

    private suspend fun runScript(script: LingRenScript, token: Int) = coroutineScope {
        val ticker = launch {
            while (isActive) {
                delay(TICK_MS)
                if (token == runToken) refreshElapsed()
            }
        }
        val deadline = if (script.loop.maxDurationMs > 0L) {
            startedAtMs + script.loop.maxDurationMs
        } else {
            Long.MAX_VALUE
        }

        try {
            var loop = 0
            while (script.loop.infinite || loop < script.loop.count) {
                if (clock.elapsedRealtime() >= deadline) break
                if (token != runToken) return@coroutineScope

                loop++
                _stats.update { it.copy(loopCount = loop) }
                _state.update { it.copy(loopIndex = loop) }

                for ((index, action) in script.actions.withIndex()) {
                    if (clock.elapsedRealtime() >= deadline) break
                    if (token != runToken) return@coroutineScope
                    _state.update { it.copy(actionIndex = index, actionName = action.name) }
                    runAction(action, token)
                }

                if (script.loop.intervalMs > 0L) delay(script.loop.intervalMs)
                if (token == runToken) refreshElapsed()
            }

            if (token == runToken) {
                val status = _state.value.status
                if (status == EngineStatus.RUNNING || status == EngineStatus.PAUSED) {
                    refreshElapsed()
                    val reachedDeadline = clock.elapsedRealtime() >= deadline
                    _state.update {
                        it.copy(
                            status = EngineStatus.STOPPED,
                            message = if (reachedDeadline) "达到最长运行时长" else "运行结束",
                        )
                    }
                }
            }
        } catch (e: EngineAbort) {
            if (token == runToken) {
                refreshElapsed()
                _state.update { it.copy(status = EngineStatus.ERROR, message = e.message) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (token == runToken) {
                refreshElapsed()
                _state.update {
                    it.copy(status = EngineStatus.ERROR, message = "运行异常: ${t.message ?: t.javaClass.simpleName}")
                }
            }
        } finally {
            ticker.cancel()
            if (token == runToken) refreshElapsed()
        }
    }

    private suspend fun runAction(action: LingRenAction, token: Int) {
        val repeat = action.repeat
        var done = 0

        while (repeat.infinite || done < repeat.count) {
            // 暂停闸门：暂停时挂起，继续或取消时恢复
            paused.first { !it }
            if (token != runToken) return

            when (val result = dispatchOnce(action)) {
                GestureResult.Success -> {
                    _stats.update { it.copy(actionCount = it.actionCount + 1) }
                }
                GestureResult.ServiceUnavailable -> {
                    throw EngineAbort("无障碍服务已断开")
                }
                is GestureResult.Failure -> {
                    _stats.update { it.copy(failedCount = it.failedCount + 1) }
                    throw EngineAbort("${action.name}失败: ${result.reason}")
                }
            }

            done++
            refreshElapsed()
            if (repeat.intervalMs > 0L) delay(repeat.intervalMs)
        }
    }

    private suspend fun dispatchOnce(action: LingRenAction): GestureResult =
        when (action) {
            is LingRenAction.Click -> executor.click(action.point)
            is LingRenAction.LongPress -> executor.longPress(action.point, action.pressDurationMs)
            is LingRenAction.Swipe -> executor.swipe(action.from, action.to, action.durationMs)
            is LingRenAction.FindImage -> findImageWithRetry(action)
            is LingRenAction.FindText -> findTextWithRetry(action)
            is LingRenAction.Wait -> {
                delay(action.durationMs)
                GestureResult.Success
            }
        }

    /**
     * 找图：在 timeoutMs 内反复截屏 + 模板匹配，命中后可选点击命中点。
     * 单次 NotFound 不算失败，超时才算失败；视觉能力不可用 / 截屏失败直接失败。
     */
    private suspend fun findImageWithRetry(action: LingRenAction.FindImage): GestureResult {
        val engine = vision ?: return GestureResult.Failure("当前没有可用的图像识别后端")
        val deadline = clock.elapsedRealtime() + action.timeoutMs
        while (true) {
            paused.first { !it }
            when (val result = engine.findImage(action.templatePath, action.region, action.threshold)) {
                is VisionResult.Found -> {
                    if (!action.tapOnMatch) return GestureResult.Success
                    return executor.click(result.value.center)
                }
                VisionResult.NotFound -> {
                    if (clock.elapsedRealtime() >= deadline) {
                        return GestureResult.Failure("在 ${action.timeoutMs}ms 内没有找到模板图")
                    }
                    delay(FIND_RETRY_INTERVAL_MS)
                }
                is VisionResult.Failure -> return GestureResult.Failure(result.reason)
            }
        }
    }

    /** 找字：与找图同样的重试/超时语义，命中后可选点击文字区域中心。 */
    private suspend fun findTextWithRetry(action: LingRenAction.FindText): GestureResult {
        val engine = vision ?: return GestureResult.Failure("当前没有可用的文字识别后端")
        val deadline = clock.elapsedRealtime() + action.timeoutMs
        while (true) {
            paused.first { !it }
            when (
                val result = engine.findText(
                    text = action.text,
                    region = action.region,
                    language = action.language,
                    fuzzy = action.fuzzy,
                )
            ) {
                is VisionResult.Found -> {
                    val block: TextBlock = result.value
                    if (!action.tapOnMatch) return GestureResult.Success
                    return executor.click(block.center)
                }
                VisionResult.NotFound -> {
                    if (clock.elapsedRealtime() >= deadline) {
                        return GestureResult.Failure("在 ${action.timeoutMs}ms 内没有找到文字「${action.text}」")
                    }
                    delay(FIND_RETRY_INTERVAL_MS)
                }
                is VisionResult.Failure -> return GestureResult.Failure(result.reason)
            }
        }
    }

    private fun refreshElapsed() {
        if (startedAtMs == 0L) return
        val now = clock.elapsedRealtime()
        val reference = if (pausedAtMs > 0L) pausedAtMs else now
        val elapsed = (reference - startedAtMs - pausedTotalMs).coerceAtLeast(0L)
        _stats.update { it.copy(elapsedMs = elapsed) }
    }

    /** 内部中止信号：把 ERROR 状态带出协程栈。 */
    private class EngineAbort(message: String) : Exception(message)

    private companion object {
        const val TICK_MS = 200L
    }
}
