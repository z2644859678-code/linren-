package com.lingren.app

import android.os.Bundle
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = Color(0xFF3B82F6))) {
                LingRenApp()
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
    }
}

private data class ScriptItem(
    val name: String,
    val summary: String
)

private val sampleScripts = listOf(
    ScriptItem("游戏连点脚本", "3 个动作 · 循环 5 次"),
    ScriptItem("签到滑动脚本", "滑动动作 · 循环 1 次"),
    ScriptItem("重复点击脚本", "单点动作 · 循环 999 次")
)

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
    SettingEntry("语言设置", "切换应用语言和界面文案", "语言设置"),
    SettingEntry("关于与开源", "查看应用版本、开源项目地址、开发者信息和使用说明", "关于与开源")
)

@Composable
fun HomeScreen(navController: NavHostController) {
    Scaffold(containerColor = Color(0xFF111722)) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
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
                        fontSize = 28.sp,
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
                        Text("开始新建动作", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("录制点击、滑动和等待，组合成自动化脚本", color = Color(0xFFB8C2D6), fontSize = 15.sp)
                        Button(
                            onClick = { navController.navigate("placeholder/新建脚本") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                        ) {
                            Text("新建脚本", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("我的脚本", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "批量管理",
                        color = Color(0xFFB8C2D6),
                        modifier = Modifier.clickable { navController.navigate("placeholder/批量管理") }
                    )
                }
            }

            items(sampleScripts.size) { index ->
                val item = sampleScripts[index]
                ScriptCard(item, navController)
            }

            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("外观与应用信息", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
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
                SettingEntryCard(entry.title, entry.description) {
                    navController.navigate("placeholder/${entry.title}")
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ScriptCard(item: ScriptItem, navController: NavHostController) {
    Card(
        modifier = Modifier.fillMaxWidth(),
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
                    .background(Color(0xFF3B82F6)),
                contentAlignment = Alignment.Center
            ) {
                Text("G", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            ) {
                Text(item.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(item.summary, color = Color(0xFFB8C2D6), fontSize = 13.sp)
            }
            Text("运行", color = Color(0xFF6EA8FE), modifier = Modifier
                .padding(horizontal = 8.dp)
                .clickable { navController.navigate("placeholder/运行状态") })
            Text("编辑", color = Color(0xFF6EA8FE), modifier = Modifier
                .padding(horizontal = 8.dp)
                .clickable { navController.navigate("placeholder/脚本编辑") })
        }
    }
}

@Composable
private fun SettingEntryCard(
    title: String,
    description: String,
    onClick: () -> Unit
) {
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
                Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(description, color = Color(0xFFB8C2D6), fontSize = 13.sp)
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
            Spacer(Modifier.height(24.dp))
            Text("12345", color = Color(0xFF6EA8FE), fontSize = 36.sp, fontWeight = FontWeight.Bold)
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

@Composable
fun AppearanceScreen(navController: NavHostController) {
    var appName by rememberSaveable { mutableStateOf("灵人") }
    var selectedIcon by rememberSaveable { mutableStateOf(0) }
    val iconColors = listOf(0xFF3B82F6, 0xFF22C55E, 0xFF8B5CF6, 0xFFF97316)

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
                            "说明：首版先把名称保存在页面内；真实桌面名称需要后续在安装包资源中切换。",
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
                            "说明：首版为界面内选择；真实更换桌面图标需后续接入 activity-alias 和图标资源。",
                            color = Color(0xFFB8C2D6),
                            fontSize = 12.sp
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
