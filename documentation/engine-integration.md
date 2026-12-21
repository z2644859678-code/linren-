# LingRen 引擎接入记录

Smart-AutoClicker 只做底层执行盒，权重低于 LingRen。LingRen 保留自己的 UI、模型、导航、状态和接口。

## 一、盘点结果

### LingRen 现状

- 单模块 `:app`，包名 `com.lingren.app`，minSdk 24 / compileSdk 37.2，Compose + Kotlin。
- 入口 `MainActivity.kt`（397 行）：三个路由 `home` / `placeholder/{title}` / `appearance`。
- 首页为硬编码三条示例脚本，无数据层、无 ViewModel、无权限申请、无 Service。
- 无障碍相关：无。

### Smart-AutoClicker 侧依赖分级

| 层 | 内容 | 依赖 | 结论 |
|---|---|---|---|
| 手势执行（纯） | `core/common/actions`：`GestureExecutor`、`AndroidGestureBuilder`、`HeldPointerManager`、`UserTouchWatcher`、`GestureDebouncer`、`model/*` | AccessibilityService、androidx、kotlinx-coroutines、javax.inject、`core/common/base`（Dumpable / workarounds / extensions） | 可直接剥离。仅 1 处跨模块：`PermissionPostNotification` 这个数据类 |
| 模型（纯数据） | `core/dumb/domain/model`：`DumbAction`（Click / Gesture / Pause）、`DumbScenario`、`Repeatable` | `Identifier`（base） | 可剥离，但 LingRen 不复用，按自己的 `LingRenAction` 重写 |
| 调度（耦合） | `DumbEngine` | `IDumbRepository`（Room）、`SettingsRepository`（DataStore）、`DumbActionExecutor` | 不剥离。状态机在 LingRen 重写 |
| 执行调度（半耦合） | `DumbActionExecutor`、`DumbGestureResolver` | `AndroidActionExecutor`、`DumbAction` 模型 | 逻辑可参考，依赖模型需适配 |
| 服务编排（强耦合） | `LocalService`、`ScenarioSwitcher`、`ServiceNotificationController` | 悬浮窗、通知、MediaProjection、Smart 检测、Db | 全部不接入 |
| 数据库 / 设置 | `core/dumb/data`、`core/settings` | Room、DataStore | 不接入 |
| 智能模式 | `core/smart/*`、`detection-models`（OCR 三十余 MB） | ncnn、MediaProjection | 第一阶段不接入 |

结论：第一阶段真正要复用的是「手势构建 + 手势派发」这一层，大约 `core/common/actions` 32 个文件里的手势部分；其余全部隔离。

## 二、LingRen 契约（已落地）

包 `com.lingren.app.engine`：

- `model/LingRenModels.kt`：`LingRenPoint`、`LingRenRepeat`、`LingRenLoopConfig`、`LingRenAction`（Click / LongPress / Swipe / Wait）、`LingRenScript`
- `LingRenEngineContracts.kt`：`EngineStatus`、`LingRenEngineState`、`LingRenEngineStats`、`GestureResult`、`GestureExecutor`、`ClickEngineController`、`ScriptRepository`、`isAccessibilityEnabled()`
- `gesture/AccessibilityGestureExecutor.kt`：LingRen 自己的 `dispatchGesture` 实现，替换点标了 TODO
- `ClickEngineControllerImpl.kt`：循环 / 暂停 / 继续 / 停止 / 重置 / 统计 / 进度
- `LingRenAccessibilityService.kt`：唯一无障碍服务，只保存静态引用
- `LingRenEngine.kt`：装配入口，UI 只从这里拿控制器
- `InMemoryScriptRepository.kt`：内存版脚本仓库

调用链：`Compose UI → ClickEngineController → GestureExecutor → AccessibilityService.dispatchGesture`。

`MainActivity.kt` 首页已接入上面这套契约（详见第五节）。

## 三、适配器映射（下一阶段）

`LingRenAction` → `DumbAction`：

