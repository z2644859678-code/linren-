# LingRen × Smart-AutoClicker-engine 融合层

本文件描述融合后的总体框架、已完成与缺失的部分、权重规则、接入点，以及本轮的真实验证状态。
`engine-integration.md` 记录的是控制器/UI 接入的细节，本文件记录"两个引擎怎么拼在一起"。

---

## 一、方向与边界（已确认）

- **linren 是宿主，权重最高。** UI、导航、配色、占位页、脚本模型主体结构都由 linren 决定。
- **Smart-AutoClicker-engine 只做后端。** 独立工程（`1/Smart-AutoClicker-engine/`），权重低于 linren，主工程不依赖它的 Gradle 模块。
- **UI 只通过 `LingRenEngine` / `ClickEngineController` / 状态流访问后端**，不直接调无障碍服务或手势执行器。
- **第一版不接入**：Room、DataStore、悬浮窗、通知、MediaProjection、脚本持久化、导入导出、录制、广播、事件总线、旧 Service。
- **视觉能力（后续更新）**：图像识别、截图、OCR 已按新指令由 LingRen 原生接入（无障碍截图 + 纯 Kotlin 模板匹配 + ML Kit OCR），不再属于不接入项；细节见 `engine-integration.md` 第十四节。
- Smart 侧只以"能力声明 + 适配器接口 + 只读描述快照"的形式接入，等后续接入方提供实现。

---

## 二、总体结构

```
UI (MainActivity)
  │  只读 state/stats，只调 start/pause/resume/stop/reset
  ▼
ClickEngineControllerImpl          ← 状态机、runToken、暂停闸门、超时、统计
  │  GestureExecutor（唯一接口）
  ▼
BackendRouterExecutor              ← 融合层门面，实现 GestureExecutor + BackendAwareExecutor
  │  查 registry.select(脚本所需能力)
  ▼
EngineBackendRegistry              ← 按 priority 升序选择（不写死后端名字）
  ├── LinRenNativeBackend          priority 0   AccessibilityGestureExecutor（原生 dispatchGesture）
  └── SmartAutoClickerBackend      priority 100 SmartGestureAdapter → 尚未接入，默认不可用
```

### 权重规则

- `priority` 数值越小权重越高；`LinRenNativeBackend = 0`，`SmartAutoClickerBackend = 100`。
- `registry.select(required)` 返回**第一个可用的、能力覆盖所需集合的后端**。所以只要原生具备全部所需能力，Smart 永远不会被选中。
- 原生不具备的能力（多点触控、随机偏移、图像识别、OCR、屏幕捕获、条件触发）才可能落到 Smart 后端；而 Smart 当前 `isAvailable() == false`，选中失败时控制器进入 `ERROR` 并显示 `selectionReason`，不会静默不动。
- 每次 `start(script)` 调一次 `prepareFor(script)` 选后端；每次派发手势前再确认该后端仍可用且支持该能力，否则按能力重新选。

---

## 三、新增模块（本轮）

| 文件（`app/src/main/java/com/lingren/app/engine/`） | 作用 |
|---|---|
| `fusion/EngineCapability.kt` | 能力枚举：CLICK / LONG_PRESS / SWIPE / WAIT（原生已具备）；MULTI_TOUCH / RANDOMIZATION / IMAGE_DETECTION / OCR / SCREEN_CAPTURE / CONDITION（Smart 侧路标，未打通）；动作→能力映射 |
| `fusion/EngineBackend.kt` | 后端接口：id、displayName、priority、capabilities、isAvailable()、executor()、supports(action) |
| `fusion/LinRenNativeBackend.kt` | 原生后端，封装 `AccessibilityGestureExecutor`，priority 0 |
| `fusion/SmartAutoClickerBackend.kt` | Smart 后端，priority 100，通过 `SmartGestureAdapter` 取执行器，默认不可用 |
| `fusion/SmartGestureAdapter.kt` | Smart 执行层的接入点（`fun interface`），`Unavailable` 占位返回 null |
| `fusion/EngineBackendRegistry.kt` | 注册表 + 选择 + 缺失能力报告 + `EngineFusionReport` 快照 |
| `fusion/BackendAwareExecutor.kt` | 控制器可选使用的额外入口：`prepareFor(script)` / `selectionReason` |
| `fusion/BackendRouterExecutor.kt` | 路由执行器：统一 `GestureExecutor` 门面，分发到选中后端 |
| `fusion/SmartInterop.kt` | LingRen 脚本 → `SmartScenarioDescriptor` 只读快照（不 import Smart 类型，不做同名复刻） |
| `SystemEngineClock.kt` | 默认时钟实现（`SystemClock.elapsedRealtime()`），供控制器注入 |

### 接入 Smart 执行层时只需要做一件事

