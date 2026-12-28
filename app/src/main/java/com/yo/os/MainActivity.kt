package com.yo.os

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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
private val Muted = Color(0xFF77727F)
private val AccentOptions = listOf(Purple, Orange, White, Color(0xFF22D3EE), Color(0xFFA3E635))
private const val WIDGET_HOST_ID = 0x594F
private const val PREFS_NAME = "yo_launcher"
private const val KEY_ACCENT = "accent"
private const val KEY_COLUMNS = "columns"
private const val KEY_FAVORITES = "favorites"
private const val KEY_WIDGET_ID = "widget_id"

class MainActivity : ComponentActivity() {
    private val preferences by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }
    private val widgetHost by lazy { AppWidgetHost(this, WIDGET_HOST_ID) }

    var widgetId by mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID)
        private set
    var appRefreshVersion by mutableIntStateOf(0)
        private set

    private var pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    private val widgetConfiguration =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val id = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                ?: pendingWidgetId
            if (result.resultCode == RESULT_OK) {
                saveWidget(id)
            } else {
                widgetHost.deleteAppWidgetId(id)
            }
        }

    private val widgetPicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val id = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                ?: pendingWidgetId
            if (result.resultCode != RESULT_OK || id == AppWidgetManager.INVALID_APPWIDGET_ID) {
                widgetHost.deleteAppWidgetId(pendingWidgetId)
                return@registerForActivityResult
            }

            val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)
            if (provider?.configure != null) {
                val configureIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .setComponent(provider.configure)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                widgetConfiguration.launch(configureIntent)
            } else {
                saveWidget(id)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = preferences.getInt(KEY_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setContent { YoApp(this) }
    }

    override fun onStart() {
        super.onStart()
        widgetHost.startListening()
    }

    override fun onStop() {
        widgetHost.stopListening()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        appRefreshVersion++
    }

    fun launchApp(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            Toast.makeText(this, "Приложение больше недоступно", Toast.LENGTH_SHORT).show()
        } else {
            startActivity(launchIntent)
        }
    }

    fun openWidgetPicker() {
        pendingWidgetId = widgetHost.allocateAppWidgetId()
        widgetPicker.launch(
            Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
        )
    }

    fun removeWidget() {
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            widgetHost.deleteAppWidgetId(widgetId)
            saveWidget(AppWidgetManager.INVALID_APPWIDGET_ID)
        }
    }

    fun createWidgetView(): View? {
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val manager = AppWidgetManager.getInstance(this)
        val provider = manager.getAppWidgetInfo(widgetId) ?: return null
        return widgetHost.createView(this, widgetId, provider).apply {
            setAppWidget(widgetId, provider)
        }
    }

    private fun saveWidget(id: Int) {
        widgetId = id
        preferences.edit().putInt(KEY_WIDGET_ID, id).apply()
    }

    fun loadApps(): List<Launchable> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(launcherIntent, 0)
            .asSequence()
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                Launchable(
                    label = info.loadLabel(packageManager).toString(),
                    packageName = info.activityInfo.packageName,
                    icon = info.loadIcon(packageManager)
                )
            }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
            .toList()
    }
}

data class Launchable(
    val label: String,
    val packageName: String,
    val icon: Drawable,
    val isSystem: Boolean = false,
    val canLaunch: Boolean = true
)