| LingRen | Smart-AutoClicker |
|---|---|
| `Click(point, pressDurationMs)` | `DumbAction.DumbClick(position = Point(x, y), pressDurationMs)` |
| `LongPress(point, pressDurationMs)` | `DumbClick(pressDurationMs = 长按时长)` |
| `Swipe(from, to, durationMs)` | `DumbAction.DumbGesture`，单个 finger：Press(from) → Move(to, durationMs) → Release |
| `Wait(durationMs)` | `DumbAction.DumbPause(pauseDurationMs)` |
| `LingRenRepeat(count, infinite, intervalMs)` | `repeatCount` / `isRepeatInfinite` / `repeatDelayMs` |
| `LingRenLoopConfig` | `DumbScenario.repeatCount` / `isRepeatInfinite` / `maxDurationMin` / `isDurationInfinite` |

反向映射：`DumbEngine.isRunning` → `LingRenEngineState.status`；手势回调 → `LingRenEngineStats`。

## 四、接入 Smart-AutoClicker 手势层的前提

1. 把 `core/common/actions` 与 `core/common/base`（去掉 DataStore / SQLite 迁移 / View 扩展等无关文件）复制成 `:engine-gesture` 模块，保留 GPLv3 版权头。
2. 去掉 `@Inject` / `@Singleton`，改为构造注入；`Hilt.kt` 不导入。
3. `PermissionPostNotification` 用 LingRen 的占位类型替掉，或直接删掉通知相关方法。
4. 写 `SmartAutoClickerGestureExecutor : GestureExecutor`，内部把 `LingRenPoint` 转 `Point`，调 `AndroidGestureBuilder` + `GestureExecutor.dispatchBuiltGesture`。
5. 替换 `LingRenEngine.executor` 一行即可，UI 和控制器不动。

## 五、首页接入（本轮）

改动范围只有 `app/src/main/java/com/lingren/app/MainActivity.kt`，布局、导航、配色、占位页结构不动，只加了运行面板与脚本卡片上的运行按钮。

- 脚本列表：`LingRenEngine.scripts.list()` 读取，`remember { ... }` 缓存，不再写死三行标题。
- 控制器获取：`LingRenEngine.controller()`，UI 不碰 `AccessibilityService`、`AccessibilityGestureExecutor`，也不拿 `Intent` 直接触发手势。
- 状态订阅：`collectAsState()` 订阅 `controller.state` 与 `controller.stats`，列表卡片与运行面板都只渲染这份状态，不自己维护 "运行中" 布尔值。
- 运行面板字段：`EngineStatus` 徽章、当前动作（`actionName`，无则显示占位）、循环数、动作数、失败数、运行时长（`mm:ss`，由 200ms ticker 刷新）。
- 操作按钮：开始 / 暂停 / 继续 / 停止 / 重置。可用性由 `accessibilityEnabled && !isActive` 推出，`isActive = status in (RUNNING, PAUSED)`。
- 无障碍状态：`ON_RESUME` 时重新调 `isAccessibilityEnabled(context)`；未开启时面板顶部提示文案 + 「前往系统设置」按钮，走 `Settings.ACTION_ACCESSIBILITY_SETTINGS`。

## 六、状态机与协程模型

`ClickEngineControllerImpl`，公开方法全部在主线程可连续调用：

| 方法 | 前置判断 | 行为 |
|---|---|---|
| `start(script)` | 已 `RUNNING` / `PAUSED` 直接 return（防连点）；脚本无效或 `executor.isReady() == false` 则置 `ERROR` 并给文案 | `runToken++`、清统计、置 `RUNNING`、`scope.launch` 跑 `runScript` |
| `pause()` | 非 `RUNNING` 直接 return | 记 `pausedAtMs`，关暂停闸门，状态置 `PAUSED` |
| `resume()` | 非 `PAUSED` 直接 return | 累计 `pausedTotalMs`（暂停期间不计入运行时长），开闸门置 `RUNNING` |
| `stop()` | 非 `RUNNING`/`PAUSED` 直接 return | 结算暂停时长、`runToken++`、`job?.cancel()`、置 `STOPPED`（保留最后一次 `actionName`） |
| `reset()` | 无 | `runToken++`、`job?.cancel()`、状态与统计整体回到默认 `IDLE` 空值 |

循环结构：`loop` 外层按 `loop.count` 或 `loop.infinite` 走，每轮开始更新 `loopCount`/`loopIndex`；动作内层更新 `actionIndex`/`actionName`，`runAction` 按 `action.repeat`（有限或无限，带 `intervalMs`）重复，每次暂停闸门 `paused.first { !it }` 通过后才 `dispatchOnce`。`loop.maxDurationMs > 0` 时换算成 `deadline`，循环头与动作头都检查。动作级倒计时在 `finally` 里刷新一次 `elapsedMs`。