写一个实现 `SmartGestureAdapter` 的对象，内部用 Smart 的 `AndroidGestureBuilder` / `AndroidActionExecutor` 完成派发，并在 `LingRenEngine.backendRegistry` 里把它传给 `SmartAutoClickerBackend(adapter)`。控制器、路由、UI、权重规则都不用改。

---

## 四、已做 / 缺失盘点（90% 框架口径）

### 已完成（本轮之前 + 本轮）

- [x] LingRen 自有模型（Point / Repeat / LoopConfig / Action → Click / LongPress / Swipe / Wait / Script）
- [x] 合同层：`EngineStatus`、`LingRenEngineState`、`LingRenEngineStats`、`GestureResult`、`GestureExecutor`、`ClickEngineController`、`ScriptRepository`
- [x] 手势接口拆分：`click(point)` / `longPress(point, durationMs)` / `swipe(start, end, durationMs)`，不再用时长隐含长按
- [x] 原生执行器：`AccessibilityGestureExecutor`（dispatchGesture + 回调超时 + 异常/拒绝处理）
- [x] 控制器状态机：循环、动作重复、暂停闸门、runToken、TICK 刷新时长、deadline 限时终止
- [x] 时钟抽象：`EngineClock` + `SystemEngineClock`，控制器不再直接依赖 `SystemClock`
- [x] 无障碍门禁：`isAccessibilityEnabled(context)` + UI 禁用开始按钮 + 控制器 `executor.isReady()` 兜底
- [x] 内存仓库：`InMemoryScriptRepository`（三条示例脚本）
- [x] 共享引擎入口：`LingRenEngine`（registry、router、controller、scripts、`fusionReport()`、`lastSelectionReason()`）
- [x] 融合层：能力枚举、后端接口、原生后端、Smart 后端、适配器接入点、注册表、路由执行器、只读描述快照
- [x] 文档：`engine-integration.md` + 本文件

### 未完成 / 缺失

- [ ] **未编译**：沙盒无 Android SDK / Gradle / JDK，所有代码从未编译，编译错误未知。
- [ ] **未真机验证**：无障碍开关、手势派发、UI 状态刷新都没在真机上跑过。
- [ ] **未写单元测试**：`FakeGestureExecutor`、`FakeClock`、控制器状态机单测都还没有（用户指示暂不做测试，留给后续 AI 补）。
- [ ] **Smart 执行器未接入**：`SmartGestureAdapter` 只有 `Unavailable` 占位，Smart 后端 `isAvailable() == false`，不会被选中。
- [ ] **Smart 能力未打通**：MULTI_TOUCH / RANDOMIZATION / CONDITION 只在能力枚举里登记，没有任何执行路径；IMAGE_DETECTION / OCR / SCREEN_CAPTURE 已由 LingRen 原生视觉后端提供（见第七节），但 Smart 侧自身的 ncnn/OpenCV 视觉仍未接入（`SmartVisionAdapter` 默认 Unavailable）。
- [x] **脚本模型已支持检测动作**：`FindImage` / `FindText` 已加入模型并由控制器执行（找图、找字、超时重试、可选点击命中点）。
- [ ] **暂停语义的代码与文档细节**：见 `engine-integration.md` 的暂停/停止约定，暂停时已派发手势允许完成，恢复后不重复执行已派发动作；代码层面靠"暂停闸门只在派发前检查"实现，尚未单测覆盖。
- [ ] 首页脚本列表不随仓库变动刷新（一次性 `remember`）；`stop()` 后保留最后一次 `actionName`（`reset()` 才清空）。

---

## 五、验证状态（必须如实看待）

- 编译：**未编译**，无编译结果，错误未知。
- 单元测试：**未运行**，也没有写。
- 真机：**未验证**。
- 本地验证命令：`./gradlew :app:assembleDebug`（需要 JDK 17 + Android SDK 36）。
- 启动后真机步骤：
  1. 关闭无障碍进入首页 → 运行面板显示提示，开始按钮不可点。
  2. 点"前往系统设置"开启 LingRen 无障碍服务 → 返回首页，提示消失。
  3. 点"开始"运行示例脚本 → 状态徽章、当前动作、循环数、动作数、运行时长更新；运行面板的提示行（`state.message`）在启动时显示后端选择原因，形如「「游戏连点脚本」由 LingRen 原生 执行（所需能力: 点击, 等待）」。
  4. 依次验证暂停、继续、停止、重置。
  5. 若真机手势失败，失败数增加，状态变 ERROR，按钮恢复可点。

---

## 六、本轮改动清单（可回滚）

