package com.lingren.app

import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.lingren.app.engine.EngineStatus
import com.lingren.app.engine.LingRenEngine
import com.lingren.app.engine.LingRenEngineState
import com.lingren.app.engine.LingRenEngineStats
import com.lingren.app.engine.isAccessibilityEnabled
import com.lingren.app.engine.model.LingRenScript
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val savedCrashReport = CrashReportStore.read(this)
        setContent {
            MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = Color(0xFF3B82F6))) {
                var displayScale by rememberSaveable { mutableStateOf(DisplayScale()) }
                var crashReport by remember { mutableStateOf(savedCrashReport) }
                CompositionLocalProvider(LocalDisplayScale provides displayScale) {
                    val report = crashReport
                    if (report == null) {
                        LingRenApp()
                    } else {
                        CrashReportScreen(report) { crashReport = null }
                    }
                }
            }
        }
    }
}

@Composable
private fun CrashReportScreen(report: String, onClear: () -> Unit) {
    val context = LocalContext.current
    var clearFailed by remember { mutableStateOf(false) }

    Scaffold { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("检测到上次启动异常", style = MaterialTheme.typography.headlineSmall)
            Text("请复制以下完整错误信息并反馈，以便定位闪退原因。")
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = report,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(
                onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("LingRen crash report", report))
                    Toast.makeText(context, "错误信息已复制", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("复制错误")
            }
            Button(
                onClick = {
                    if (CrashReportStore.clear(context)) {
                        clearFailed = false
                        onClear()
                    } else {
                        clearFailed = true
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("清除记录")
            }
            if (clearFailed) {
                Text("无法清除错误记录，请稍后重试。", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
fun LingRenApp() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = "home") {
        composable("home") { HomeScreen(navController) }
        composable("placeholder/{title}") { backStackEntry ->
            val title = backStackEntry.arguments?.getString("title").orEmpty()
            PlaceholderScreen(title, navController)
        }
        composable("appearance") { AppearanceScreen(navController) }
        composable("about") { AboutScreen(navController) }
        composable("language") { LanguageScreen(navController) }
        composable("display") { DisplaySettingsScreen(navController) }
        composable("ai-chat") { AiChatScreen(navController) }
        composable("script-editor") { ScriptEditorScreen(navController) }
    }
}

private fun scriptSummary(script: LingRenScript): String {
    val actions = "${script.actions.size} 个动作"
    val loop = if (script.loop.infinite) "无限循环" else "循环 ${script.loop.count} 次"
    return "$actions · $loop"
}

private fun formatElapsed(elapsedMs: Long): String {
    val totalSeconds = elapsedMs / 1000L
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val tenths = (elapsedMs % 1000L) / 100L
    return if (minutes > 0) {
        "$minutes:${seconds.toString().padStart(2, '0')}"
    } else {
        "$seconds.${tenths} 秒"
    }
}

private data class SettingEntry(
    val title: String,
    val description: String,
    val route: String
)

private val settingEntries = listOf(
    SettingEntry("脚本设置", "调整动作间隔、滑动时长、长按时间、重复次数和停止条件", "脚本设置"),
    SettingEntry("全局设置", "配置悬浮窗样式、默认延时、震动反馈、运行优先级", "全局设置"),
    SettingEntry("防检测设置", "模拟随机间隔、随机偏移、滑动曲线和人机行为特征", "防检测设置"),
    SettingEntry("显示设置", "调整界面亮度、深色模式、字号和点位标记颜色", "显示设置"),
    SettingEntry("AI 助手", "查看 OCR 纠错、API 报错对照、截图样本和 AI 对话", "ai-chat"),
    SettingEntry("语言设置", "切换应用语言和界面文案", "语言设置"),
    SettingEntry("关于与开源", "查看应用版本、开源项目地址、开发者信息和使用说明", "关于与开源")
)

@Composable
fun HomeScreen(navController: NavHostController) {
    val scale = LocalDisplayScale.current
    val context = LocalContext.current
    val controller = remember { LingRenEngine.controller }
    val scripts = remember { LingRenEngine.scripts.list() }
    val engineState by controller.state.collectAsState()
    val engineStats by controller.stats.collectAsState()
    var accessibilityEnabled by remember { mutableStateOf(isAccessibilityEnabled(context)) }
    var selectedScriptId by rememberSaveable { mutableStateOf(scripts.firstOrNull()?.id) }

    // 从系统设置返回时重新检查无障碍开关
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityEnabled = isAccessibilityEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val selectedScript = scripts.firstOrNull { it.id == selectedScriptId } ?: scripts.firstOrNull()
    val activeScriptName = engineState.scriptId
        ?.let { id -> scripts.firstOrNull { it.id == id }?.name }
        ?: selectedScript?.name
    val isActive = engineState.status == EngineStatus.RUNNING || engineState.status == EngineStatus.PAUSED
    val startScript: (LingRenScript) -> Unit = { script ->
        if (accessibilityEnabled && !isActive) {
            selectedScriptId = script.id
            controller.start(script)
        }
    }

    Scaffold(containerColor = Color(0xFF111722)) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(scale.scaledSpacing(16f).dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "自动连点器",
                        color = Color.White,
                        fontSize = scale.scaledFont(28f).sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF242E3F)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("人", color = Color.White)
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("开始新建动作", color = Color.White, fontSize = scale.scaledFont(22f).sp, fontWeight = FontWeight.Bold)
                        Text("录制点击、滑动和等待，组合成自动化脚本", color = Color(0xFFB8C2D6), fontSize = scale.scaledFont(15f).sp)
                        Button(
                            onClick = { navController.navigate("placeholder/新建脚本") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(scale.scaledButtonHeight(52f).dp),
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                        ) {
                            Text("新建脚本", fontSize = scale.scaledFont(17f).sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                RunPanel(
                    state = engineState,
                    stats = engineStats,
                    accessibilityEnabled = accessibilityEnabled,
                    activeScriptName = activeScriptName,
                    onStart = { selectedScript?.let { startScript(it) } },
                    onPause = { controller.pause() },
                    onResume = { controller.resume() },
                    onStop = { controller.stop() },
                    onReset = { controller.reset() },
                    onOpenAccessibilitySettings = {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("我的脚本", color = Color.White, fontSize = scale.scaledFont(20f).sp, fontWeight = FontWeight.Bold)
                    Text(
                        "编辑框架",
                        color = Color(0xFF6EA8FE),
                        modifier = Modifier.clickable { navController.navigate("script-editor") }
                    )
                    Text(
                        "批量管理",
                        color = Color(0xFFB8C2D6),
                        modifier = Modifier.clickable { navController.navigate("placeholder/批量管理") }
                    )
                }
            }

            items(scripts.size, key = { index -> scripts[index].id }) { index ->
                val script = scripts[index]
                ScriptCard(
                    script = script,
                    selected = script.id == selectedScript?.id,
                    canRun = accessibilityEnabled && !isActive,
                    onSelect = { selectedScriptId = script.id },
                    onRun = { startScript(script) },
                    onEdit = { navController.navigate("placeholder/脚本编辑") }
                )
            }

            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("外观与应用信息", color = Color.White, fontSize = scale.scaledFont(20f).sp, fontWeight = FontWeight.Bold)
                }
            }

            item {
                SettingEntryCard(
                    title = "应用名称与图标",
                    description = "修改应用显示名称，并从预留图标方案中选择外观",
                    onClick = { navController.navigate("appearance") }
                )
            }

            items(settingEntries.size) { index ->
                val entry = settingEntries[index]
                val route = when (entry.title) {
                    "关于与开源" -> "about"
                    "显示设置" -> "display"
                    "AI 助手" -> "ai-chat"
                    "语言设置" -> "language"
                    else -> "placeholder/${entry.title}"
                }
                SettingEntryCard(entry.title, entry.description) {
                    navController.navigate(route)
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ScriptCard(
    script: LingRenScript,
    selected: Boolean,
    canRun: Boolean,
    onSelect: () -> Unit,
    onRun: () -> Unit,
    onEdit: () -> Unit,
) {
    val scale = LocalDisplayScale.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color(0xFF3B82F6) else Color(0xFF33415A)),
                contentAlignment = Alignment.Center
            ) {
                Text("G", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            ) {
                Text(script.name, color = Color.White, fontSize = scale.scaledFont(17f).sp, fontWeight = FontWeight.Bold)
                Text(scriptSummary(script), color = Color(0xFFB8C2D6), fontSize = scale.scaledFont(13f).sp)
            }
            Text(
                "运行",
                color = if (canRun) Color(0xFF6EA8FE) else Color(0xFF66718A),
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .clickable(enabled = canRun, onClick = onRun)
            )
            Text(
                "编辑",
                color = Color(0xFF6EA8FE),
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .clickable(onClick = onEdit)
            )
        }
    }
}

@Composable
private fun RunPanel(
    state: LingRenEngineState,
    stats: LingRenEngineStats,
    accessibilityEnabled: Boolean,
    activeScriptName: String?,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onReset: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
) {
    val scale = LocalDisplayScale.current
    val status = state.status
    val running = status == EngineStatus.RUNNING
    val paused = status == EngineStatus.PAUSED
    val active = running || paused

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(scale.scaledSpacing(12f).dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("运行状态", color = Color.White, fontSize = scale.scaledFont(18f).sp, fontWeight = FontWeight.Bold)
                StatusBadge(status)
            }

            if (!accessibilityEnabled) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF3A2F24))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("无障碍服务未开启，开启后才能执行手势。", color = Color(0xFFF0C08A), fontSize = scale.scaledFont(14f).sp)
                    ActionChip(
                        text = "前往系统设置",
                        modifier = Modifier.fillMaxWidth(),
                        primary = true,
                        onClick = onOpenAccessibilitySettings
                    )
                }
            }

            Text(
                "当前脚本：${activeScriptName ?: "未选择"}",
                color = Color(0xFFB8C2D6),
                fontSize = scale.scaledFont(13f).sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile("循环数", stats.loopCount.toString(), Modifier.weight(1f))
                MetricTile("动作数", stats.actionCount.toString(), Modifier.weight(1f))
                MetricTile("失败数", stats.failedCount.toString(), Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile("运行时长", formatElapsed(stats.elapsedMs), Modifier.weight(1f))
                MetricTile("当前动作", state.actionName ?: "—", Modifier.weight(1.4f))
            }

            if (!state.message.isNullOrBlank()) {
                Text(
                    state.message,
                    color = if (status == EngineStatus.ERROR) Color(0xFFF28B82) else Color(0xFFB8C2D6),
                    fontSize = scale.scaledFont(13f).sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionChip(
                    text = "开始",
                    modifier = Modifier.weight(1f),
                    enabled = accessibilityEnabled && !active,
                    primary = true,
                    onClick = onStart
                )
                ActionChip("暂停", Modifier.weight(1f), enabled = running, onClick = onPause)
                ActionChip("继续", Modifier.weight(1f), enabled = paused, onClick = onResume)
                ActionChip("停止", Modifier.weight(1f), enabled = active, onClick = onStop)
                ActionChip(
                    text = "重置",
                    modifier = Modifier.weight(1f),
                    enabled = status != EngineStatus.IDLE || stats.elapsedMs > 0L || stats.actionCount > 0 || stats.failedCount > 0,
                    onClick = onReset
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(status: EngineStatus) {
    val (label, textColor, background) = when (status) {
        EngineStatus.IDLE -> Triple("空闲", Color(0xFFB8C2D6), Color(0xFF2E3A4F))
        EngineStatus.RUNNING -> Triple("运行中", Color(0xFF7BE0A8), Color(0xFF1E3A2C))
        EngineStatus.PAUSED -> Triple("已暂停", Color(0xFFF2C94C), Color(0xFF3A3320))
        EngineStatus.STOPPED -> Triple("已停止", Color(0xFFB8C2D6), Color(0xFF2E3A4F))
        EngineStatus.ERROR -> Triple("失败", Color(0xFFF28B82), Color(0xFF3D2427))
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    val scale = LocalDisplayScale.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1B2432))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = Color(0xFF8E9BB3), fontSize = scale.scaledFont(12f).sp)
        Text(value, color = Color.White, fontSize = scale.scaledFont(16f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ActionChip(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val scale = LocalDisplayScale.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    !enabled -> Color(0xFF232C3D)
                    primary -> Color(0xFF3B82F6)
                    else -> Color(0xFF34425A)
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = scale.scaledButtonHeight(9f).dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (enabled) Color.White else Color(0xFF66718A),
            fontSize = scale.scaledFont(13f).sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SettingEntryCard(
    title: String,
    description: String,
    onClick: () -> Unit
) {
    val scale = LocalDisplayScale.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = scale.scaledFont(17f).sp, fontWeight = FontWeight.Bold)
                Text(description, color = Color(0xFFB8C2D6), fontSize = scale.scaledFont(13f).sp)
            }
            Text("›", color = Color(0xFFB8C2D6), fontSize = 24.sp)
        }
    }
}

@Composable
fun PlaceholderScreen(title: String, navController: NavHostController) {
    Scaffold(containerColor = Color(0xFF111722)) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = { navController.popBackStack() },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
            ) {
                Text("返回")
            }
        }
    }
}

private enum class SizeOption(val label: String, val factor: Float) {
    Small("小", 0.9f),
    Standard("标准", 1.0f),
    Large("大", 1.12f);

    companion object {
        val labels = entries.map { it.label }
    }
}

private enum class SpacingOption(val label: String, val factor: Float) {
    Compact("紧凑", 0.75f),
    Standard("标准", 1.0f),
    Loose("宽松", 1.3f);

    companion object {
        val labels = entries.map { it.label }
    }
}

private data class DisplayScale(
    val fontSize: SizeOption = SizeOption.Standard,
    val buttonSize: SizeOption = SizeOption.Standard,
    val spacing: SpacingOption = SpacingOption.Standard
) {
    val textScale: Float = fontSize.factor
    val buttonScale: Float = buttonSize.factor
    val spacingScale: Float = spacing.factor
    fun scaledFont(baseSp: Float): Float = baseSp * textScale
    fun scaledButtonHeight(baseDp: Float): Float = baseDp * buttonScale
    fun scaledSpacing(baseDp: Float): Float = baseDp * spacingScale
}

private val LocalDisplayScale = staticCompositionLocalOf { DisplayScale() }

@Composable
fun LanguageScreen(navController: NavHostController) {
    val context = LocalContext.current
    val systemLocale = Locale.getDefault()
    val languageName = when (systemLocale.language) {
        Locale.CHINESE.language -> "简体中文"
        Locale.ENGLISH.language -> "English"
        else -> systemLocale.displayName
    }

    Scaffold(containerColor = Color(0xFF111722)) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "‹",
                        color = Color.White,
                        fontSize = 28.sp,
                        modifier = Modifier
                            .clickable { navController.popBackStack() }
                            .padding(end = 12.dp)
                    )
                    Text("语言设置", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        AboutInfoRow("当前模式", "跟随系统")
                        AboutInfoRow("系统语言", languageName)
                        AboutInstruction("当前版本读取手机系统语言；完整手动语言切换和多语言资源包暂未开放。")
                    }
                }
            }

            item {
                Button(
                    onClick = { navController.popBackStack() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                ) {
                    Text("返回")
                }
            }
        }
    }
}