协程取消约定：

- `runScript` 外层 `coroutineScope` 起一个 200ms `ticker` 协程刷 `elapsedMs`，放入 `finally { ticker.cancel() }`。
- `CancellationException` 单独 catch 后重新抛出，不走 `ERROR` 分支。
- 自定义 `EngineAbort` 用于「手势失败 / 服务断开 / 动作失败」这类业务中止，catch 后仅在 `token == runToken` 时置 `ERROR`。
- 任何写状态的地方都先比对 `token`：`stop()`/`reset()`/下一次 `start()` 递增 `runToken` 后，旧协程的 `finally` 与异常分支不会覆盖新状态。这是 runToken 竞态的关键点。

## 七、手势回调超时保护

`AccessibilityGestureExecutor.dispatch()`：

- 用 `withTimeoutOrNull(durationMs + 2000L)` 包住 `suspendCancellableCoroutine`，系统回调不来时返回 `GestureResult.Failure("手势回调超时")`，控制器据此 `failedCount++` 并 `EngineAbort`，状态转 `ERROR`，协程退出，按钮恢复可点。
- `onCompleted` / `onCancelled` 都先判 `cont.isActive` 再 `resume`，避免超时后再次 `resume` 抛异常。
- `dispatchGesture` 用 try/catch 包住，抛异常或被系统拒绝（返回 `false`）都立即 `resume(Failure)`。
- 时长限制在 `1..59999` ms（`GestureDescription.StrokeDescription` 的上限）。
- `isReady()` 只认 `serviceProvider() != null`，服务进程死了或没授权时返回 false，`start()` 会先拦下。

## 八、无障碍门禁

顺序是：自检 `isAccessibilityEnabled(context)`（查 `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`，比对 `包名/服务类名`）→ 未开启时 UI 显示提示与设置入口、开始按钮禁用 → 用户去系统设置开启 → `ON_RESUME` 重新检查 → 通过后才允许 `start()`。控制器侧还有一道 `executor.isReady()` 兜底，两层都不放行时不会进 `RUNNING`。

## 九、当前验证状态（必须如实看待）

- 沙盒内没有 Android SDK 和 Gradle。本轮及之前所有 Kotlin 代码**均未编译**，编译错误未知。
- **未真机验证**。首页运行、手势派发、无障碍开关后的 UI 更新都还没在真机上跑过。
- 需要在 Android Studio 或 CI 里跑 `./gradlew :app:assembleDebug`，重点看 manifest 合并、Compose 编译，以及 `MainActivity.kt` 里 `LocalLifecycleOwner` 相关的导入是否正确。
- 真机需要手动在系统设置里开启 LingRen 的无障碍服务。
- 单元测试**尚未编写**，`ClickEngineControllerImpl` 里依赖 `SystemClock.elapsedRealtime()`，写测试前要么注入时钟，要么用 Robolectric；这一项列入下一轮。

## 十、已知缺口

1. `LongPress` 在 `dispatchOnce` 里复用 `executor.click()`，靠按压时长区分，没有独立接口方法。
2. 脚本列表用 `remember { ... }` 一次性读取，仓库后续有写入时不会自动刷新（当前内存仓库没有 UI 写入口，暂时不影响）。
3. `stop()` 后 `actionName` 保留最后一次动作名，只有 `reset()` 才清空。
4. `engine-integration.md` 之前未同步首页接入内容，本次已补齐。
5. `InMemoryScriptRepository` 的示例坐标写死为 1080x2400 占位，真机需按分辨率替换。
6. 暂停时的语义（当前实现是「暂停只在两次手势之间生效，已派发的手势会等它跑完/超时」）尚未写入正式约定，下一轮会明确定义。

## 十一、下一轮计划（只做这两件）

1. 新增 `FakeGestureExecutor` 与纯 Kotlin 单元测试，覆盖开始、暂停、继续、停止、重置、手势失败、回调超时、重复启动、runToken 竞态。
2. 把 `LongPress` / `Swipe` 从 `click(point, pressMs)` 里拆成独立接口方法，并明确暂停时当前手势是否允许完成。