@Composable
private fun YoApp(activity: MainActivity) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var page by remember { mutableStateOf("home") }
    val preferences = activity.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
    var accentArgb by remember { mutableIntStateOf(preferences.getInt(KEY_ACCENT, Purple.value.toInt())) }
    var columns by remember { mutableIntStateOf(preferences.getInt(KEY_COLUMNS, 4).coerceIn(3, 6)) }
    var favorites by remember {
        mutableStateOf(preferences.getString(KEY_FAVORITES, null)?.split('\n')?.filter(String::isNotBlank).orEmpty())
    }
    val accent = Color(accentArgb)
    val refreshVersion = activity.appRefreshVersion
    val apps = remember(refreshVersion) { activity.loadApps() }

    LaunchedEffect(apps) {
        if (!preferences.contains(KEY_FAVORITES)) {
            favorites = apps.take(8).map { it.packageName }
            preferences.edit().putString(KEY_FAVORITES, favorites.joinToString("\n")).apply()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }

    BackHandler(enabled = page != "home") { page = "home" }

    val locale = Locale.getDefault()
    val date = remember(now, locale) {
        SimpleDateFormat("EEEE, d MMMM", locale).format(Date(now))
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }
    val time = remember(now) { SimpleDateFormat("HH:mm", locale).format(Date(now)) }
    val battery = remember(now) {
        val intent = activity.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra("level", -1) ?: -1
        val scale = intent?.getIntExtra("scale", -1) ?: -1
        if (level >= 0 && scale > 0) "${level * 100 / scale}%" else "—"
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Ink,
            surface = Panel,
            primary = accent,
            onPrimary = Ink,
            onBackground = White,
            onSurface = White
        )
    ) {
        Box(Modifier.fillMaxSize().background(Ink)) {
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
                drawLine(
                    Orange.copy(alpha = .9f),
                    Offset(size.width - 42f, size.height),
                    Offset(size.width, size.height),
                    3f,
                    cap = StrokeCap.Square
                )
            }

            when (page) {
                "apps" -> AppDrawer(apps, columns, accent, activity) { page = "home" }
                "settings" -> SettingsPage(
                    apps = apps,
                    favorites = favorites,
                    columns = columns,
                    accent = accent,
                    widgetId = activity.widgetId,
                    onBack = { page = "home" },
                    onAccent = {
                        accentArgb = it.value.toInt()
                        preferences.edit().putInt(KEY_ACCENT, accentArgb).apply()
                    },
                    onColumns = {
                        columns = it
                        preferences.edit().putInt(KEY_COLUMNS, it).apply()
                    },
                    onFavorite = { packageName ->
                        favorites = if (packageName in favorites) {
                            favorites - packageName
                        } else {
                            favorites + packageName
                        }
                        preferences.edit().putString(KEY_FAVORITES, favorites.joinToString("\n")).apply()
                    },
                    onMoveFavorite = { packageName, offset ->
                        val index = favorites.indexOf(packageName)
                        val target = index + offset
                        if (index >= 0 && target in favorites.indices) {
                            favorites = favorites.toMutableList().apply {
                                add(target, removeAt(index))
                            }
                            preferences.edit().putString(KEY_FAVORITES, favorites.joinToString("\n")).apply()
                        }
                    },
                    onAddWidget = activity::openWidgetPicker,
                    onRemoveWidget = activity::removeWidget
                )
                else -> HomePage(
                    time = time,
                    date = date,
                    battery = battery,
                    accent = accent,
                    columns = columns,
                    favorites = favorites.mapNotNull { packageName ->
                        apps.firstOrNull { it.packageName == packageName }
                    },
                    widgetId = activity.widgetId,
                    activity = activity,
                    onApps = { page = "apps" },
                    onSettings = { page = "settings" }
                )
            }
        }
    }
}

@Composable
private fun HomePage(
    time: String,
    date: String,
    battery: String,
    accent: Color,
    columns: Int,
    favorites: List<Launchable>,
    widgetId: Int,
    activity: MainActivity,
    onApps: () -> Unit,
    onSettings: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                Text(date.uppercase(Locale.getDefault()), color = Muted, fontSize = 10.sp, letterSpacing = 1.2.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("SYSTEM", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
                Text("READY", color = accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("ANDROID / HYPEROS", color = Muted, fontSize = 8.sp)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InfoPanel("WEATHER", "Нет источника", "ДОБАВЬТЕ ВИДЖЕТ", accent, Modifier.weight(1f))
            InfoPanel("BATTERY", battery, "СИСТЕМНЫЙ СТАТУС", Orange, Modifier.weight(1f))
        }

        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            AndroidView(
                factory = { activity.createWidgetView() ?: android.view.View(activity) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp)
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("QUICK ACCESS", color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Spacer(Modifier.weight(1f))
            Text("ALL APPS  ↗", color = accent, fontSize = 10.sp, modifier = Modifier.clickable { onApps() })
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            items(favorites, key = { it.packageName }) { app ->
                AppTile(app, accent) { activity.launchApp(app.packageName) }
            }
        }

        Row(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp))
                .border(1.dp, Panel2, RoundedCornerShape(14.dp)).padding(9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(start = 5.dp)) {
                Text("YO! CONTROL", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                Text("Панель управления", color = Muted, fontSize = 10.sp)
            }
            IconButton(onClick = onApps) { Icon(Icons.Default.Apps, "Приложения", tint = White) }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Tune, "Настройки", tint = Orange) }
        }
    }
}