@Composable
fun DisplaySettingsScreen(navController: NavHostController) {
    var displayScale by rememberSaveable { mutableStateOf(DisplayScale()) }

    fun selectedSize(label: String): SizeOption = SizeOption.entries.first { it.label == label }
    fun selectedSpacing(label: String): SpacingOption = SpacingOption.entries.first { it.label == label }

    fun applyScale(
        fontSize: SizeOption = displayScale.fontSize,
        buttonSize: SizeOption = displayScale.buttonSize,
        spacing: SpacingOption = displayScale.spacing
    ) {
        displayScale = displayScale.copy(fontSize = fontSize, buttonSize = buttonSize, spacing = spacing)
    }

    CompositionLocalProvider(LocalDisplayScale provides displayScale) {
    Scaffold(containerColor = Color(0xFF111722)) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "‹",
                        color = Color.White,
                        fontSize = 28.sp,
                        modifier = Modifier
                            .clickable { navController.popBackStack() }
                            .padding(end = 12.dp)
                    )
                    Text("显示设置", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }

            item {
                DisplayOptionCard(
                    title = "界面字号",
                    options = SizeOption.labels,
                    selected = displayScale.fontSize.label,
                    onSelect = { label -> applyScale(fontSize = selectedSize(label)) }
                )
            }

            item {
                DisplayOptionCard(
                    title = "按钮大小",
                    options = SizeOption.labels,
                    selected = displayScale.buttonSize.label,
                    onSelect = { label -> applyScale(buttonSize = selectedSize(label)) }
                )
            }

            item {
                DisplayOptionCard(
                    title = "元素间距",
                    options = SpacingOption.labels,
                    selected = displayScale.spacing.label,
                    onSelect = { label -> applyScale(spacing = selectedSpacing(label)) }
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("当前预览", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "零人自动化脚本",
                            color = Color.White,
                            fontSize = (16 * displayScale.fontSize.factor).sp
                        )
                        Text(
                            "示例说明：字号、按钮大小和间距会按当前选择缩放。",
                            color = Color(0xFFB8C2D6),
                            fontSize = (13 * displayScale.textScale).sp
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(
                                (10 * displayScale.spacing.factor).dp
                            )
                        ) {
                            ActionChip("预览按钮", Modifier, enabled = true, primary = true) {}
                            ActionChip("次要按钮", Modifier, enabled = true) {}
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = { navController.popBackStack() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                ) {
                    Text("保存并返回")
                }
            }
        }
    }
    }
}