仍然不接入：Room、DataStore、悬浮窗、通知、MediaProjection、图像识别、广播、事件总线、Smart-AutoClicker 旧 Service。

## 十二、变更记录与回滚点

- 本轮（文档同步）：只改 `documentation/engine-integration.md`，代码零改动。
- 上一轮（首页接入）：改 `MainActivity.kt`、`engine/ClickEngineControllerImpl.kt`、`engine/gesture/AccessibilityGestureExecutor.kt`、`engine/InMemoryScriptRepository.kt`。
- 回滚点 1（工程原始版本）：`1/linren--main.zip`（02:14 解压出的原始工程）。
- 回滚点 2（首页接通之前）：`1/Smart-AutoClicker-engine.zip` 之前的 `1/linren--main/` 状态不可单独取回，需要时把 `MainActivity.kt` 换回 zip 内版本 + 删除 `app/src/main/java/com/lingren/app/engine/` 目录即可。

## 十三、融合层与手势接口（本轮更新）

### 手势接口拆分

`GestureExecutor` 不再有 `click(point, pressMs)` 这种一个方法兼任点击/长按的写法，现在是三个明确方法：

```kotlin
suspend fun click(point: LingRenPoint): GestureResult
suspend fun longPress(point: LingRenPoint, durationMs: Long): GestureResult
suspend fun swipe(start: LingRenPoint, end: LingRenPoint, durationMs: Long): GestureResult
```

- `Click` 动作 → `click(point)`，固定时长 `CLICK_DURATION_MS = 50ms`。
- `LongPress` 动作 → `longPress(point, pressDurationMs)`。
- `Swipe` 动作 → `swipe(from, to, durationMs)`；`Wait` 由控制器 `delay`。
- `AccessibilityGestureExecutor` 三个方法都走同一个私有 `dispatch(service, path, durationMs)`。

### 时钟注入

`EngineClock`（`fun elapsedRealtime(): Long`）定义在 `LingRenEngineContracts.kt`，默认实现 `SystemEngineClock` 在 `SystemEngineClock.kt`。
`ClickEngineControllerImpl(executor, clock = SystemEngineClock(), scope = ...)`，控制器内所有计时都走 `clock.elapsedRealtime()`，写单测时传 `FakeClock` 即可，不必依赖真实等待。

### 融合层（细节见 `smart-engine-fusion.md`）

- 新增 `engine/fusion/`：`EngineCapability`、`EngineBackend`、`LinRenNativeBackend`（priority 0）、`SmartAutoClickerBackend`（priority 100，默认未接入）、`SmartGestureAdapter`、`EngineBackendRegistry`、`BackendAwareExecutor`、`BackendRouterExecutor`、`SmartInterop`。
- `LingRenEngine` 的 `executor` 现在是 `BackendRouterExecutor`，`controller` 仍只拿 `GestureExecutor`，UI 零改动。
- `ClickEngineControllerImpl.start()` 在 `executor is BackendAwareExecutor` 时先调 `prepareFor(script)`：没有后端能覆盖脚本所需能力时直接 `ERROR`，`message` 用 `selectionReason`；成功后 `state.message` 也显示选中的后端与所需能力。
- `BackendRouterExecutor.isReady()` 检查真实执行器就绪状态，因此无障碍未开时控制器仍会给出"无障碍服务未就绪"的提示。

### 暂停 / 停止语义（第一版约定）

1. 暂停时，动作尚未派发 → 不执行该动作（`paused.first { !it }` 闸门）。
2. 手势已经派发 → 允许当前手势完成（或超时/失败），之后才在下一个动作前挂起；不中途取消已派发的手势。
3. 恢复后：已派发的动作不重复执行（`done++` 已完成），未派发的动作恢复后执行。
4. 停止时：`runToken++` + `job.cancel()`，正在执行的手势协程被取消；系统回调无法取消时，靠 `withTimeoutOrNull` 超时和 `token == runToken` 判断，旧任务不会写状态。暂停期间 stop 会先把 `paused.value = false`，不会卡在 `paused.first { !it }`。

> 以上语义按代码实现描述，**尚未经过单元测试或真机验证**。

### 本轮验证状态

