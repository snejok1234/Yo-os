package com.yo.os

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF09090D)
private val Panel = Color(0xFF14131A)
private val Panel2 = Color(0xFF1B1922)
private val Purple = Color(0xFFA855F7)
private val Orange = Color(0xFFFF851B)
private val White = Color(0xFFF2F0F5)
private val Muted = Color(0xFF8B8794)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(9, 9, 13)
        window.navigationBarColor = android.graphics.Color.rgb(9, 9, 13)
        setContent { YoApp(this) }
    }
}

private data class Launchable(val label: String, val packageName: String, val icon: android.graphics.drawable.Drawable)

@Composable
private fun YoApp(activity: MainActivity) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var page by remember { mutableStateOf("home") }
    var accent by remember { mutableStateOf(Purple) }
    var showAll by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val date = remember(now) {
        SimpleDateFormat("EEEE, d MMMM", Locale("ru")).format(Date(now))
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("ru")) else it.toString() }
    }
    val time = remember(now) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)) }

    val apps = remember {
        val pm = activity.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0)
            .mapNotNull { info ->
                val pkg = info.activityInfo.packageName
                if (pkg == activity.packageName) null
                else Launchable(info.loadLabel(pm).toString(), pkg, info.loadIcon(pm))
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = accent, onPrimary = Ink,
        onBackground = White, onSurface = White
    )) {
        Box(Modifier.fillMaxSize().background(Ink)) {
            // Subtle technical grid and corner accents.
            Canvas(Modifier.fillMaxSize()) {
                val step = 34f
                var x = 0f
                while (x < size.width) {
                    drawLine(Color(0xFF201B2A), Offset(x, 0f), Offset(x, size.height), 0.5f)
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(Color(0xFF201B2A), Offset(0f, y), Offset(size.width, y), 0.5f)
                    y += step
                }
                drawLine(accent.copy(alpha = .8f), Offset(0f, 0f), Offset(42f, 0f), 3f)
                drawLine(Orange.copy(alpha = .9f), Offset(size.width - 42f, size.height), Offset(size.width, size.height), 3f)
            }

            when (page) {
                "apps" -> AppDrawer(apps, activity, onBack = { page = "home" })
                "settings" -> SettingsPage(accent, onAccent = { accent = it }, onBack = { page = "home" })
                else -> HomePage(
                    time = time, date = date, accent = accent,
                    onApps = { page = "apps" }, onSettings = { page = "settings" },
                    apps = apps, activity = activity
                )
            }
        }
    }
}

@Composable
private fun HomePage(
    time: String, date: String, accent: Color,
    onApps: () -> Unit, onSettings: () -> Unit,
    apps: List<Launchable>, activity: MainActivity
) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("YO!", color = accent, fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                Text("PERSONAL SYSTEM  /  01", color = Muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
            }
            Text("● ONLINE", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(time, color = White, fontSize = 58.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp)
                Text(date.uppercase(Locale("ru")), color = Muted, fontSize = 10.sp, letterSpacing = 1.2.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("SYSTEM", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
                Text("READY", color = accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("ANDROID / HYPEROS", color = Muted, fontSize = 8.sp)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InfoPanel("WEATHER", "Добавить позже", "LOCAL DATA", accent, Modifier.weight(1f))
            InfoPanel("BATTERY", "Системный статус", "LIVE MODULE", Orange, Modifier.weight(1f))
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("QUICK ACCESS", color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Spacer(Modifier.weight(1f))
            Text("ALL APPS  ↗", color = accent, fontSize = 10.sp, modifier = Modifier.clickable { onApps() })
        }

        val favorites = apps.take(8)
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            items(favorites) { app ->
                AppTile(app) {
                    activity.packageManager.getLaunchIntentForPackage(app.packageName)?.let(activity::startActivity)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).border(1.dp, Panel2, RoundedCornerShape(14.dp)).padding(13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("YO! CONTROL", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                Text("Персональная панель управления", color = Muted, fontSize = 10.sp)
            }
            IconButton(onClick = onApps) { Icon(Icons.Default.Apps, "Приложения", tint = White) }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Tune, "Настройки", tint = Orange) }
        }
    }
}

@Composable
private fun InfoPanel(title: String, value: String, foot: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.background(Panel, RoundedCornerShape(12.dp)).border(1.dp, color.copy(alpha = .35f), RoundedCornerShape(12.dp)).padding(12.dp)) {
        Text(title, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        Spacer(Modifier.height(9.dp))
        Text(value, color = White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(foot, color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
    }
}

@Composable
private fun AppTile(app: Launchable, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Panel.copy(alpha = .95f), RoundedCornerShape(12.dp))
            .border(1.dp, Panel2, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.graphics.painter.DrawablePainter(app.icon),
            contentDescription = app.label,
            modifier = Modifier.size(29.dp)
        )
        Spacer(Modifier.height(7.dp))
        Text(app.label, color = White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AppDrawer(apps: List<Launchable>, activity: MainActivity, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("←", color = Orange, fontSize = 26.sp, modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.width(14.dp))
            Column {
                Text("APPLICATIONS", color = Purple, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text("${apps.size} INSTALLED", color = Muted, fontSize = 9.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        LazyVerticalGrid(columns = GridCells.Fixed(4), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(apps) { app ->
                AppTile(app) {
                    activity.packageManager.getLaunchIntentForPackage(app.packageName)?.let(activity::startActivity)
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(accent: Color, onAccent: (Color) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("←  PERSONALIZATION", color = Orange, modifier = Modifier.clickable { onBack() }, fontWeight = FontWeight.Bold)
        Text("COLOR PROFILE", color = White, fontSize = 20.sp, fontWeight = FontWeight.Black)
        Text("Выбери основной акцент интерфейса.", color = Muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(Purple, Orange, Color(0xFFF2F0F5)).forEach { color ->
                Box(
                    Modifier.size(54.dp).background(color, RoundedCornerShape(12.dp))
                        .border(if (accent == color) 3.dp else 1.dp, White.copy(alpha = .65f), RoundedCornerShape(12.dp))
                        .clickable { onAccent(color) }
                )
            }
        }
        Text("Дополнительные настройки и редактор модулей будут добавлены в следующих версиях.", color = Muted, fontSize = 11.sp)
    }
}