@Composable
private fun DisplayOptionCard(
    title: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
    ) {
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { option ->
                    val isSelected = option == selected
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isSelected) Color(0xFF3B82F6) else Color(0xFF34425A))
                            .clickable { onSelect(option) }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            option,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScriptEditorScreen(navController: NavHostController) {
    val steps = rememberSaveable { mutableStateOf((1..5).map { StepDraft(number = it) }) }

    Scaffold(containerColor = Color(0xFF111722)) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "‹",
                        color = Color.White,
                        fontSize = 28.sp,
                        modifier = Modifier
                            .clickable { navController.popBackStack() }
                            .padding(end = 12.dp)
                    )
                    Text("脚本框架", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("基础录制动作", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        AboutInstruction("记录点击、长按、滑动方向、坐标、按下时长和动作间隔；当前为 UI 框架，不接入真实录制。")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ActionChip("开始录制", Modifier.weight(1f), primary = true) {}
                            ActionChip("停止录制", Modifier.weight(1f)) {}
                            ActionChip("清空", Modifier.weight(1f)) {}
                        }
                    }
                }
            }

            items(steps.value.size) { index ->
                val step = steps.value[index]
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("第 ${step.number} 步", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text("对照图：${if (step.hasReference) "已选择" else "未选择"}", color = Color(0xFFB8C2D6), fontSize = 13.sp)
                        }
                        AboutInstruction("放置本步起始页面截图；识别成功后执行下方子动作，再进入下一步。")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ActionChip("选择截图", Modifier.weight(1f)) {}
                            ActionChip("添加子动作", Modifier.weight(1f)) {}
                            ActionChip("分支点位", Modifier.weight(1f)) {}
                        }
                        step.actions.forEach { action ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1B2432))
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(action, color = Color.White, fontSize = 13.sp)
                                Text("编辑", color = Color(0xFF6EA8FE), fontSize = 13.sp)
                            }
                        }
                        AboutInstruction("本步完成后跳转：第 ${(step.number + 1).coerceAtMost(5)} 步；扫描两次失败后上报 API。")
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("纠错框架", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        AboutInstruction("两次扫描失败后，本地停止并上报步骤、目标和截图；API 对照五张图判断当前页面，再生成回退点位。")
                        AboutInstruction("当前页面不在五张对照组内时，第一版直接停止任务。")
                    }
                }
            }
        }
    }
}