- 编译：未编译（沙盒无 JDK / Android SDK / Gradle），错误未知。
- 单元测试：未编写、未运行（按指示本轮不做测试，留给后续补）。
- 真机：未验证。
- 上表"已知缺口"第 1 条（LongPress 复用 click）与第 6 条（暂停语义未定义）本轮已处理；其余缺口仍在（列表不刷新、stop 保留 actionName、示例坐标占位）。
- 回滚点：`1/backups/linren--main_pre-fusion.tar.gz`（本轮开始前快照）；原始工程 `1/linren--main.zip`。


## 十四、图像识别与 OCR 接入（本轮更新）

### 范围变更

上一版把"图像识别 / 截图 / OCR"列在硬性边界里不引入；本轮按新指令放开这三项并完成接入。
仍然不接入：多点触控、暂停语义单测、Room、DataStore、悬浮窗、通知、MediaProjection、脚本持久化、导入导出、录制、广播、事件总线、Smart 的旧 Service 与 UI。

### 方案选择

| 项 | 做法 | 原因 |
|---|---|---|
| 屏幕来源 | `AccessibilityService.takeScreenshot()`（API 30+） | 不需要 MediaProjection 授权弹窗；`accessibilityservice.xml` 增加 `android:canTakeScreenshot="true"` |
| 图像识别 | 纯 Kotlin 模板匹配（`TemplateMatcher`） | 不引入 OpenCV / ncnn / CMake，主工程零原生依赖，能在手机上直接编译 |
| OCR | ML Kit 文字识别（中文模型 + 拉丁模型，模型随 APK 打包，离线可用） | 比接 Smart 的 ncnn 链路轻得多；后续想换 ncnn 只需要换 `OcrEngine` 实现 |
| Smart 侧 | 预留 `SmartVisionAdapter`（默认 Unavailable） | 与 `SmartGestureAdapter` 同思路，Smart 视觉能力以后从这里接，不动控制器 |

### 新增文件（`app/src/main/java/com/lingren/app/engine/vision/`）

| 文件 | 作用 |
|---|---|
| `VisionContracts.kt` | `ScreenFrame`、`ScreenCaptureSource`、`ImageMatch`、`TextBlock`、`VisionResult<T>`（Found / NotFound / Failure）、`VisionExecutor` 接口 |
| `AccessibilityScreenCaptureSource.kt` | 无障碍截图；HardwareBuffer → 拷成 ARGB_8888 软件位图 → 关闭 buffer；2 秒超时 |
| `TemplateMatcher.kt` | 纯 Kotlin 模板匹配：区域截取、灰度粗筛、逐像素 SAD 精算，返回命中中心与 0..1 置信度 |
| `OcrEngine.kt` | OCR 抽象 + `MlKitOcrEngine`（中文/拉丁客户端懒加载、坐标换算、失败返回空列表） |
| `LingRenVisionExecutor.kt` | 组合三者实现 `VisionExecutor`：找图、整屏/区域识别、找字（模糊/精确），模板图缓存 16 张 |

### 修改的文件

- `engine/model/LingRenModels.kt`：新增 `LingRenRect`、`LingRenTextLanguage`、动作 `FindImage` / `FindText`（见下）。
- `engine/fusion/EngineCapability.kt`：动作→能力映射补上 `FindImage → IMAGE_DETECTION`、`FindText → OCR`。
- `engine/fusion/EngineBackend.kt`：后端接口新增 `vision(): VisionExecutor? = null`。
- `engine/fusion/LinRenNativeBackend.kt`：能力集加入 `IMAGE_DETECTION / OCR / SCREEN_CAPTURE`，提供 `LingRenVisionExecutor`（Context 取自已连接的无障碍服务）。
- `engine/fusion/SmartAutoClickerBackend.kt`：新增 `SmartVisionAdapter` 构造参数并实现 `vision()`。
- `engine/fusion/BackendRouterExecutor.kt`：实现 `VisionExecutor`，按 `IMAGE_DETECTION / OCR` 选后端分发；后端没接视觉时给出明确 Failure。
- `engine/ClickEngineControllerImpl.kt`：新增可选 `vision` 参数（默认 `executor as? VisionExecutor`），`dispatchOnce` 分发 `FindImage` / `FindText`。
- `engine/LingRenEngine.kt`：暴露 `vision` 入口（诊断/测试用）。
- `app/build.gradle.kts`：加入 ML Kit 依赖 `com.google.mlkit:text-recognition:16.0.1` 与 `com.google.mlkit:text-recognition-chinese:16.0.1`。
- `app/src/main/res/xml/accessibilityservice.xml`：增加 `android:canTakeScreenshot="true"`。