@Composable
private fun InfoPanel(title: String, value: String, foot: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.background(Panel, RoundedCornerShape(12.dp))
            .border(1.dp, color.copy(alpha = .35f), RoundedCornerShape(12.dp)).padding(12.dp)
    ) {
        Text(title, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        Spacer(Modifier.height(8.dp))
        Text(value, color = White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(foot, color = Muted, fontSize = 8.sp, letterSpacing = .5.sp, maxLines = 1)
    }
}

@Composable
private fun AppTile(app: Launchable, accent: Color, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Panel.copy(alpha = .95f), RoundedCornerShape(12.dp))
            .border(1.dp, Panel2, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(vertical = 11.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppIcon(app, Modifier.size(31.dp))
        Spacer(Modifier.height(7.dp))
        Text(app.label, color = White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        Box(Modifier.width(15.dp).height(2.dp).background(accent.copy(alpha = .55f), CircleShape))
    }
}

@Composable
private fun AppIcon(app: Launchable, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { context ->
            android.widget.ImageView(context).apply {
                contentDescription = app.label
                setImageDrawable(app.icon)
            }
        },
        update = { imageView ->
            imageView.contentDescription = app.label
            imageView.setImageDrawable(app.icon)
        },
        modifier = modifier
    )
}

@Composable
private fun AppDrawer(
    apps: List<Launchable>,
    columns: Int,
    accent: Color,
    activity: MainActivity,
    onBack: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filteredApps = remember(apps, search) {
        if (search.isBlank()) apps
        else apps.filter { it.label.contains(search.trim(), ignoreCase = true) }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("←", color = Orange, fontSize = 26.sp, modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.width(14.dp))
            Column {
                Text("APPLICATIONS", color = accent, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text("${apps.size} INSTALLED", color = Muted, fontSize = 9.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, "Поиск", tint = Muted, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                textStyle = LocalTextStyle.current.copy(color = White, fontSize = 14.sp),
                decorationBox = { inner ->
                    if (search.isEmpty()) Text("Поиск приложений", color = Muted, fontSize = 14.sp)
                    inner()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(12.dp))
        if (filteredApps.isEmpty()) {
            Text("Ничего не найдено", color = Muted, modifier = Modifier.padding(8.dp))
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(filteredApps, key = { it.packageName }) { app ->
                    AppTile(app, accent) { activity.launchApp(app.packageName) }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(
    apps: List<Launchable>,
    favorites: List<String>,
    columns: Int,
    accent: Color,
    widgetId: Int,
    onBack: () -> Unit,
    onAccent: (Color) -> Unit,
    onColumns: (Int) -> Unit,
    onFavorite: (String) -> Unit,
    onMoveFavorite: (String, Int) -> Unit,
    onAddWidget: () -> Unit,
    onRemoveWidget: () -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 18.dp, bottom = 24.dp)
    ) {
        item {
            Text("←  PERSONALIZATION", color = Orange, modifier = Modifier.clickable { onBack() }, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(22.dp))
            Text("YO! SETTINGS", color = White, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            Text("Оформление и быстрый доступ", color = Muted, fontSize = 12.sp)
        }
        item {
            SettingsHeading("COLOR PROFILE")
            Text("Акцент интерфейса", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccentOptions.forEach { color ->
                    Box(
                        Modifier.size(43.dp).background(color, CircleShape)
                            .border(if (accent == color) 3.dp else 1.dp, White.copy(alpha = .55f), CircleShape)
                            .clickable { onAccent(color) }
                    )
                }
            }
        }
        item {
            SettingsHeading("HOME GRID")
            Text("Число столбцов", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (3..6).forEach { count ->
                    FilterChip(
                        selected = columns == count,
                        onClick = { onColumns(count) },
                        label = { Text("$count") }
                    )
                }
            }
        }
        item {
            SettingsHeading("ANDROID WIDGET")
            Text(
                if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                    "Выберите виджет из установленных приложений"
                } else {
                    "Виджет добавлен на главный экран"
                },
                color = Muted,
                fontSize = 12.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onAddWidget) { Text("ДОБАВИТЬ") }
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    OutlinedButton(onClick = onRemoveWidget) { Text("УДАЛИТЬ") }
                }
            }
        }
        item {
            SettingsHeading("QUICK ACCESS")
            Text("Отметьте приложения, затем меняйте их порядок стрелками.", color = Muted, fontSize = 12.sp)
            Text("Порядок определяет расположение значков в сетке главного экрана.", color = Muted, fontSize = 11.sp)
        }
        items(apps, key = { "favorite-${it.packageName}" }) { app ->
            Row(
                Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp))
                    .clickable { onFavorite(app.packageName) }.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val favoriteIndex = favorites.indexOf(app.packageName)
                AppIcon(app, Modifier.size(27.dp))
                Text(app.label, color = White, modifier = Modifier.weight(1f).padding(start = 10.dp), maxLines = 1)
                if (favoriteIndex >= 0) {
                    IconButton(
                        onClick = { onMoveFavorite(app.packageName, -1) },
                        enabled = favoriteIndex > 0
                    ) {
                        Icon(
                            Icons.Default.KeyboardArrowUp,
                            contentDescription = "Поднять ${app.label}",
                            tint = if (favoriteIndex > 0) accent else Muted
                        )
                    }
                    IconButton(
                        onClick = { onMoveFavorite(app.packageName, 1) },
                        enabled = favoriteIndex < favorites.lastIndex
                    ) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "Опустить ${app.label}",
                            tint = if (favoriteIndex < favorites.lastIndex) accent else Muted
                        )
                    }
                }
                Checkbox(checked = app.packageName in favorites, onCheckedChange = { onFavorite(app.packageName) })
            }
        }
    }
}

@Composable
private fun SettingsHeading(title: String) {
    Text(title, color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
    Spacer(Modifier.height(5.dp))
}