- 修改：`engine/LingRenEngineContracts.kt`（手势接口拆分、`EngineClock`）
- 修改：`engine/ClickEngineControllerImpl.kt`（时钟注入、`prepareFor` 选后端、`longPress` 分发、错误消息用 `selectionReason`）
- 修改：`engine/gesture/AccessibilityGestureExecutor.kt`（click / longPress / swipe 三个独立实现）
- 修改：`engine/LingRenEngine.kt`（装配 registry + router + controller + 诊断入口）
- 新增：`engine/SystemEngineClock.kt`
- 新增：`engine/fusion/` 下 9 个文件（见第三节）
- 新增：`documentation/smart-engine-fusion.md`
- 新增：`documentation/engine-integration.md` 融合层章节
- 删除：无

**回滚点**：本轮开始前已打快照 `1/backups/linren--main_pre-fusion.tar.gz`（约 120 KB）。回滚方式：解压覆盖 `1/linren--main/`，或删除 `engine/fusion/` 与 `SystemEngineClock.kt` 并按快照还原上述被改文件。工程原始版本另有 `1/linren--main.zip`。


---

## 七、视觉能力（图像识别 / OCR）接入

按后续指令，图像识别与 OCR 已从"不接入项"改为接入项，由 **LingRen 原生视觉后端** 实现；多点触控和暂停语义单测仍不接入。

### 结构

```
ClickEngineControllerImpl
  ├── GestureExecutor   → BackendRouterExecutor → 后端手势执行器（原生 dispatchGesture）
  └── VisionExecutor    → BackendRouterExecutor → 后端视觉执行器（LinRenNativeBackend → LingRenVisionExecutor）
                                              └── SmartAutoClickerBackend → SmartVisionAdapter（默认 Unavailable）

LingRenVisionExecutor
  ├── ScreenCaptureSource   AccessibilityScreenCaptureSource（AccessibilityService.takeScreenshot，API 30+）
  ├── TemplateMatcher       纯 Kotlin 模板匹配（1:1 尺度，粗扫 + 精修，采样网格相似度）
  └── OcrEngine              MlKitOcrEngine（ML Kit 中文/拉丁文字识别，模型随 APK 打包）
```

### 关键约定

- 截屏走无障碍 `takeScreenshot`，**不引入 MediaProjection**；`accessibilityservice.xml` 增加 `android:canTakeScreenshot="true"`。API 30 以下视觉不可用，会返回明确失败原因。
- `ImageDetector` / OCR 的 ncnn、OpenCV 实现留在 Smart 工程；linren 侧用纯 Kotlin 匹配 + ML Kit，接口统一为 `VisionExecutor`，后续可整体替换。
- 模型新增 `FindImage` / `FindText` 两种动作，能力映射到 `IMAGE_DETECTION` / `OCR`；`SCREEN_CAPTURE` 由原生后端一并声明。
- 控制器对找图/找字执行"超时内重试（间隔 250ms）"语义：单次未命中不算失败，超时才算失败；`tapOnMatch = true` 时命中后点击命中点/文字中心；暂停闸门在每次重试前检查。
- `SmartVisionAdapter` 是 Smart 侧视觉接入点，默认 `Unavailable`，不影响原生优先的权重规则。
- `LingRenEngine.vision` 暴露当前 `VisionExecutor`（路由器），仅供诊断与测试用。

### 依赖变更

`app/build.gradle.kts` 新增：

```kotlin
implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
implementation("com.google.mlkit:text-recognition:16.0.1")
```

### 本轮新增 / 修改文件

- 新增：`engine/vision/`（`VisionContracts.kt`、`AccessibilityScreenCaptureSource.kt`、`TemplateMatcher.kt`、`OcrEngine.kt`、`LingRenVisionExecutor.kt`）
- 新增：`engine/fusion/SmartVisionAdapter.kt`
- 修改：`engine/model/LingRenModels.kt`、`engine/fusion/EngineCapability.kt`、`engine/fusion/EngineBackend.kt`、`engine/fusion/LinRenNativeBackend.kt`、`engine/fusion/SmartAutoClickerBackend.kt`、`engine/fusion/BackendRouterExecutor.kt`、`engine/fusion/SmartInterop.kt`、`engine/ClickEngineControllerImpl.kt`、`engine/LingRenEngine.kt`、`app/build.gradle.kts`、`app/src/main/res/xml/accessibilityservice.xml`、`documentation/engine-integration.md`、本文件
- 删除：无

### 验证状态

- 编译：**未编译**（沙盒无 JDK / Gradle / Android SDK），ML Kit 依赖尚未解析。
- 单元测试：**未写、未运行**。
- 真机：**未验证**，包括 `takeScreenshot` 权限位是否生效、模板匹配耗时与准确率、ML Kit 离线识别效果。
- 回滚点：`1/backups/linren--main_post-fusion.tar.gz`（接入前）、`1/backups/linren--main_post-vision.tar.gz`（接入后）。