### 新增动作

```kotlin
LingRenAction.FindImage(
    id, templatePath, name = "找图",
    repeat = LingRenRepeat(),
    region: LingRenRect? = null,       // null 整屏
    threshold: Int = 80,               // 1..100
    timeoutMs: Long = 5000,            // 超时视为失败
    tapOnMatch: Boolean = true,        // 命中后点击命中点
)

LingRenAction.FindText(
    id, text, name = "找字",
    repeat = LingRenRepeat(),
    region: LingRenRect? = null,
    language: LingRenTextLanguage = AUTO, // AUTO / CHINESE / LATIN
    fuzzy: Boolean = false,            // true 包含匹配，false 等值匹配（忽略大小写与首尾空白）
    timeoutMs: Long = 5000,
    tapOnMatch: Boolean = true,
)
```

### 执行语义

- 找图 / 找字都在 `timeoutMs` 内**循环重试**：每轮截一帧 → 识别 → 未命中 `delay(250ms)` 再试；每一轮开始前都过暂停闸门（`paused.first { !it }`），停止时协程取消可立即打断。
- 单次 `NotFound` 不算失败；超时才返回 `Failure`，控制器按既有规则 `failedCount++` 并进入 `ERROR`。
- `VisionResult.Failure`（截屏失败、模板读不到、OCR 异常、视觉后端不可用）直接失败，不重试。
- 命中且 `tapOnMatch = true` 时，用当前 `GestureExecutor` 点击命中中心（图像为模板匹配中心，文字为行 `boundingBox` 中心），点击结果作为本动作的结果。
- `tapOnMatch = false` 时命中即算本动作成功，只用于判断。
- 无视觉后端、设备低于 Android 11、无障碍未连接时的报错文案分别是「当前没有可用的图像识别后端」「截屏能力不可用（需要 Android 11+ 并开启无障碍服务）」。

### 本文件同步

上一节（第十三节）关于"不引入图像识别/OCR"的描述已过时，以本节为准。

### 本轮验证状态

- 编译：**未编译**（沙盒无 JDK / Android SDK / Gradle，ML Kit 依赖也无法在此解析）。
- 单元测试：**仍未写、未运行**（用户指示暂不做）。
- 真机：**未验证**。
- 预计需要关注的编译点：
  1. ML Kit 版本号（`text-recognition:16.0.1` / `text-recognition-chinese:16.0.1`）需与仓库可用版本对齐；
  2. `MlKitOcrEngine` 里 `Text.Line.elements` / `element.confidence` API 形状（不同 ML Kit 版本略有差异）；
  3. `when` 对 `VisionResult<ImageMatch>` 的穷尽性判断（如报错给三个分支补 `else`）；
  4. `TemplateMatcher` 手写的位图取像素/灰度公式（逻辑正确但未编译验证）。
- 真机验证步骤（新增部分）：
  1. 用系统截图或任意图片裁一张小模板图推到设备 `/sdcard/Download/tpl.png`；
  2. 在脚本里放一条 `FindImage(templatePath = "/sdcard/Download/tpl.png", tapOnMatch = false)`，屏幕上放对应内容后运行，应动作数 +1，不点击；
  3. 把屏幕切走后再运行同一脚本，≤ 超时时间后进入 ERROR，失败数 +1，提示「在 5000ms 内没有找到模板图」；
  4. 放一条 `FindText(text = "设置", tapOnMatch = true)` 在系统设置页运行，应点击"设置"字样中心；
  5. Android 10 及以下设备应直接报「截屏能力不可用」。

### 回滚点

- 接入前（上一轮回滚点）：`1/backups/linren--main_post-fusion.tar.gz`
- 接入后：`1/backups/linren--main_post-vision.tar.gz`
- 回滚：解压 post-fusion 覆盖 `1/linren--main/`；或手动删除 `engine/vision/`、`fusion/SmartVisionAdapter.kt`，还原上表被改文件。