private data class StepDraft(
    val number: Int,
    val hasReference: Boolean = false,
    val actions: List<String> = listOf("子动作 1", "等待 1 秒")
)

@Composable
fun AiChatScreen(navController: NavHostController) {
    val messages = rememberSaveable {
        mutableStateOf(
            listOf(
                "五张对照组上传后，先解析并留存每张图的后退坐标、步骤编号和页面状态；OCR 报错后本地暂停，等待 API 指令。",
                "API 按当前截图匹配第几张图，再从对应对照组取后退坐标生成连续回退任务；本地按坐标执行，不重复识图。回退后确认是第一张图，再继续运行原始脚本。"
            )
        )
    }
    var input by rememberSaveable { mutableStateOf("") }
    var retryCount by rememberSaveable { mutableIntStateOf(0) }
    var maxRetries by rememberSaveable { mutableIntStateOf(3) }
    var stopAfterOneError by rememberSaveable { mutableStateOf(false) }
    val referenceImages = rememberSaveable { mutableStateOf(listOf<String?>(null, null, null, null, null)) }

    Scaffold(containerColor = Color(0xFF111722)) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "‹",
                        color = Color.White,
                        fontSize = 28.sp,
                        modifier = Modifier
                            .clickable { navController.popBackStack() }
                            .padding(end = 12.dp)
                    )
                    Text("AI 助手", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("OCR 与 API 纠错流程", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        AboutInstruction("1. 本地 OCR 识别图片和文字，形成脚本定位数据。")
                        AboutInstruction("2. OCR 结果提交给 API 文本模型纠错，修正错字、漏字和点位描述。")
                        AboutInstruction("3. API 平时后台待命，不截图、不工作；只有本地 OCR 找不到目标文字或图片时，才把报错和当前截图发给 API。")
                        AboutInstruction("4. 五张对照组上传后只留存精简数据：步骤编号、页面状态、后退/关闭坐标和动作间隔；不需要运行时反复解析整张图片。")
                        AboutInstruction("5. OCR 报错后先停止当前任务，不再继续识图或上报重复错误；API 判断当前匹配第几张图后，从对应对照组取后退坐标，生成 2 到 4 个连续点位动作，动作之间按设定间隔执行。")
                        AboutInstruction("6. 本地 OCR 执行回退任务时按固定坐标点击，不重复识图；每完成一段再取一张截图对照。确认回到第一张起始图后，重置原始任务并继续运行；再次报错或五张都不匹配，直接停止。")
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("对照组截图", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        AboutInstruction("对照组最多放入五张手机屏幕照片；图片必须是当前手机屏幕尺寸或等比例截图。上传后解析出每张图的后退坐标、对应步骤和间隔，供 API 生成回退任务；五张都不匹配时，直接停止任务。")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            referenceImages.value.forEachIndexed { index, uri ->
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF34425A)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(uri?.let { "${index + 1}" } ?: "空", color = Color.White, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("纠错停止规则", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        AboutInstruction("默认规则：同一报错允许矫正 3 次；若配置为 5 次，则允许矫正 5 次；若开启单次停止，矫正 1 次后仍报错即停止 API 自动自动化。")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(3, 5, 1).forEach { value ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (maxRetries == value) Color(0xFF3B82F6) else Color(0xFF34425A))
                                        .clickable {
                                            maxRetries = value
                                            stopAfterOneError = value == 1
                                        }
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                ) {
                                    Text(if (value == 1) "1 次即停" else "${value} 次矫正", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        AboutInstruction("当前设置：${maxRetries} 次矫正后停止；本轮已重试 ${retryCount} 次。")
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("AI 对话", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        messages.value.forEach { message ->
                            Text(message, color = Color(0xFFD6DEEC), fontSize = 13.sp, lineHeight = 20.sp)
                        }
                        TextField(
                            value = input,
                            onValueChange = { input = it },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color(0xFF1A2230),
                                unfocusedContainerColor = Color(0xFF1A2230),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            singleLine = true,
                            placeholder = { Text("询问脚本报错、截图对照或矫正建议", color = Color(0xFF66718A)) }
                        )
                        ActionChip(
                            text = "发送",
                            modifier = Modifier.fillMaxWidth(),
                            primary = true,
                            onClick = {
                                if (input.isNotBlank()) {
                                    messages.value = messages.value + "你：$input"
                                    input = ""
                                    retryCount = retryCount + 1
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AboutScreen(navController: NavHostController) {
    val context = LocalContext.current

    fun openUrl(url: String) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun openEmail(email: String) {
        context.startActivity(
            Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    Scaffold(containerColor = Color(0xFF111722)) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "‹",
                        color = Color.White,
                        fontSize = 28.sp,
                        modifier = Modifier
                            .clickable { navController.popBackStack() }
                            .padding(end = 12.dp)
                    )
                    Text("关于与开源", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        AboutInfoRow("应用名称", "零人 连点器")
                        AboutInfoRow("版本号", "2.2.1")
                        AboutInfoRow("开发者", "绫人")
                        AboutLinkRow(
                            label = "联系邮箱",
                            value = "z2644859678@gmail.com",
                            onClick = { openEmail("z2644859678@gmail.com") }
                        )
                        AboutLinkRow(
                            label = "开源地址",
                            value = "https://github.com/z2644859678-code/linren-",
                            onClick = { openUrl("https://github.com/z2644859678-code/linren-") }
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("API 与模型接入", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        AboutInstruction("API 接入：预留 API 地址、密钥和模型选择配置位；后续接入截图上传、模型识别和动作指令返回。")
                        AboutInstruction("模型接入：支持接入视觉理解模型，由 AI 对照当前手机屏幕画面，识别目标图标、按钮和文字位置。")
                        AboutInstruction("实时对照：运行时循环截图或取帧，将画面交给模型判断，再通过无障碍手势执行点击、长按、滑动和等待。")
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("使用说明", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        AboutInstruction("1. 打开应用后，先进入系统无障碍设置，开启零人 连点器的无障碍服务。")
                        AboutInstruction("2. 回到应用，新建或选择脚本，配置点击、长按、滑动、等待等动作。")
                        AboutInstruction("3. 点击开始运行后，可通过暂停、继续、停止或重置控制任务。")
                        AboutInstruction("4. 运行前请确认脚本坐标、动作间隔、重复次数和停止条件符合当前设备分辨率。")
                        AboutInstruction("5. 如手势执行失败，请检查无障碍权限、后台运行限制、屏幕是否锁屏以及目标应用是否存在弹窗或加载页。")
                        AboutInstruction("6. 本应用仅用于个人学习、测试和合法的自动化操作，请勿用于绕过平台规则、作弊、刷量、欺诈或其他违规行为。")
                    }
                }
            }

            item {
                Button(
                    onClick = { navController.popBackStack() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                ) {
                    Text("返回")
                }
            }
        }
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color(0xFFB8C2D6), fontSize = 14.sp)
        Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun AboutLinkRow(label: String, value: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Color(0xFFB8C2D6), fontSize = 14.sp)
        Text(
            value,
            color = Color(0xFF6EA8FE),
            fontSize = 14.sp,
            modifier = Modifier.clickable(onClick = onClick)
        )
    }
}

@Composable
private fun AboutInstruction(text: String) {
    Text(text, color = Color(0xFFD6DEEC), fontSize = 13.sp, lineHeight = 20.sp)
}

@Composable
fun AppearanceScreen(navController: NavHostController) {
    var appName by rememberSaveable { mutableStateOf("零人 连点器") }
    var selectedIcon by rememberSaveable { mutableStateOf(0) }
    var uploadedIconUri by rememberSaveable { mutableStateOf<String?>(null) }
    val iconColors = listOf(0xFF3B82F6, 0xFF22C55E, 0xFF8B5CF6, 0xFFF97316)
    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uploadedIconUri = uri?.toString()
    }

    Scaffold(containerColor = Color(0xFF111722)) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("‹", color = Color.White, fontSize = 28.sp, modifier = Modifier
                        .clickable { navController.popBackStack() }
                        .padding(end = 12.dp))
                    Text("应用名称与图标", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("应用显示名称", color = Color.White, fontWeight = FontWeight.Bold)
                        TextField(
                            value = appName,
                            onValueChange = { appName = it },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color(0xFF1A2230),
                                unfocusedContainerColor = Color(0xFF1A2230),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            singleLine = true
                        )
                        Text(
                            "说明：当前版本会把名称保存在应用内；桌面显示名称随安装包资源更新。上传图标前请准备方形图片，建议 1024×1024。",
                            color = Color(0xFFB8C2D6),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF242E3F))
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("选择图标方案", color = Color.White, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            iconColors.forEachIndexed { index, color ->
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(Color(color))
                                        .clickable { selectedIcon = index },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(if (selectedIcon == index) "✓" else "灵", color = Color.White)
                                }
                            }
                        }
                        Text(
                            uploadedIconUri?.let { "已选择图片：$it" } ?: "说明：上传图片后会作为启动器前景图；真实桌面图标需在资源包中生成各尺寸图标。",
                            color = Color(0xFFB8C2D6),
                            fontSize = 12.sp
                        )
                        ActionChip(
                            text = "上传图标图片",
                            modifier = Modifier.fillMaxWidth(),
                            primary = true,
                            onClick = { iconPicker.launch("image/*") }
                        )
                    }
                }
            }

            item {
                Button(
                    onClick = { navController.popBackStack() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                ) {
                    Text("保存并返回")
                }
            }
        }
    }
}
