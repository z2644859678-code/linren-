# 构建与推送说明（给接手的人）

当前状态：框架层（状态机 / 手势 / 融合 / 视觉）已写完，**未编译、未运行测试、未真机验证**。
本文件列出"推到 GitHub 跑构建"前要做的检查和最可能报错的位置。

## 1. 推送到 GitHub

1. 把 `linren--main/` 整个目录作为仓库根目录推送（`.github/workflows/`、`gradlew`、`gradle/wrapper/` 必须在根）。
2. 推送后在 Actions 页面手动触发 `Build Debug APK`（workflow 支持 `workflow_dispatch`，推送到 main 分支也会自动跑）。
3. 跑完在 Actions → 该次运行 → Artifacts 下载 `LingRen-Debug-2.2.1`，解压得到 `app-debug.apk`。
4. 直接装到真机（debug 包，无需签名配置）。

`.github/workflows/main.yml` 原本是空文件（只有换行），已删除，避免 Actions 解析报错。

## 2. 本地无法验证的环境限制

沙盒里没有 JDK、Gradle、Android SDK，因此以下内容全部**未在此处验证**：

- Kotlin 编译是否通过；
- Compose / Material3 / Navigation / 协程依赖版本能否解析；
- ML Kit 两个依赖能否解析；
- Manifest、资源合并是否通过。

## 3. 已知高风险点（按可能性排序）

| 优先级 | 位置 | 风险 | 处理方式 |
|---|---|---|---|
| 1 | `androidx.compose:compose-bom:2025.10.00`、`activity-compose:1.12.0`、`navigation-compose:2.9.5`、`lifecycle-runtime-compose:2.10.0` | 版本号与仓库可用版本不一致（这是上一轮已存在的依赖，未在此处解析过） | 到 maven.google.com 查对应版本，改 `app/build.gradle.kts` |
| 2 | `com.google.mlkit:text-recognition:16.0.1`、`text-recognition-chinese:16.0.1` | 版本号或 artifact 名不对 | 改成 maven 上的最新稳定版；中文模型 artifact 是 `text-recognition-chinese` |
| 3 | `OcrEngine.kt` | `element.confidence`、`line.elements` 的 API 形状随 ML Kit 版本变化 | 已把 confidence 按可空 `Float?` 处理；报错时按 IDE 提示调整 |
| 4 | `LingRenVisionExecutor.kt` 中 `when (recognizeText(...))` | `VisionResult<out T>` 分支类型推断（`is Found` 未带泛型参数）可能报"不能推断类型" | 给分支写明 `is VisionResult.Found<List<TextBlock>>` 或把三个分支都写成具体类型 |
| 5 | `ClickEngineControllerImpl.kt` 第 250 行起的 `when (action)` | 新增 `FindImage` / `FindText` 后，如果别处还有 `when (LingRenAction)` 未覆盖全部子类会编译失败 | `grep -rn "is LingRenAction" app/src` 检查所有位置 |
| 6 | `AndroidManifest.xml` 的 `android:canTakeScreenshot` | 需要 `compileSdk >= 30`（当前 36，OK）；`takeScreenshot` 需 API 30+（运行时判断已做，minSdk 26 可编译） | 若资源合并报错，检查 `res/xml/accessibilityservice.xml` |
| 7 | `AccessibilityScreenCaptureSource.kt` | `Bitmap.wrapHardwareBuffer`、`ScreenshotResult.colorSpace` 是 API 30 方法，方法上已有 `@RequiresApi(R)`，但类字段层面的调用需确认没有 lint 错误 | 若报错，把 `captureWith` 标 `@RequiresApi(Build.VERSION_CODES.R)`（已有） |
| 8 | `TemplateMatcher.kt` | 手写像素匹配，纯逻辑，编译风险低，但运行性能未测（大模板 + 大区域会慢） | 真机如果卡，降低采样或缩小 `region` |
| 9 | `.github/workflows/build-debug-apk.yml` | `android-actions/setup-android@v3` 的 `packages` 写法、`platforms;android-36` 是否可用 | 若 workflow 报错，改成 `api-level: 36` 或删掉 packages 让它默认安装 |
| 10 | `gradlew` 文件权限 | 工作区里是 600，Git 里会是无执行位 | workflow 里已有 `chmod +x ./gradlew`，无需额外处理 |

## 4. 构建失败时的处理顺序

1. 先看 Actions 日志第一个 `e:` 开头的编译错误（Kotlin 编译错误一次可能报很多，修第一个往往连带消失）。
2. 依赖解析失败 → 查版本号，改 `app/build.gradle.kts`。
3. 编译过了但 APK 装不上 → 看 `minSdk 26` 与设备是否匹配。
4. 装上后无障碍服务打不开 → 检查系统设置里的"灵人"开关，以及 `accessibilityservice.xml` 是否被正确打包（`res/xml/accessibilityservice.xml`）。

## 5. 本轮之后仍缺的东西

- 单元测试（`FakeClock`、`FakeGestureExecutor`、状态机用例、暂停语义用例）—— 用户明确说先不写。
- UI 编辑器和示例脚本里还没有 `FindImage` / `FindText` 的入口（模型、控制器、执行链已通，但 UI 只能运行已有脚本）。要在真机上验证找图/找字，需要临时把示例脚本里放一条视觉动作，或者补 UI 编辑器。
- 多点触控、随机偏移、条件触发只在能力表里占位，Smart 侧适配器仍是 `Unavailable`。
- Smart-AutoClicker 的真实执行层（`SmartGestureAdapter` / `SmartVisionAdapter`）没有接入。
