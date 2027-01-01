// YO! OS 3.0 modular Android launcher
package com.yo.os

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val YoInk = Color(0xFF08090D)
private val YoPanel = Color(0xFF12131A)
private val YoBorder = Color(0xFF34303A)
private val YoPurple = Color(0xFF9B83D5)
private val YoOrange = Color(0xFFFFA33A)
private val YoGold = Color(0xFFFFC66D)
private val YoWhite = Color(0xFFF4F0E9)
private val YoMuted = Color(0xFF89838A)

class LauncherActivity : ComponentActivity() {
    private val preferences by lazy { getSharedPreferences("yo_launcher", MODE_PRIVATE) }
    private val widgetHost by lazy { AppWidgetHost(this, 0x594F) }

    var widgetIds by mutableStateOf<List<Int>>(emptyList())
        private set
    val widgetId: Int get() = widgetIds.firstOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
    var appRefreshVersion by mutableIntStateOf(0)
        private set
    private var pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    private val widgetConfiguration =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val id = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                ?: pendingWidgetId
            if (result.resultCode == RESULT_OK) saveWidget(id)
            else widgetHost.deleteAppWidgetId(id)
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
            } else saveWidget(id)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val savedIds = runCatching {
            val array = org.json.JSONArray(preferences.getString("widget_ids_json", "[]") ?: "[]")
            (0 until array.length()).map { array.optInt(it, AppWidgetManager.INVALID_APPWIDGET_ID) }
                .filter { it != AppWidgetManager.INVALID_APPWIDGET_ID &&
                    AppWidgetManager.getInstance(this).getAppWidgetInfo(it) != null }
        }.getOrDefault(emptyList())
        val legacyId = preferences.getInt("widget_id", AppWidgetManager.INVALID_APPWIDGET_ID)
        widgetIds = (savedIds.ifEmpty {
            if (legacyId != AppWidgetManager.INVALID_APPWIDGET_ID &&
                AppWidgetManager.getInstance(this).getAppWidgetInfo(legacyId) != null) listOf(legacyId)
            else emptyList()
        }).distinct()
        persistWidgetIds(widgetIds)
        setContent { YoLauncherTheme(this) }
    }

    override fun onStart() {
        super.onStart()
        widgetHost.startListening()
    }

    override fun onResume() {
        super.onResume()
        appRefreshVersion++
    }

    override fun onStop() {
        widgetHost.stopListening()
        super.onStop()
    }

    fun openWidgetPicker() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_APP_WIDGETS)) {
            Toast.makeText(this, "На устройстве нет поддержки Android-виджетов", Toast.LENGTH_LONG).show()
            return
        }
        pendingWidgetId = widgetHost.allocateAppWidgetId()
        val pickerIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
        try {
            if (pickerIntent.resolveActivity(packageManager) == null) {
                widgetHost.deleteAppWidgetId(pendingWidgetId)
                pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
                Toast.makeText(this, "Системный выбор виджетов недоступен. Проверь обновление Android System UI.", Toast.LENGTH_LONG).show()
                return
            }
            widgetPicker.launch(pickerIntent)
        } catch (error: Exception) {
            widgetHost.deleteAppWidgetId(pendingWidgetId)
            pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
            Toast.makeText(this, "Не удалось открыть список виджетов: " + (error.message ?: "ошибка Android"), Toast.LENGTH_LONG).show()
        }
    }

    fun removeWidget(id: Int) {
        if (id !in widgetIds) return
        widgetHost.deleteAppWidgetId(id)
        persistWidgetIds(widgetIds.filterNot { it == id })
    }

    fun createWidgetView(id: Int): View? {
        if (id !in widgetIds) return null
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(id) ?: return null
        return widgetHost.createView(this, id, provider).apply { setAppWidget(id, provider) }
    }

    private fun saveWidget(id: Int) {
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        persistWidgetIds((widgetIds + id).distinct())
    }

    private fun persistWidgetIds(ids: List<Int>) {
        widgetIds = ids.distinct()
        val encoded = org.json.JSONArray().apply { widgetIds.forEach(::put) }
        preferences.edit()
            .putString("widget_ids_json", encoded.toString())
            .putInt("widget_id", widgetIds.firstOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID)
            .apply()
    }
    fun launchApp(packageName: String) {
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            startActivity(it)
        } ?: Toast.makeText(this, "Приложение недоступно", Toast.LENGTH_SHORT).show()
    }

    fun loadApps(): List<Launchable> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(launcherIntent, 0)
            .asSequence()
            .filter { it.activityInfo != null }
            .distinctBy { it.activityInfo.packageName }
            .mapNotNull { resolve ->
                try {
                    val info = resolve.activityInfo.applicationInfo
                    val appPackage = resolve.activityInfo.packageName
                    if (appPackage == packageName) return@mapNotNull null
                    Launchable(
                        label = resolve.loadLabel(packageManager).toString().ifBlank { appPackage },
                        packageName = appPackage,
                        icon = resolve.loadIcon(packageManager),
                        isSystem = (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0,
                        canLaunch = true
                    )
                } catch (_: Exception) { null }
            }
            .sortedWith(compareBy<Launchable> { it.label.lowercase(Locale.getDefault()) }.thenBy { it.packageName })
            .toList()
    }

    fun openBrowser(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val activities = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        if (activities.isNotEmpty()) startActivity(intent)
        else Toast.makeText(this, "Браузер не найден", Toast.LENGTH_SHORT).show()
    }
}

private enum class Screen { Home, Search, Categories, AppLibrary, CategoryContents, Settings, VersionHistory, GestureSettings, ControlCenter, Notifications, AI }

private data class SearchEngine(val name: String, val template: String)

private val searchEngines = listOf(
    SearchEngine("Google", "https://www.google.com/search?q=%s"),
    SearchEngine("Яндекс", "https://yandex.ru/search/?text=%s"),
    SearchEngine("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    SearchEngine("Bing", "https://www.bing.com/search?q=%s")
)

@Composable
private fun YoLauncherTheme(activity: LauncherActivity) {
    var screen by remember { mutableStateOf(Screen.Home) }
    val installedVersionCode = remember { UpdateRepository.currentVersionCode(activity) }
    var showWhatsNew by remember {
        mutableStateOf(
            installedVersionCode > activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                .getInt("whats_new_seen_version", 0)
        )
    }
    var accentArgb by remember { mutableIntStateOf(
        activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
            .getInt("accent", 0xFFA855F7.toInt())
    ) }
    var columns by remember { mutableIntStateOf(
        activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
            .getInt("columns", 2).coerceIn(1, 5)
    ) }
    var homeColumns by remember { mutableIntStateOf(
        activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
            .getInt("home_columns", 2).coerceIn(1, 5)
    ) }
    var backgroundStyle by remember { mutableIntStateOf(
        activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
            .getInt("background_style", 0).coerceIn(0, 2)
    ) }
    var interfaceScale by remember {
        mutableFloatStateOf(
            activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                .getFloat("interface_scale", 1f).coerceIn(0.85f, 1.15f)
        )
    }
    var wallpaperUri by remember {
        mutableStateOf(activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
            .getString("wallpaper_uri", null))
    }
    var animationsEnabled by remember {
        mutableStateOf(activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
            .getBoolean("animations_enabled", true))
    }
    var appCatalogRevision by remember { mutableIntStateOf(0) }
    val apps = remember(appCatalogRevision, activity.appRefreshVersion) { activity.loadApps() }
    val manager = remember { CategoryManager(activity) }
    var categories by remember { mutableStateOf(manager.load(apps)) }
    var workspace by remember { mutableStateOf(WorkspaceManager.load(activity)) }
    var editMode by remember { mutableStateOf(false) }
    var selectedPage by remember { mutableIntStateOf(0) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var appLibraryReturnScreen by remember { mutableStateOf(Screen.Home) }

    fun openAppLibrary(from: Screen) {
        appLibraryReturnScreen = from
        screen = Screen.AppLibrary
    }

    fun persist(next: List<Category>) {
        categories = next
        manager.save(next)
    }

    fun persistWorkspace(next: WorkspaceConfig) {
        workspace = next.copy(pageCount = next.pageCount.coerceIn(1, 12))
        WorkspaceManager.save(activity, workspace)
    }

    BackHandler(enabled = screen != Screen.Home) {
        when (screen) {
            Screen.GestureSettings -> screen = Screen.Settings
            Screen.VersionHistory -> screen = Screen.Settings
            Screen.AI -> screen = Screen.Home
            Screen.CategoryContents -> {
                val category = categories.firstOrNull { it.id == selectedCategoryId }
                if (category?.parentId != null) selectedCategoryId = category.parentId
                else screen = Screen.Home
            }
            else -> screen = Screen.Home
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = YoInk,
            surface = YoPanel,
            primary = Color(accentArgb),
            onPrimary = YoInk,
            onBackground = YoWhite,
            onSurface = YoWhite
        )
    ) {
        val baseDensity = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(
                density = baseDensity.density * interfaceScale,
                fontScale = baseDensity.fontScale * interfaceScale
            )
        ) {
        val systemBackground = when (backgroundStyle) {
            1 -> Color(0xFF100D0C)
            2 -> Color(0xFF080D16)
            else -> YoInk
        }
        Box(Modifier.fillMaxSize().background(systemBackground)) {
            val selectedWallpaper = wallpaperUri
            if (!selectedWallpaper.isNullOrBlank()) {
                AndroidView(
                    factory = { context ->
                        ImageView(context).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            setImageURI(Uri.parse(selectedWallpaper))
                        }
                    },
                    update = { it.setImageURI(Uri.parse(selectedWallpaper)) },
                    modifier = Modifier.fillMaxSize()
                )
                Box(Modifier.fillMaxSize().background(YoInk.copy(alpha = 0.58f)))
            }
            TechnicalBackground(Color(accentArgb), backgroundStyle, animationsEnabled)
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    when (screen) {
                        Screen.Home -> HomeCategories(
                            activity, apps, categories, homeColumns, selectedPage, editMode,
                            accent = Color(accentArgb),
                            widgetIds = activity.widgetIds,
                            animationsEnabled = animationsEnabled,
                            onAddWidget = { activity.openWidgetPicker() },
                            onRemoveWidget = { activity.removeWidget(it) },
                            workspace = workspace,
                            onWorkspace = { persistWorkspace(it) },
                            onGesture = { gesture ->
                                when (workspace.gestures[gesture] ?: "none") {
                                    "apps" -> openAppLibrary(Screen.Home)
                                    "control" -> screen = Screen.ControlCenter
                                    "next_page" -> selectedPage = (selectedPage + 1).coerceAtMost(maxOf(workspace.pageCount - 1, categories.maxOfOrNull { it.page } ?: 0))
                                    "previous_page" -> selectedPage = (selectedPage - 1).coerceAtLeast(0)
                                    "edit" -> editMode = !editMode
                                }
                            },
                            onPage = { selectedPage = it.coerceAtLeast(0) },
                            onEdit = { editMode = it },
                            onCategories = { persist(it) },
                            onAddPage = {
                                val nextPage = maxOf(workspace.pageCount, (categories.maxOfOrNull { it.page } ?: 0) + 1)
                                persistWorkspace(workspace.copy(pageCount = (nextPage + 1).coerceAtMost(12)))
                                selectedPage = nextPage.coerceAtMost(11)
                            },
                            onRemovePage = {
                                if (selectedPage > 0) {
                                    val removedPage = selectedPage
                                    persist(categories.map { category ->
                                        when {
                                            category.page == removedPage -> category.copy(page = removedPage - 1)
                                            category.page > removedPage -> category.copy(page = category.page - 1)
                                            else -> category
                                        }
                                    })
                                    persistWorkspace(workspace.copy(pageCount = (workspace.pageCount - 1).coerceAtLeast(1)))
                                    selectedPage = removedPage - 1
                                }
                            },
                            onCategoriesScreen = { screen = Screen.Categories },
                            onSettings = { screen = Screen.Settings },
                            onControlCenter = { screen = Screen.ControlCenter },
                            onOpenAppLibrary = { openAppLibrary(Screen.Home) },
                            onOpenCategory = {
                                selectedCategoryId = it
                                screen = Screen.CategoryContents
                            }
                        )
                        Screen.Search -> SearchScreen(activity, apps)
                        Screen.AI -> YoAiScreen(activity, apps, Color(accentArgb), { screen = Screen.Home }, { screen = Screen.Settings }, { screen = Screen.AppLibrary })
                        Screen.VersionHistory -> VersionHistoryScreen(
                            activity = activity,
                            accent = Color(accentArgb),
                            onBack = { screen = Screen.Settings }
                        )
                        Screen.GestureSettings -> GestureSettingsScreen(
                            config = workspace,
                            onBack = { screen = Screen.Settings },
                            onChange = { persistWorkspace(workspace.copy(gestures = it)) }
                        )
                        Screen.ControlCenter -> ControlCenterScreen(
                            activity = activity,
                            onBack = { screen = Screen.Home },
                            onOpenApps = { openAppLibrary(Screen.ControlCenter) },
                            onOpenSettings = { screen = Screen.Settings },
                            onOpenNotifications = { screen = Screen.Notifications }
                        )
                        Screen.Notifications -> NotificationFeedScreen(
                            activity = activity,
                            onBack = { screen = Screen.ControlCenter }
                        )
                        Screen.Categories -> CategorySettings(
                            apps, categories, manager,
                            onBack = { screen = Screen.Home },
                            onCategories = { persist(it) },
                            onOpenSearch = { screen = Screen.Search },
                            onOpenAppLibrary = { openAppLibrary(Screen.Categories) }
                        )
                        Screen.AppLibrary -> AppLibraryScreen(
                            activity = activity,
                            apps = apps,
                            categories = categories,
                            columns = columns,
                            onBack = { screen = appLibraryReturnScreen },
                            onCategories = { persist(it) },
                            onRefresh = { appCatalogRevision++ },
                            onLaunch = { activity.launchApp(it) },
                            onAppInfo = { packageName ->
                                runCatching {
                                    activity.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:$packageName")))
                                }.onFailure {
                                    Toast.makeText(activity, "Не удалось открыть сведения о приложении", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        Screen.CategoryContents -> {
                            val category = categories.firstOrNull { it.id == selectedCategoryId }
                            if (category != null) {
                                CategoryContents(
                                    category = category,
                                    categories = categories,
                                    apps = apps,
                                    activity = activity,
                                    onOpenCategory = { selectedCategoryId = it },
                                    onCategories = { persist(it) },
                                    onBack = {
                                        val parentId = category.parentId
                                        if (parentId != null) selectedCategoryId = parentId
                                        else screen = Screen.Home
                                    }
                                )
                            } else {
                                screen = Screen.Home
                            }
                        }
                        Screen.Settings -> SettingsScreen(
                            activity,
                            accent = Color(accentArgb),
                            columns = columns,
                            homeColumns = homeColumns,
                            backgroundStyle = backgroundStyle,
                            interfaceScale = interfaceScale,
                            wallpaperUri = wallpaperUri,
                            animationsEnabled = animationsEnabled,
                            categories = categories,
                            manager = manager,
                            widgetIds = activity.widgetIds,
                            onAddWidget = { activity.openWidgetPicker() },
                            onRemoveWidget = { activity.removeWidget(it) },
                            onGestures = { screen = Screen.GestureSettings },
                            onVersionHistory = { screen = Screen.VersionHistory },
                            onAccent = {
                                accentArgb = it
                                activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                                    .edit().putInt("accent", it).apply()
                            },
                            onColumns = {
                                columns = it
                                activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                                    .edit().putInt("columns", it).apply()
                            },
                            onHomeColumns = {
                                homeColumns = it
                                activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                                    .edit().putInt("home_columns", it).apply()
                            },
                            onBackgroundStyle = {
                                backgroundStyle = it.coerceIn(0, 2)
                                activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                                    .edit().putInt("background_style", backgroundStyle).apply()
                            },
                            onInterfaceScale = {
                                interfaceScale = it.coerceIn(0.85f, 1.15f)
                                activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                                    .edit().putFloat("interface_scale", interfaceScale).apply()
                            },
                            onWallpaper = {
                                wallpaperUri = it
                                activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                                    .edit().apply {
                                        if (it == null) remove("wallpaper_uri") else putString("wallpaper_uri", it)
                                    }.apply()
                            },
                            onAnimationsEnabled = {
                                animationsEnabled = it
                                activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                                    .edit().putBoolean("animations_enabled", it).apply()
                            },
                            onCategories = { persist(it) },
                            onBackupRestored = {
                                val prefs = activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                                accentArgb = prefs.getInt("accent", 0xFFA855F7.toInt())
                                columns = prefs.getInt("columns", 2).coerceIn(1, 5)
                                homeColumns = prefs.getInt("home_columns", 2).coerceIn(1, 5)
                                backgroundStyle = prefs.getInt("background_style", 0).coerceIn(0, 2)
                                interfaceScale = prefs.getFloat("interface_scale", 1f).coerceIn(0.85f, 1.15f)
                                animationsEnabled = prefs.getBoolean("animations_enabled", true)
                                val restoredWallpaper = prefs.getString("wallpaper_uri", null)
                                wallpaperUri = restoredWallpaper?.takeIf { uri ->
                                    runCatching { activity.contentResolver.openInputStream(Uri.parse(uri))?.close(); true }.getOrDefault(false)
                                }
                                if (restoredWallpaper != null && wallpaperUri == null) {
                                    prefs.edit().remove("wallpaper_uri").apply()
                                }
                                screen = Screen.Home
                            },
                            onBack = { screen = Screen.Home }
                        )
                    }
                }
                if (screen == Screen.Home) {
                    Row(modifier = Modifier.align(Alignment.End).padding(end = 20.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FloatingActionButton(onClick = { screen = Screen.AI }, containerColor = Color(0xFF9B83D5), contentColor = YoInk, shape = CircleShape) { Icon(Icons.Default.AutoAwesome, contentDescription = "YO! AI") }
                        FloatingActionButton(onClick = { screen = Screen.AppLibrary }, containerColor = YoGold, contentColor = YoInk, shape = CircleShape) { Icon(Icons.Default.Search, contentDescription = "Поиск") }
                    }
                }
            }
            if (showWhatsNew) {
                AlertDialog(
                    onDismissRequest = {
                        showWhatsNew = false
                        activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                            .edit().putInt("whats_new_seen_version", installedVersionCode).apply()
                    },
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("YO! OS обновилась", color = Color(0xFF9B83D5), fontWeight = FontWeight.Bold)
                            Text("Версия " + UpdateRepository.currentVersionName(activity), color = YoWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    text = {
                        Column(
                            Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Text("Что нового", color = YoGold, fontWeight = FontWeight.SemiBold)
                            Text(UpdateRepository.localReleaseNotes(installedVersionCode), color = YoWhite, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showWhatsNew = false
                            activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
                                .edit().putInt("whats_new_seen_version", installedVersionCode).apply()
                        }) { Text("Понятно", color = Color(0xFF9B83D5)) }
                    }
                )
            }
        }
        }
    }
}

@Composable
private fun TechnicalBackground(accent: Color, style: Int, animationsEnabled: Boolean) {
    val transition = rememberInfiniteTransition(label = "spark-field")
    val drift by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "spark-drift"
    )
    val visualDrift = if (animationsEnabled) drift else 0f
    val gridColor = when (style) {
        1 -> Color(0xFF493024)
        2 -> Color(0xFF203A59)
        else -> Color(0xFF342A22)
    }
    val sparkColor = when (style) {
        1 -> Color(0xFFFF9B61)
        2 -> Color(0xFF70B9FF)
        else -> YoOrange
    }
    val coreColor = when (style) {
        1 -> Color(0xFFFFB477)
        2 -> Color(0xFF8ACBFF)
        else -> YoGold
    }
    Canvas(Modifier.fillMaxSize()) {
        val step = 52f
        var x = 0f
        while (x < size.width) {
            drawLine(gridColor.copy(alpha = 0.38f), Offset(x, 0f), Offset(x, size.height), 0.5f)
            x += step
        }
        for (i in 0 until 34) {
            val seedX = ((i * 73) % 997) / 997f
            val seedY = ((i * 137) % 991) / 991f
            val y = (seedY + visualDrift * (0.12f + (i % 4) * 0.035f)) % 1f
            val pulse = 0.35f + 0.65f * kotlin.math.abs(kotlin.math.sin((visualDrift * 6.283f) + i))
            val radius = if (i % 7 == 0) 2.2f else 0.9f + (i % 3) * 0.35f
            drawCircle(
                color = if (i % 5 == 0) coreColor.copy(alpha = 0.72f * pulse) else sparkColor.copy(alpha = 0.48f * pulse),
                radius = radius,
                center = Offset(seedX * size.width, y * size.height)
            )
            if (i % 7 == 0) {
                val center = Offset(seedX * size.width, y * size.height)
                drawLine(coreColor.copy(alpha = 0.24f * pulse), Offset(center.x - 5f, center.y), Offset(center.x + 5f, center.y), 0.8f)
                drawLine(coreColor.copy(alpha = 0.24f * pulse), Offset(center.x, center.y - 5f), Offset(center.x, center.y + 5f), 0.8f)
            }
        }
        drawLine(accent.copy(alpha = 0.75f), Offset(0f, 0f), Offset(46f, 0f), 2f)
        drawLine(sparkColor.copy(alpha = 0.7f), Offset(size.width - 46f, size.height), Offset(size.width, size.height), 2f)
    }
}

@Composable
private fun HomeCategories(
    activity: LauncherActivity,
    apps: List<Launchable>,
    categories: List<Category>,
    columns: Int,
    selectedPage: Int,
    editMode: Boolean,
    accent: Color,
    widgetIds: List<Int>,
    animationsEnabled: Boolean,
    onAddWidget: () -> Unit,
    onRemoveWidget: (Int) -> Unit,
    workspace: WorkspaceConfig,
    onWorkspace: (WorkspaceConfig) -> Unit,
    onGesture: (String) -> Unit,
    onPage: (Int) -> Unit,
    onEdit: (Boolean) -> Unit,
    onCategories: (List<Category>) -> Unit,
    onAddPage: () -> Unit,
    onRemovePage: () -> Unit,
    onCategoriesScreen: () -> Unit,
    onSettings: () -> Unit,
    onControlCenter: () -> Unit,
    onOpenAppLibrary: () -> Unit,
    onOpenCategory: (String) -> Unit
) {
    val rootVisible = categories.filter {
        !it.hidden && it.parentId == null
    }.sortedWith(compareByDescending<Category> { it.pinned }.thenBy { it.order })
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val batteryFilter = remember { android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED) }
    var batteryIntent by remember {
        mutableStateOf(activity.registerReceiver(null, batteryFilter))
    }

    LaunchedEffect(Unit) {
        while (true) {
            now.longValue = System.currentTimeMillis()
            batteryIntent = activity.registerReceiver(null, batteryFilter)
            kotlinx.coroutines.delay(30_000)
        }
    }

    val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now.longValue))
    val date = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(now.longValue))

    val batteryLevel = batteryIntent?.let { intent ->
        val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
        if (level >= 0 && scale > 0) level * 100 / scale else -1
    } ?: -1

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().height(76.dp)
                .background(Color(0xE8151821), RoundedCornerShape(15.dp))
                .border(1.dp, YoGold.copy(alpha = 0.34f), RoundedCornerShape(15.dp))
                .padding(start = 13.dp, end = 5.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(time, color = YoWhite, fontWeight = FontWeight.Light, fontSize = 34.sp, letterSpacing = (-1.5).sp)
                Text(date.uppercase(Locale.getDefault()), color = YoMuted, fontSize = 8.sp, letterSpacing = 0.8.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.BatteryStd, null, tint = if (batteryLevel in 0..15) YoOrange else YoGold, modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(if (batteryLevel >= 0) "$batteryLevel%" else "—", color = YoMuted, fontSize = 8.sp)
                    Text("  •  YO! SYSTEM", color = YoGold.copy(alpha = 0.8f), fontSize = 7.sp, letterSpacing = 0.8.sp)
                }
            }
            Box(Modifier.width(1.dp).height(48.dp).background(YoBorder))
            WeatherModule(activity, compact = true)
            IconButton(onClick = onSettings, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Settings, "Настройки", tint = YoGold, modifier = Modifier.size(17.dp))
            }
        }
        val coreTransition = rememberInfiniteTransition(label = "energy-core")
        val corePulse by coreTransition.animateFloat(
            initialValue = 0.82f, targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "core-pulse"
        )
        val visibleCorePulse = if (animationsEnabled) corePulse else 1f
        Row(
            Modifier.fillMaxWidth().height(66.dp)
                .background(Color(0xFF141217).copy(alpha = 0.96f), RoundedCornerShape(13.dp))
                .border(1.dp, YoGold.copy(alpha = 0.38f), RoundedCornerShape(13.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(Modifier.size(52.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * 0.36f
                drawCircle(YoOrange.copy(alpha = 0.08f), radius = radius * 1.8f * visibleCorePulse, center = c)
                drawCircle(YoGold.copy(alpha = 0.22f), radius = radius * 1.35f, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f))
                drawCircle(YoOrange.copy(alpha = 0.55f), radius = radius, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4f))
                drawCircle(YoGold.copy(alpha = 0.95f), radius = radius * 0.36f * visibleCorePulse, center = c)
                drawCircle(Color.White.copy(alpha = 0.72f), radius = radius * 0.12f, center = Offset(c.x - 3f, c.y - 4f))
                for (i in 0 until 8) {
                    val angle = i * 0.785398f
                    val inner = radius * 1.08f
                    val outer = radius * (1.20f + if (i % 2 == 0) 0.12f else 0f)
                    drawLine(YoGold.copy(alpha = 0.65f), Offset(c.x + kotlin.math.cos(angle) * inner, c.y + kotlin.math.sin(angle) * inner), Offset(c.x + kotlin.math.cos(angle) * outer, c.y + kotlin.math.sin(angle) * outer), 1.2f)
                }
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text("ENERGY CORE", color = YoGold, fontSize = 8.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text("Ядро Искры", color = YoWhite, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("СИСТЕМА АКТИВНА  •  ЭНЕРГИЯ СТАБИЛЬНА", color = YoMuted, fontSize = 6.sp, letterSpacing = 0.35.sp)
            }
            Text("✦", color = YoGold.copy(alpha = 0.85f), fontSize = 22.sp)
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HudQuickAction("ПРИЛОЖЕНИЯ", Icons.Default.Apps, Modifier.weight(1f), onOpenAppLibrary)
            HudQuickAction("МОДУЛИ", Icons.Default.Category, Modifier.weight(1f), onCategoriesScreen)
            HudQuickAction("ЦЕНТР", Icons.Default.Tune, Modifier.weight(1f), onControlCenter)
            HudQuickAction("НАСТРОЙКИ", Icons.Default.Settings, Modifier.weight(1f), onSettings)
        }
        Spacer(Modifier.height(5.dp))
        widgetIds.forEach { id ->
            val widgetView = remember(id) { activity.createWidgetView(id) }
            if (widgetView != null) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        .background(Color(0xFF10131A), RoundedCornerShape(10.dp))
                        .border(1.dp, YoBorder, RoundedCornerShape(10.dp))
                ) {
                    AndroidView(
                        factory = { widgetView },
                        update = { view ->
                            val provider = AppWidgetManager.getInstance(activity).getAppWidgetInfo(id)
                            if (provider != null) {
                                (view as? android.appwidget.AppWidgetHostView)?.setAppWidget(id, provider)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp)
                    )
                    if (editMode) {
                        TextButton(
                            onClick = { onRemoveWidget(id) },
                            modifier = Modifier.align(Alignment.End)
                        ) { Text("УДАЛИТЬ ВИДЖЕТ", color = YoOrange, fontSize = 8.sp) }
                    }
                }
            }
        }
        TextButton(
            onClick = onAddWidget,
            modifier = Modifier.align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Icon(Icons.Default.Add, null, tint = YoGold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Добавить виджет", color = YoGold, fontSize = 10.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("SYSTEM MODULES", color = YoGold, fontSize = 9.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("MODULES", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.sp)
            TextButton(onClick = { onEdit(!editMode) }, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)) {
                Text(if (editMode) "ГОТОВО" else "ИЗМЕНИТЬ", color = if (editMode) YoOrange else YoGold, fontSize = 8.sp)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            WorkspaceDashboard(
                activity = activity,
                config = workspace,
                editMode = editMode,
                onConfig = onWorkspace
            )
            val gridColumns = columns.coerceIn(1, 5)
            val categoryRows = buildList<List<Category>> {
                val row = mutableListOf<Category>()
                var occupied = 0
                rootVisible.forEach { category ->
                    val span = category.size.coerceIn(1, gridColumns)
                    if (occupied + span > gridColumns) {
                        add(row.toList())
                        row.clear()
                        occupied = 0
                    }
                    row.add(category)
                    occupied += span
                    if (occupied == gridColumns) {
                        add(row.toList())
                        row.clear()
                        occupied = 0
                    }
                }
                if (row.isNotEmpty()) add(row.toList())
            }
            categoryRows.forEach { categoryRow ->
                val occupied = categoryRow.sumOf { it.size.coerceIn(1, gridColumns) }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    categoryRow.forEach { category ->
                        val categoryApps = apps.filter { it.packageName in category.appPackages }
                        val children = categories.filter { it.parentId == category.id && !it.hidden }
                            .sortedBy { it.order }
                        val span = category.size.coerceIn(1, gridColumns)
                        CategoryCard(
                            category, categoryApps, children,
                            editMode, accent, activity,
                            onOpenCategory = onOpenCategory,
                            onMove = { offset ->
                                val index = rootVisible.indexOfFirst { it.id == category.id }
                                val target = (index + offset).coerceIn(0, rootVisible.lastIndex)
                                if (index >= 0 && target != index) {
                                    val list = rootVisible.toMutableList()
                                    list.add(target, list.removeAt(index))
                                    val replacements = categories.toMutableList()
                                    list.forEachIndexed { order, item ->
                                        val original = replacements.indexOfFirst { it.id == item.id }
                                        if (original >= 0) replacements[original] = item.copy(order = order, page = 0)
                                    }
                                    onCategories(replacements)
                                }
                            },
                            onResize = { size ->
                                onCategories(categories.map {
                                    if (it.id == category.id) it.copy(size = (it.size + size).coerceIn(1, 3), page = 0)
                                    else it.copy(page = 0)
                                })
                            },
                            onPageMove = { _ -> onCategories(categories.map { it.copy(page = 0) }) },
                            modifier = Modifier.weight(span.toFloat())
                        )
                    }
                    if (occupied < gridColumns) Spacer(Modifier.weight((gridColumns - occupied).toFloat()))
                }
            }
        }
    }
}


@Composable
private fun WorkspaceDashboard(
    activity: LauncherActivity,
    config: WorkspaceConfig,
    editMode: Boolean,
    onConfig: (WorkspaceConfig) -> Unit
) {
    val modules = config.moduleOrder.filter { it in config.enabledModules && it in WorkspaceManager.moduleLabels.keys } +
        config.enabledModules.filter { it in WorkspaceManager.moduleLabels.keys && it !in config.moduleOrder }
    Column(
        Modifier.fillMaxWidth()
            .background(Color(0xB8151821), RoundedCornerShape(15.dp))
            .border(1.dp, YoGold.copy(alpha = 0.28f), RoundedCornerShape(15.dp))
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PERSONAL MODULES", color = YoGold, fontSize = 8.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                Text(if (editMode) "Включай и отключай блоки" else "Информационная панель", color = YoMuted, fontSize = 9.sp)
            }
            if (editMode) TextButton(onClick = { onConfig(config.copy(enabledModules = WorkspaceManager.defaultModules)) }) {
                Text("СБРОС", color = YoOrange, fontSize = 8.sp)
            }
        }
        if (editMode) {
            WorkspaceManager.moduleLabels.forEach { (key, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = YoWhite, fontSize = 10.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        val order = (config.moduleOrder + WorkspaceManager.moduleLabels.keys.filterNot { it in config.moduleOrder }).toMutableList()
                        val index = order.indexOf(key)
                        if (index > 0) {
                            java.util.Collections.swap(order, index, index - 1)
                            onConfig(config.copy(moduleOrder = order))
                        }
                    }) { Icon(Icons.Default.ArrowUpward, "Выше", tint = YoGold) }
                    IconButton(onClick = {
                        val order = (config.moduleOrder + WorkspaceManager.moduleLabels.keys.filterNot { it in config.moduleOrder }).toMutableList()
                        val index = order.indexOf(key)
                        if (index >= 0 && index < order.lastIndex) {
                            java.util.Collections.swap(order, index, index + 1)
                            onConfig(config.copy(moduleOrder = order))
                        }
                    }) { Icon(Icons.Default.ArrowDownward, "Ниже", tint = YoGold) }
                    TextButton(onClick = {
                        val sizes = config.moduleSizes.toMutableMap()
                        sizes[key] = if ((sizes[key] ?: 1) == 1) 2 else 1
                        onConfig(config.copy(moduleSizes = sizes))
                    }, contentPadding = PaddingValues(horizontal = 3.dp)) {
                        Text(if ((config.moduleSizes[key] ?: 1) == 1) "1×1" else "2×1", color = YoOrange, fontSize = 8.sp)
                    }
                    Switch(
                        checked = key in config.enabledModules,
                        onCheckedChange = { enabled ->
                            val next = config.enabledModules.toMutableSet()
                            if (enabled) next += key else next -= key
                            onConfig(config.copy(enabledModules = next))
                        }
                    )
                }
            }
        } else if (modules.isEmpty()) {
            Text("Нет активных модулей. Удерживай свободное место и включи нужные блоки.", color = YoMuted, fontSize = 9.sp)
        } else {
            var moduleIndex = 0
            while (moduleIndex < modules.size) {
                val key = modules[moduleIndex]
                if ((config.moduleSizes[key] ?: 1) == 2) {
                    WorkspaceModuleCard(activity, key, Modifier.fillMaxWidth())
                    moduleIndex++
                } else {
                    val nextKey = modules.getOrNull(moduleIndex + 1)
                        ?.takeIf { (config.moduleSizes[it] ?: 1) == 1 }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        WorkspaceModuleCard(activity, key, Modifier.weight(1f))
                        if (nextKey != null) WorkspaceModuleCard(activity, nextKey, Modifier.weight(1f))
                        else Spacer(Modifier.weight(1f))
                    }
                    moduleIndex += if (nextKey == null) 1 else 2
                }
            }
        }
    }
}

@Composable
private fun WorkspaceModuleCard(
    activity: LauncherActivity,
    key: String,
    modifier: Modifier = Modifier
) {
    val cardModifier = modifier
        .heightIn(min = 74.dp)
        .background(Color(0xFF10131A), RoundedCornerShape(11.dp))
        .border(1.dp, YoBorder, RoundedCornerShape(11.dp))
        .padding(8.dp)
    when (key) {
        "weather" -> Column(cardModifier) {
            Text("ПОГОДА", color = YoGold, fontSize = 8.sp, letterSpacing = 1.sp)
            WeatherModule(activity, compact = true)
        }
        "torch" -> {
            val cameraManager = remember { activity.getSystemService(android.hardware.camera2.CameraManager::class.java) }
            val torchCameraId = remember(cameraManager) {
                cameraManager.cameraIdList.firstOrNull { id ->
                    runCatching {
                        val characteristics = cameraManager.getCameraCharacteristics(id)
                        characteristics.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                            characteristics.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) ==
                            android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK
                    }.getOrDefault(false)
                } ?: cameraManager.cameraIdList.firstOrNull()
            }
            var torchEnabled by remember { mutableStateOf(false) }
            Column(cardModifier, verticalArrangement = Arrangement.Center) {
                Text("ФОНАРИК", color = YoGold, fontSize = 8.sp, letterSpacing = 1.sp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        null,
                        tint = if (torchEnabled) YoGold else YoMuted,
                        modifier = Modifier.size(27.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (torchEnabled) "ВКЛЮЧЁН" else "ВЫКЛЮЧЕН", color = YoWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(if (torchCameraId == null) "Нет вспышки" else "БЫСТРОЕ УПРАВЛЕНИЕ", color = YoMuted, fontSize = 7.sp)
                    }
                    Switch(
                        checked = torchEnabled,
                        enabled = torchCameraId != null,
                        onCheckedChange = { enabled ->
                            val id = torchCameraId ?: return@Switch
                            if (androidx.core.content.ContextCompat.checkSelfPermission(
                                    activity, android.Manifest.permission.CAMERA
                                ) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                activity.requestPermissions(arrayOf(android.Manifest.permission.CAMERA), 302)
                            } else {
                                runCatching { cameraManager.setTorchMode(id, enabled) }
                                    .onSuccess { torchEnabled = enabled }
                                    .onFailure {
                                        Toast.makeText(activity, "Не удалось переключить фонарик", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        }
                    )
                }
            }
        }
        "battery" -> {
            val filter = remember { android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED) }
            var battery by remember { mutableStateOf(activity.registerReceiver(null, filter)) }
            LaunchedEffect(Unit) {
                while (true) {
                    battery = activity.registerReceiver(null, filter)
                    kotlinx.coroutines.delay(30_000)
                }
            }
            val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
            Column(cardModifier, verticalArrangement = Arrangement.Center) {
                Text("БАТАРЕЯ", color = YoGold, fontSize = 8.sp, letterSpacing = 1.sp)
                Text(if (percent >= 0) "$percent%" else "НЕТ ДАННЫХ", color = YoWhite, fontSize = 22.sp, fontWeight = FontWeight.Light)
                Text(if ((battery?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1) == android.os.BatteryManager.BATTERY_STATUS_CHARGING) "ЗАРЯЖАЕТСЯ" else "ПИТАНИЕ", color = YoMuted, fontSize = 7.sp)
            }
        }
        "calendar" -> {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                activity, android.Manifest.permission.READ_CALENDAR
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val event = remember(granted) {
                if (!granted) null else runCatching {
                    val now = System.currentTimeMillis()
                    val end = now + 7L * 24L * 60L * 60L * 1000L
                    val uri = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon()
                        .appendPath(now.toString()).appendPath(end.toString()).build()
                    activity.contentResolver.query(
                        uri,
                        arrayOf(android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN),
                        null, null, android.provider.CalendarContract.Instances.BEGIN + " ASC"
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) to cursor.getLong(1) else null
                    }
                }.getOrNull()
            }
            Column(cardModifier, verticalArrangement = Arrangement.Center) {
                Text("КАЛЕНДАРЬ", color = YoGold, fontSize = 8.sp, letterSpacing = 1.sp)
                if (event != null) {
                    Text(event.first ?: "Событие", color = YoWhite, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(SimpleDateFormat("dd.MM  HH:mm", Locale.getDefault()).format(Date(event.second)), color = YoMuted, fontSize = 8.sp)
                } else {
                    Text(if (granted) "Нет ближайших событий" else "Нужен доступ к календарю", color = YoMuted, fontSize = 9.sp)
                    TextButton(onClick = {
                        if (granted) {
                            runCatching { activity.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)) }
                        } else activity.requestPermissions(arrayOf(android.Manifest.permission.READ_CALENDAR), 301)
                    }, contentPadding = PaddingValues(0.dp)) { Text(if (granted) "ОТКРЫТЬ" else "РАЗРЕШИТЬ", fontSize = 8.sp) }
                }
            }
        }
        "music" -> {
            var title by remember { mutableStateOf("Нет активного воспроизведения") }
            var artist by remember { mutableStateOf("") }
            var controller by remember { mutableStateOf<android.media.session.MediaController?>(null) }
            var playing by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                while (true) {
                    try {
                        val manager = activity.getSystemService(android.media.session.MediaSessionManager::class.java)
                        val sessions = manager.getActiveSessions(android.content.ComponentName(activity, YoNotificationListenerService::class.java))
                        controller = sessions.firstOrNull()
                        val metadata = controller?.metadata
                        title = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: "Нет активного воспроизведения"
                        artist = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
                        playing = controller?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
                    } catch (_: SecurityException) {
                        title = "Нужен доступ к уведомлениям"
                        artist = ""
                        controller = null
                    } catch (_: Exception) {
                        controller = null
                    }
                    kotlinx.coroutines.delay(2500)
                }
            }
            Column(cardModifier, verticalArrangement = Arrangement.Center) {
                Text("МУЗЫКА", color = YoGold, fontSize = 8.sp, letterSpacing = 1.sp)
                Text(title, color = YoWhite, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (artist.isNotBlank()) Text(artist, color = YoMuted, fontSize = 8.sp, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { controller?.transportControls?.skipToPrevious() }, enabled = controller != null, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.SkipPrevious, "Предыдущий трек", tint = YoGold)
                    }
                    IconButton(onClick = {
                        if (playing) controller?.transportControls?.pause() else controller?.transportControls?.play()
                    }, enabled = controller != null, modifier = Modifier.size(28.dp)) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Воспроизведение", tint = YoGold)
                    }
                    IconButton(onClick = { controller?.transportControls?.skipToNext() }, enabled = controller != null, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.SkipNext, "Следующий трек", tint = YoGold)
                    }
                }
            }
        }
        "usage" -> {
            val hasAccess = remember(activity.appRefreshVersion) {
                val ops = activity.getSystemService(android.app.AppOpsManager::class.java)
                ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(), activity.packageName) == android.app.AppOpsManager.MODE_ALLOWED
            }
            val usageText = remember(activity.appRefreshVersion, hasAccess) {
                if (!hasAccess) null else runCatching {
                    val manager = activity.getSystemService(android.app.usage.UsageStatsManager::class.java)
                    val now = System.currentTimeMillis()
                    manager.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_DAILY,
                        now - 24L * 60L * 60L * 1000L, now)
                        .sumOf { it.totalTimeInForeground }.coerceAtLeast(0L)
                }.getOrNull()
            }
            Column(cardModifier, verticalArrangement = Arrangement.Center) {
                Text("СТАТИСТИКА", color = YoGold, fontSize = 8.sp, letterSpacing = 1.sp)
                Text(
                    usageText?.let { String.format(Locale.getDefault(), "%d ч %02d мин", it / 3_600_000, (it / 60_000) % 60) }
                        ?: "Нужен специальный доступ",
                    color = YoWhite, fontSize = 12.sp
                )
                TextButton(onClick = {
                    activity.startActivity(Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (hasAccess) "ОБНОВИТЬ ДОСТУП" else "РАЗРЕШИТЬ", fontSize = 8.sp)
                }
            }
        }
    }
}

@Composable
private fun GestureSettingsScreen(
    config: WorkspaceConfig,
    onBack: () -> Unit,
    onChange: (Map<String, String>) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoGold) }
            Column {
                Text("YO! / INPUT SYSTEM", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.3.sp)
                Text("НАСТРОЙКА ЖЕСТОВ", color = YoGold, fontSize = 18.sp, fontWeight = FontWeight.Black)
            }
        }
        Text("Выбери действие для каждого жеста. Настройки сохраняются автоматически.", color = YoMuted, fontSize = 10.sp)
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(WorkspaceManager.gestureLabels.keys.toList()) { gesture ->
                val actions = WorkspaceManager.actionLabels.keys.toList()
                val current = config.gestures[gesture] ?: WorkspaceManager.defaultGestures.getValue(gesture)
                var expanded by remember(gesture) { mutableStateOf(false) }
                Column(Modifier.fillMaxWidth().background(Color(0xE8151821), RoundedCornerShape(12.dp))
                    .border(1.dp, YoBorder, RoundedCornerShape(12.dp)).padding(12.dp)) {
                    Text(WorkspaceManager.gestureLabels.getValue(gesture), color = YoWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    TextButton(onClick = { expanded = true }) {
                        Text(WorkspaceManager.actionLabels[current] ?: "Отключено", color = YoGold)
                        Icon(Icons.Default.ArrowDropDown, null, tint = YoGold)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        actions.forEach { action ->
                            DropdownMenuItem(
                                text = { Text(WorkspaceManager.actionLabels.getValue(action)) },
                                onClick = {
                                    onChange(config.gestures + (gesture to action))
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { onChange(WorkspaceManager.defaultGestures) }, modifier = Modifier.fillMaxWidth()) {
            Text("СБРОСИТЬ ЖЕСТЫ")
        }
    }
}

@Composable
private fun ControlCenterScreen(
    activity: LauncherActivity,
    onBack: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotifications: () -> Unit
) {
    val batteryFilter = remember { android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED) }
    var battery by remember { mutableStateOf(activity.registerReceiver(null, batteryFilter)) }
    LaunchedEffect(Unit) {
        while (true) {
            battery = activity.registerReceiver(null, batteryFilter)
            kotlinx.coroutines.delay(30_000)
        }
    }
    val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
    val percent = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
    val status = battery?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
        status == android.os.BatteryManager.BATTERY_STATUS_FULL
    val power = battery?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val powerSource = when (power) {
        android.os.BatteryManager.BATTERY_PLUGGED_AC -> "СЕТЕВОЙ АДАПТЕР"
        android.os.BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS -> "БЕСПРОВОДНАЯ ЗАРЯДКА"
        else -> if (charging) "ЗАРЯДКА" else "ОТ АККУМУЛЯТОРА"
    }

    fun openSystem(action: String) {
        try {
            activity.startActivity(Intent(action))
        } catch (_: Exception) {
            Toast.makeText(activity, "Этот раздел настроек недоступен", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoGold) }
            Column(Modifier.weight(1f)) {
                Text("YO! / SYSTEM", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.5.sp)
                Text("ЦЕНТР УПРАВЛЕНИЯ", color = YoGold, fontSize = 19.sp, fontWeight = FontWeight.Black)
            }
            Icon(Icons.Default.Tune, null, tint = YoGold, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.height(12.dp))
        var voiceEnabled by remember {
            mutableStateOf(activity.getSharedPreferences("yo_voice", Context.MODE_PRIVATE).getBoolean("enabled", false))
        }
        var voiceSetupMessage by remember { mutableStateOf("Для запуска нужен доступ к микрофону. Поверх других приложений разрешение больше не требуется.") }
        fun startVoiceIfPermitted() {
            val prefs = activity.getSharedPreferences("yo_voice", Context.MODE_PRIVATE)
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    activity, android.Manifest.permission.RECORD_AUDIO
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                voiceSetupMessage = "Разреши доступ к микрофону в системном окне."
                return
            }
            runCatching {
                prefs.edit().putBoolean("enabled", true).apply()
                androidx.core.content.ContextCompat.startForegroundService(
                    activity, Intent(activity, YoVoiceWakeService::class.java)
                )
                voiceEnabled = true
                voiceSetupMessage = "Сервис запускается. Проверь постоянное уведомление YO! VOICE."
            }.onFailure { error ->
                prefs.edit().putBoolean("enabled", false).apply()
                voiceEnabled = false
                voiceSetupMessage = "Не удалось запустить: ${error.message ?: "ошибка Android"}"
            }
        }
        val microphonePermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) startVoiceIfPermitted()
            else voiceSetupMessage = "Без разрешения микрофона YO! VOICE не сможет услышать команду."
        }
        Column(
            Modifier.fillMaxWidth().background(Color(0xE8151821), RoundedCornerShape(13.dp))
                .border(1.dp, if (voiceEnabled) YoGold.copy(alpha = 0.55f) else YoBorder, RoundedCornerShape(13.dp))
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("YO! VOICE", color = YoGold, fontSize = 9.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                    Text(if (voiceEnabled) "Сервис включён — скажи «Йоу»" else "Голосовой запуск и команды",
                        color = YoMuted, fontSize = 9.sp)
                }
                if (voiceEnabled) {
                    OutlinedButton(onClick = {
                        activity.stopService(Intent(activity, YoVoiceWakeService::class.java))
                        activity.getSharedPreferences("yo_voice", Context.MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
                        voiceEnabled = false
                        voiceSetupMessage = "YO! VOICE остановлен."
                    }) { Text("СТОП") }
                } else {
                    Button(onClick = {
                        if (androidx.core.content.ContextCompat.checkSelfPermission(
                                activity, android.Manifest.permission.RECORD_AUDIO
                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            startVoiceIfPermitted()
                        } else {
                            microphonePermission.launch(android.Manifest.permission.RECORD_AUDIO)
                        }
                    }) { Text("ЗАПУСТИТЬ") }
                }
            }
            Text(voiceSetupMessage, color = YoMuted, fontSize = 9.sp, modifier = Modifier.padding(top = 8.dp))
            Text("После запуска Android покажет постоянное уведомление и индикатор микрофона. Разрешение на показ поверх окон не нужно. Если сервис не запускается, проверь ограничения фоновой работы и энергосбережение Android.",
                color = YoMuted, fontSize = 8.sp, modifier = Modifier.padding(top = 5.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().background(Color(0xE8151821), RoundedCornerShape(15.dp))
                .border(1.dp, YoGold.copy(alpha = 0.4f), RoundedCornerShape(15.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(58.dp)) {
                CircularProgressIndicator(
                    progress = { if (percent >= 0) percent / 100f else 0f },
                    modifier = Modifier.fillMaxSize(),
                    color = if (percent in 0..15) YoOrange else YoGold,
                    trackColor = YoBorder,
                    strokeWidth = 4.dp
                )
                Icon(Icons.Default.BatteryStd, null, tint = YoWhite, modifier = Modifier.size(25.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("ЭНЕРГИЯ УСТРОЙСТВА", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.2.sp)
                Text(if (percent >= 0) "$percent%" else "НЕТ ДАННЫХ",
                    color = YoWhite, fontSize = 25.sp, fontWeight = FontWeight.Light)
                Text(powerSource, color = if (charging) YoGold else YoMuted, fontSize = 8.sp)
            }
            if (charging) Icon(Icons.Default.Bolt, null, tint = YoGold, modifier = Modifier.size(22.dp))
        }
        val audioManager = activity.getSystemService(android.media.AudioManager::class.java)
        var volume by remember { mutableFloatStateOf(audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat()) }
        var ringVolume by remember { mutableFloatStateOf(audioManager.getStreamVolume(android.media.AudioManager.STREAM_RING).toFloat()) }
        var alarmVolume by remember { mutableFloatStateOf(audioManager.getStreamVolume(android.media.AudioManager.STREAM_ALARM).toFloat()) }
        val maxVolume = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val maxRingVolume = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_RING).coerceAtLeast(1)
        val maxAlarmVolume = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM).coerceAtLeast(1)
        val canWriteBrightness = android.provider.Settings.System.canWrite(activity)
        var brightness by remember {
            mutableFloatStateOf(runCatching {
                android.provider.Settings.System.getInt(activity.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS).toFloat()
            }.getOrDefault(128f))
        }
        Column(Modifier.fillMaxWidth().background(Color(0xE8151821), RoundedCornerShape(13.dp))
            .border(1.dp, YoBorder, RoundedCornerShape(13.dp)).padding(horizontal = 13.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.VolumeUp, null, tint = YoGold, modifier = Modifier.size(16.dp))
                Text("ГРОМКОСТЬ", color = YoMuted, fontSize = 8.sp, modifier = Modifier.weight(1f))
                Text("${volume.toInt()}/$maxVolume", color = YoWhite, fontSize = 9.sp)
            }
            Slider(value = volume, onValueChange = {
                volume = it
                audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, it.toInt(), 0)
            }, valueRange = 0f..maxVolume.toFloat())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Notifications, null, tint = YoGold, modifier = Modifier.size(16.dp))
                Text("ЗВОНОК", color = YoMuted, fontSize = 8.sp, modifier = Modifier.weight(1f))
                Text("${ringVolume.toInt()}/$maxRingVolume", color = YoWhite, fontSize = 9.sp)
            }
            Slider(value = ringVolume, onValueChange = {
                ringVolume = it
                audioManager.setStreamVolume(android.media.AudioManager.STREAM_RING, it.toInt(), 0)
            }, valueRange = 0f..maxRingVolume.toFloat())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Alarm, null, tint = YoGold, modifier = Modifier.size(16.dp))
                Text("БУДИЛЬНИК", color = YoMuted, fontSize = 8.sp, modifier = Modifier.weight(1f))
                Text("${alarmVolume.toInt()}/$maxAlarmVolume", color = YoWhite, fontSize = 9.sp)
            }
            Slider(value = alarmVolume, onValueChange = {
                alarmVolume = it
                audioManager.setStreamVolume(android.media.AudioManager.STREAM_ALARM, it.toInt(), 0)
            }, valueRange = 0f..maxAlarmVolume.toFloat())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Brightness6, null, tint = YoGold, modifier = Modifier.size(16.dp))
                Text("ЯРКОСТЬ", color = YoMuted, fontSize = 8.sp, modifier = Modifier.weight(1f))
                if (canWriteBrightness) Text("${brightness.toInt() * 100 / 255}%", color = YoWhite, fontSize = 9.sp)
                else TextButton(onClick = {
                    runCatching {
                        activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:${activity.packageName}")))
                    }
                }, contentPadding = PaddingValues(0.dp)) { Text("РАЗРЕШИТЬ", fontSize = 8.sp) }
            }
            if (canWriteBrightness) Slider(value = brightness, onValueChange = {
                brightness = it
                runCatching { android.provider.Settings.System.putInt(activity.contentResolver,
                    android.provider.Settings.System.SCREEN_BRIGHTNESS, it.toInt()) }
            }, valueRange = 10f..255f)
        }
        Spacer(Modifier.height(16.dp))
        Text("БЫСТРЫЕ ПЕРЕХОДЫ", color = YoGold, fontSize = 9.sp, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(9.dp))
        val controls = listOf(
            Triple("Wi-Fi и сеть", "android.settings.WIFI_SETTINGS", Icons.Default.Wifi),
            Triple("Bluetooth", "android.settings.BLUETOOTH_SETTINGS", Icons.Default.Bluetooth),
            Triple("Экран", "android.settings.DISPLAY_SETTINGS", Icons.Default.DisplaySettings),
            Triple("Звук и вибрация", "android.settings.SOUND_SETTINGS", Icons.Default.VolumeUp),
            Triple("Батарея", "android.settings.BATTERY_SAVER_SETTINGS", Icons.Default.BatteryChargingFull),
            Triple("Приложения", "android.settings.APPLICATION_SETTINGS", Icons.Default.Apps),
            Triple("Уведомления", "YO_NOTIFICATIONS", Icons.Default.Notifications),
            Triple("Не беспокоить", "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS", Icons.Default.DoNotDisturbOn),
            Triple("Хранилище", "android.settings.INTERNAL_STORAGE_SETTINGS", Icons.Default.Storage),
            Triple("Экономия заряда", "android.settings.BATTERY_SAVER_SETTINGS", Icons.Default.BatterySaver)
        )
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            items(controls) { item ->
                Row(
                    Modifier.fillMaxWidth().height(78.dp)
                        .background(Color(0xE8151821), RoundedCornerShape(13.dp))
                        .border(1.dp, YoBorder, RoundedCornerShape(13.dp))
                        .clickable { if (item.second == "YO_NOTIFICATIONS") onOpenNotifications() else openSystem(item.second) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(item.third, null, tint = YoGold, modifier = Modifier.size(23.dp))
                    Spacer(Modifier.width(9.dp))
                    Text(item.first, color = YoWhite, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            OutlinedButton(onClick = onOpenApps, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Apps, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("ПРИЛОЖЕНИЯ")
            }
            Button(onClick = onOpenSettings, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Settings, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("СИСТЕМА")
            }
        }
    }
}

private data class YoNotification(
    val key: String, val packageName: String, val title: String, val text: String, val postedAt: Long
)

@Composable
private fun NotificationFeedScreen(activity: LauncherActivity, onBack: () -> Unit) {
    var notifications by remember { mutableStateOf(emptyList<YoNotification>()) }
    var hasAccess by remember { mutableStateOf(false) }
    val prefs = remember { activity.getSharedPreferences("yo_notifications", Context.MODE_PRIVATE) }
    LaunchedEffect(Unit) {
        while (true) {
            hasAccess = android.provider.Settings.Secure.getString(
                activity.contentResolver, "enabled_notification_listeners"
            )?.contains(activity.packageName) == true
            notifications = runCatching {
                val array = org.json.JSONArray(prefs.getString("items_json", "[]") ?: "[]")
                (0 until array.length()).mapNotNull { index ->
                    val item = array.optJSONObject(index) ?: return@mapNotNull null
                    YoNotification(item.optString("key"), item.optString("packageName"),
                        item.optString("title").ifBlank { item.optString("packageName") },
                        item.optString("text"), item.optLong("postedAt"))
                }.sortedByDescending { it.postedAt }
            }.getOrDefault(emptyList())
            kotlinx.coroutines.delay(1200)
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoGold) }
            Column(Modifier.weight(1f)) {
                Text("YO! / NOTIFICATION FEED", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.4.sp)
                Text("УВЕДОМЛЕНИЯ", color = YoGold, fontSize = 19.sp, fontWeight = FontWeight.Black)
            }
            Text("${notifications.size}", color = YoWhite, fontSize = 13.sp)
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().background(Color(0xE8151821), RoundedCornerShape(13.dp))
            .border(1.dp, YoGold.copy(alpha = 0.35f), RoundedCornerShape(13.dp)).padding(12.dp)) {
            Text(if (hasAccess) "ДОСТУП К УВЕДОМЛЕНИЯМ ВКЛЮЧЁН" else "ТРЕБУЕТСЯ ДОСТУП К УВЕДОМЛЕНИЯМ",
                color = if (hasAccess) YoGold else YoOrange, fontSize = 9.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
            Spacer(Modifier.height(5.dp))
            Text("Лента хранит локально только заголовок и краткий текст последних уведомлений. Доступ можно отозвать в настройках Android.",
                color = YoMuted, fontSize = 10.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    runCatching { activity.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
                        .onFailure { Toast.makeText(activity, "Не удалось открыть настройки доступа", Toast.LENGTH_SHORT).show() }
                }) { Text(if (hasAccess) "НАСТРОЙКИ ДОСТУПА" else "ВКЛЮЧИТЬ ДОСТУП") }
                OutlinedButton(onClick = {
                    prefs.edit().remove("items_json").apply()
                    notifications = emptyList()
                }, enabled = notifications.isNotEmpty()) { Text("ОЧИСТИТЬ") }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (!hasAccess) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("После предоставления доступа новые уведомления появятся здесь.", color = YoMuted,
                    fontSize = 11.sp, textAlign = TextAlign.Center)
            }
        } else if (notifications.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Новых уведомлений нет.", color = YoMuted, fontSize = 11.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                items(notifications, key = { it.key }) { item ->
                    Column(Modifier.fillMaxWidth().background(Color(0xE8151821), RoundedCornerShape(12.dp))
                        .border(1.dp, YoBorder, RoundedCornerShape(12.dp))
                        .clickable { activity.launchApp(item.packageName) }.padding(12.dp)) {
                        Text(item.title, color = YoWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (item.text.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(item.text, color = YoMuted, fontSize = 10.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(item.packageName + "  •  " +
                            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.postedAt)),
                            color = YoGold.copy(alpha = 0.75f), fontSize = 8.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun HudQuickAction(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier.height(39.dp)
            .background(Color(0xFF17151A), RoundedCornerShape(10.dp))
            .border(1.dp, YoGold.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = YoGold, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = YoWhite, fontSize = 7.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 0.35.sp, maxLines = 1)
    }
}

@Composable
private fun CategoryEmblem(key: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.background(
            androidx.compose.ui.graphics.Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.42f), color.copy(alpha = 0.12f), Color(0xFF111117)),
                radius = 90f
            ), RoundedCornerShape(11.dp)
        ).border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize().padding(3.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(color.copy(alpha = 0.17f), size.minDimension * 0.43f, center)
            drawCircle(color.copy(alpha = 0.48f), size.minDimension * 0.34f, center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
            drawLine(color.copy(alpha = 0.38f), Offset(center.x, 2f), Offset(center.x, size.height - 2f), 0.8f)
            drawLine(color.copy(alpha = 0.38f), Offset(2f, center.y), Offset(size.width - 2f, center.y), 0.8f)
        }
        Icon(categoryIcon(key), key, tint = color, modifier = Modifier.fillMaxSize(0.48f))
    }
}

@Composable
private fun CategoryCard(
    category: Category,
    apps: List<Launchable>,
    children: List<Category>,
    editMode: Boolean,
    accent: Color,
    activity: LauncherActivity,
    onOpenCategory: (String) -> Unit,
    onMove: (Int) -> Unit,
    onResize: (Int) -> Unit,
    onPageMove: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragOffset by remember(category.id) { mutableStateOf(Offset.Zero) }
    var dragDelta by remember(category.id) { mutableStateOf(Offset.Zero) }
    val categoryColor = Color(category.color)
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.fillMaxWidth()
            .height(when (category.size.coerceIn(1, 3)) { 1 -> 132.dp; 2 -> 158.dp; else -> 190.dp })
            .graphicsLayer {
                translationX = dragOffset.x
                translationY = dragOffset.y
                scaleX = if (dragOffset != Offset.Zero) 1.035f else 1f
                scaleY = if (dragOffset != Offset.Zero) 1.035f else 1f
            }
            .background(Color(0xFF111117).copy(alpha = 0.97f), shape)
            .border(1.dp, categoryColor.copy(alpha = if (editMode) 0.9f else 0.48f), shape)
            .pointerInput(category.id, editMode) {
                if (editMode) detectDragGesturesAfterLongPress(
                    onDragStart = { dragDelta = Offset.Zero; dragOffset = Offset.Zero },
                    onDrag = { change, amount ->
                        change.consume()
                        dragDelta += amount
                        dragOffset += amount
                    },
                    onDragEnd = {
                        if (kotlin.math.abs(dragDelta.x) + kotlin.math.abs(dragDelta.y) > 42f) {
                            onMove(
                                (if (kotlin.math.abs(dragDelta.x) > kotlin.math.abs(dragDelta.y)) dragDelta.x else dragDelta.y)
                                    .let { if (it > 0f) 1 else -1 } *
                                    (kotlin.math.max(1, (kotlin.math.max(kotlin.math.abs(dragDelta.x), kotlin.math.abs(dragDelta.y)) / (if (category.size > 1) 158f else 132f).dp.toPx()).toInt()))
                            )
                        }
                        dragOffset = Offset.Zero
                        dragDelta = Offset.Zero
                    },
                    onDragCancel = { dragOffset = Offset.Zero; dragDelta = Offset.Zero }
                )
            }
            .clickable(enabled = !editMode) { onOpenCategory(category.id) }
            .padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            CategoryEmblem(categoryVisualKey(category), categoryColor, Modifier.fillMaxSize())
        }
        Text(
            category.name.uppercase(Locale.getDefault()),
            color = YoWhite,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            letterSpacing = 0.8.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 2.dp),
            textAlign = TextAlign.Center
        )
        Text("${apps.size} ПРИЛОЖЕНИЙ  •  ${children.size} ПАПОК",
            color = YoMuted, fontSize = 7.sp, letterSpacing = 0.3.sp, maxLines = 1)
    }
}

@Composable
private fun AndroidAppIcon(app: Launchable, size: androidx.compose.ui.unit.Dp) {
    AndroidView(
        factory = { context ->
            android.widget.ImageView(context).apply {
                contentDescription = app.label
                setImageDrawable(app.icon)
            }
        },
        modifier = Modifier.size(size)
    )
}

@Composable
private fun SearchScreen(activity: LauncherActivity, apps: List<Launchable>) {
    val prefs = activity.getSharedPreferences("yo_search", Context.MODE_PRIVATE)
    var query by remember { mutableStateOf("") }
    var engineName by remember { mutableStateOf(prefs.getString("engine", "Google") ?: "Google") }
    val engine = searchEngines.firstOrNull { it.name == engineName } ?: searchEngines.first()
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps.take(12)
        else apps.filter { it.label.contains(query.trim(), ignoreCase = true) ||
            it.packageName.contains(query.trim(), ignoreCase = true) }.take(30)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text("YO! / SYSTEM INTERFACE", color = YoMuted, fontSize = 8.sp, letterSpacing = 2.sp)
        Spacer(Modifier.height(4.dp))
        Text("SEARCH", color = YoGold, fontWeight = FontWeight.Black, fontSize = 23.sp, letterSpacing = 2.4.sp)
        Text("ПОИСК ПРИЛОЖЕНИЙ И В СЕТИ", color = YoMuted, fontSize = 9.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF17151A), RoundedCornerShape(13.dp))
                .border(1.dp, YoGold.copy(alpha = 0.42f), RoundedCornerShape(13.dp))
                .padding(start = 13.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, "Поиск", tint = YoGold, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text("Введите название...", color = YoMuted, fontSize = 13.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    textStyle = LocalTextStyle.current.copy(color = YoWhite, fontSize = 13.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { query = "" }) {
                    Icon(Icons.Default.Close, "Очистить", tint = YoMuted)
                }
            }
            IconButton(onClick = {
                if (query.isNotBlank()) {
                    val url = engine.template.replace("%s", Uri.encode(query.trim()))
                    activity.openBrowser(url)
                }
            }) { Icon(Icons.Default.ArrowForward, "Искать в интернете", tint = YoOrange) }
        }
        Spacer(Modifier.height(15.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("SEARCH ENGINE", color = YoGold, fontSize = 8.sp, letterSpacing = 1.6.sp)
            Spacer(Modifier.weight(1f))
            Text("ВЫБРАТЬ СИСТЕМУ", color = YoMuted, fontSize = 8.sp)
        }
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            searchEngines.forEach {
                FilterChip(
                    selected = engineName == it.name,
                    onClick = {
                        engineName = it.name
                        prefs.edit().putString("engine", it.name).apply()
                    },
                    label = { Text(it.name, fontSize = 10.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = YoGold.copy(alpha = 0.16f),
                        selectedLabelColor = YoGold
                    )
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (query.isBlank()) "QUICK ACCESS" else "RESULTS", color = YoGold, fontSize = 9.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 1.7.sp)
            Spacer(Modifier.weight(1f))
            Text(if (query.isBlank()) "ИЗБРАННЫЕ ПРИЛОЖЕНИЯ" else "${filtered.size} НАЙДЕНО",
                color = YoMuted, fontSize = 8.sp)
        }
        Spacer(Modifier.height(9.dp))
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.SearchOff, null, tint = YoMuted, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Ничего не найдено", color = YoMuted, fontSize = 12.sp)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    Column(
                        Modifier.fillMaxWidth().height(82.dp)
                            .background(Color(0xFF141319), RoundedCornerShape(11.dp))
                            .border(1.dp, YoBorder.copy(alpha = 0.65f), RoundedCornerShape(11.dp))
                            .clickable { activity.launchApp(app.packageName) }.padding(7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        AndroidAppIcon(app, 34.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(app.label, color = YoWhite, fontSize = 8.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategorySettings(
            apps: List<Launchable>,
            categories: List<Category>,
            manager: CategoryManager,
            onBack: () -> Unit,
            onCategories: (List<Category>) -> Unit,
            onOpenSearch: () -> Unit,
            onOpenAppLibrary: () -> Unit
        ) {
            var dialogCategoryId by remember { mutableStateOf<String?>(null) }
            var createParentId by remember { mutableStateOf<String?>(null) }
            var showCreate by remember { mutableStateOf(false) }
            var expandedId by remember { mutableStateOf<String?>(null) }

            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoOrange) }
                        Column(Modifier.weight(1f)) {
                            Text("КАТЕГОРИИ", color = YoPurple, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                            Text("${categories.size} блоков", color = YoMuted, fontSize = 9.sp)
                        }
                        IconButton(onClick = { createParentId = null; showCreate = true }) {
                            Icon(Icons.Default.Add, "Создать категорию", tint = YoOrange)
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onOpenSearch() }) {
                            Icon(Icons.Default.Search, null)
                            Spacer(Modifier.width(7.dp))
                            Text("ОТКРЫТЬ ПОИСК")
                        }
                        Button(
                            onClick = onOpenAppLibrary,
                            colors = ButtonDefaults.buttonColors(containerColor = YoGold, contentColor = YoInk),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Apps, null)
                            Spacer(Modifier.width(8.dp))
                            Text("ВСЕ ПРИЛОЖЕНИЯ  •  ${apps.size}")
                        }
                        Text("Найди приложение по названию и назначь его одной или нескольким категориям.",
                            color = YoMuted, fontSize = 9.sp)
                    }
                }

                items(categories.sortedWith(compareBy<Category> { it.page }.thenBy { it.order }), key = { it.id }) { category ->
                    CategoryEditor(
                        category = category,
                        categories = categories,
                        apps = apps,
                        expanded = expandedId == category.id,
                        onExpand = { expandedId = if (expandedId == category.id) null else category.id },
                        onRename = { dialogCategoryId = category.id },
                        onSubcategory = { parentId -> createParentId = parentId; showCreate = true },
                        onDelete = {
                            val removedIds = mutableSetOf(category.id)
                            do {
                                val previousSize = removedIds.size
                                categories.filter { it.parentId in removedIds }.forEach { removedIds += it.id }
                            } while (removedIds.size != previousSize)
                            val next = categories.filterNot { it.id in removedIds }
                            onCategories(next)
                        },
                        onCategory = { updated ->
                            onCategories(categories.map { if (it.id == updated.id) updated else it })
                        }
                    )
                }
            }

            if (showCreate) {
                CategoryNameDialog(
                    title = if (createParentId == null) "Новая категория" else "Новая подкатегория",
                    initialName = "",
                    onDismiss = { showCreate = false },
                    onConfirm = { name ->
                        val id = "category-${UUID.randomUUID()}"
                        val maxOrder = categories.filter { it.parentId == createParentId }.maxOfOrNull { it.order } ?: -1
                        val newCategory = Category(
                            id = id,
                            name = name,
                            color = YoPurple.value.toInt(),
                            parentId = createParentId,
                            order = maxOrder + 1,
                            page = 0
                        )
                        onCategories(categories + newCategory)
                        showCreate = false
                    }
                )
            }

            if (dialogCategoryId != null) {
                val category = categories.firstOrNull { it.id == dialogCategoryId }
                if (category != null) {
                    CategoryNameDialog(
                        title = "Переименовать",
                        initialName = category.name,
                        onDismiss = { dialogCategoryId = null },
                        onConfirm = { name ->
                            onCategories(categories.map {
                                if (it.id == category.id) it.copy(name = name) else it
                            })
                            dialogCategoryId = null
                        }
                    )
                }
    }
}


@Composable
private fun CategoryEditor(
    category: Category,
    categories: List<Category>,
    apps: List<Launchable>,
    expanded: Boolean,
    onExpand: () -> Unit,
    onRename: () -> Unit,
    onSubcategory: (String) -> Unit,
    onDelete: () -> Unit,
    onCategory: (Category) -> Unit
) {
    val childCount = categories.count { it.parentId == category.id }
    val assignedCount = category.appPackages.size
    Column(
        Modifier.fillMaxWidth()
            .background(YoPanel, RoundedCornerShape(14.dp))
            .border(1.dp, Color(category.color).copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).background(Color(category.color).copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Folder, null, tint = Color(category.color))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(category.name, color = YoWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("$childCount подкатегорий  •  $assignedCount приложений", color = YoMuted, fontSize = 9.sp)
            }
            IconButton(onClick = onExpand) {
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    if (expanded) "Свернуть" else "Развернуть", tint = YoOrange)
            }
        }
        if (expanded) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onRename) { Text("ИМЯ", color = YoGold, fontSize = 9.sp) }
                TextButton(onClick = { onSubcategory(category.id) }) { Text("+ ПОДКАТЕГОРИЯ", color = YoGold, fontSize = 9.sp) }
                TextButton(onClick = onDelete) { Text("УДАЛИТЬ", color = Color(0xFFFF7777), fontSize = 9.sp) }
            }
            Text("ЦВЕТ СЕКТОРА", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.padding(vertical = 7.dp)) {
                listOf(0xFFA855F7, 0xFFFF851B, 0xFF22D3EE, 0xFFE879F9, 0xFF60A5FA, 0xFF34D399, 0xFFFACC15, 0xFFFB7185, 0xFF9CA3AF).forEach { raw ->
                    val swatch = Color(raw.toInt())
                    Box(Modifier.size(25.dp).background(swatch, CircleShape)
                        .border(if (category.color == raw.toInt()) 3.dp else 1.dp, YoWhite.copy(alpha = 0.8f), CircleShape)
                        .clickable { onCategory(category.copy(color = raw.toInt())) })
                }
            }
            Text("ЭМБЛЕМА", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.padding(vertical = 7.dp)) {
                listOf("folder", "bank", "chat", "music", "cart", "search", "work", "games", "tools", "favorite").forEach { key ->
                    Box(Modifier.size(34.dp).background(
                        if (category.iconKey == key) Color(category.color).copy(alpha = 0.28f) else YoInk,
                        RoundedCornerShape(8.dp)
                    ).border(1.dp, if (category.iconKey == key) Color(category.color) else YoBorder, RoundedCornerShape(8.dp))
                        .clickable { onCategory(category.copy(iconKey = key)) }, contentAlignment = Alignment.Center) {
                        Icon(categoryIcon(key), key, tint = if (category.iconKey == key) Color(category.color) else YoMuted,
                            modifier = Modifier.size(19.dp))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("РАЗМЕР КАРТОЧКИ", color = YoMuted, fontSize = 8.sp, modifier = Modifier.weight(1f))
                (1..3).forEach { size ->
                    FilterChip(selected = category.size == size, onClick = { onCategory(category.copy(size = size)) },
                        label = { Text("$size") }, modifier = Modifier.padding(start = 4.dp))
                }
            }
            if (category.parentId == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ЗАКРЕПИТЬ СЕКТОР", color = YoMuted, fontSize = 8.sp, modifier = Modifier.weight(1f))
                    Switch(checked = category.pinned, onCheckedChange = { onCategory(category.copy(pinned = it)) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("СКРЫТЬ С РАБОЧЕГО СТОЛА", color = YoMuted, fontSize = 8.sp, modifier = Modifier.weight(1f))
                Switch(checked = category.hidden, onCheckedChange = { onCategory(category.copy(hidden = it)) })
            }
            HorizontalDivider(color = YoBorder)
            Text("ПРИЛОЖЕНИЯ В КАТЕГОРИИ", color = YoMuted, fontSize = 9.sp,
                letterSpacing = 1.sp, modifier = Modifier.padding(vertical = 8.dp))
            apps.filter { it.canLaunch }.forEach { app ->
                val checked = app.packageName in category.appPackages
                Row(
                    Modifier.fillMaxWidth().clickable {
                        val next = if (checked) category.appPackages - app.packageName
                                   else category.appPackages + app.packageName
                        onCategory(category.copy(appPackages = next))
                    }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AndroidAppIcon(app, 27.dp)
                    Spacer(Modifier.width(9.dp))
                    Text(app.label, color = YoWhite, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Checkbox(checked = checked, onCheckedChange = { value ->
                        val next = if (value) category.appPackages + app.packageName
                                   else category.appPackages - app.packageName
                        onCategory(category.copy(appPackages = next))
                    })
                }
            }
        }
    }
}

@Composable
private fun AppLibraryScreen(
    activity: LauncherActivity,
    apps: List<Launchable>,
    categories: List<Category>,
    columns: Int,
    onBack: () -> Unit,
    onCategories: (List<Category>) -> Unit,
    onRefresh: () -> Unit,
    onLaunch: (String) -> Unit,
    onAppInfo: (String) -> Unit
) {
    val prefs = remember { activity.getSharedPreferences("yo_app_library", Context.MODE_PRIVATE) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    var query by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var descending by remember { mutableStateOf(false) }
    val filtered = remember(apps, query, favorites, favoritesOnly, descending) {
        val source = apps.filter { it.canLaunch && (!favoritesOnly || it.packageName in favorites) }
            .sortedWith(if (descending) compareByDescending<Launchable> { it.label.lowercase(Locale.getDefault()) }
                else compareBy<Launchable> { it.label.lowercase(Locale.getDefault()) })
        if (query.isBlank()) source else source.filter {
            it.label.contains(query.trim(), ignoreCase = true) ||
                it.packageName.contains(query.trim(), ignoreCase = true)
        }
    }
    fun toggleFavorite(packageName: String) {
        favorites = if (packageName in favorites) favorites - packageName else favorites + packageName
        prefs.edit().putStringSet("favorites", favorites).apply()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoGold) }
            Column(Modifier.weight(1f)) {
                Text("YO! / APPLICATION DRAWER", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.5.sp)
                Text("ПРИЛОЖЕНИЯ", color = YoGold, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            }
            IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Обновить список", tint = YoGold) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${filtered.size} / ${apps.size} ПРИЛОЖЕНИЙ", color = YoMuted, fontSize = 8.sp,
                letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { descending = !descending }) {
                Icon(Icons.Default.SortByAlpha, null, tint = YoGold, modifier = Modifier.size(15.dp))
                Text(if (descending) "Я–А" else "А–Я", color = YoGold, fontSize = 9.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            FilterChip(selected = !favoritesOnly, onClick = { favoritesOnly = false },
                label = { Text("ВСЕ") })
            FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = true },
                label = { Text("ИЗБРАННОЕ  •  ${favorites.size}") })
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF17151A), RoundedCornerShape(12.dp))
                .border(1.dp, YoGold.copy(alpha = 0.38f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, "Поиск", tint = YoGold)
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isBlank()) Text("Поиск приложений", color = YoMuted, fontSize = 12.sp)
                BasicTextField(value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = LocalTextStyle.current.copy(color = YoWhite, fontSize = 12.sp),
                    modifier = Modifier.fillMaxWidth())
            }
            if (query.isNotBlank()) IconButton(onClick = { query = "" }) {
                Icon(Icons.Default.Close, "Очистить", tint = YoMuted)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (favoritesOnly && favorites.isEmpty()) "Добавляй приложения в избранное значком ★"
                    else "Ничего не найдено", color = YoMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns.coerceIn(1, 5)),
                verticalArrangement = Arrangement.spacedBy(15.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Box(Modifier.clickable { onLaunch(app.packageName) }) {
                                AndroidAppIcon(app, 43.dp)
                            }
                            IconButton(onClick = { toggleFavorite(app.packageName) },
                                modifier = Modifier.size(25.dp)) {
                                Icon(if (app.packageName in favorites) Icons.Default.Star else Icons.Default.StarBorder,
                                    "Избранное", tint = if (app.packageName in favorites) YoGold else YoMuted,
                                    modifier = Modifier.size(17.dp))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(app.label, color = YoWhite, fontSize = 9.sp, maxLines = 2,
                            minLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { onLaunch(app.packageName) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryContents(
    category: Category,
    categories: List<Category>,
    apps: List<Launchable>,
    activity: LauncherActivity,
    onOpenCategory: (String) -> Unit,
    onCategories: (List<Category>) -> Unit,
    onBack: () -> Unit
) {
    var showAppManager by remember(category.id) { mutableStateOf(false) }
    var appQuery by remember(category.id) { mutableStateOf("") }
    var arrangeMode by remember(category.id) { mutableStateOf(false) }
    val children = categories.filter { it.parentId == category.id && !it.hidden }.sortedBy { it.order }
    val categoryApps = apps.filter { it.packageName in category.appPackages }
        .sortedBy { category.appPackages.indexOf(it.packageName).let { index -> if (index < 0) Int.MAX_VALUE else index } }
    val categoryColor = Color(category.color)

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoGold) }
            Spacer(Modifier.width(5.dp))
            Column(Modifier.weight(1f)) {
                Text("YO! / MODULE DIRECTORY", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.6.sp)
                Text(category.name.uppercase(Locale.getDefault()), color = YoWhite,
                    fontWeight = FontWeight.Black, fontSize = 19.sp, letterSpacing = 1.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            CategoryEmblem(categoryVisualKey(category), categoryColor, Modifier.size(42.dp))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (arrangeMode) "УДЕРЖИВАЙ И ПЕРЕТАСКИВАЙ" else "СОДЕРЖИМОЕ СЕКТОРА",
                color = if (arrangeMode) YoOrange else YoMuted, fontSize = 8.sp, letterSpacing = 0.8.sp,
                modifier = Modifier.weight(1f))
            TextButton(onClick = { arrangeMode = !arrangeMode }) {
                Icon(if (arrangeMode) Icons.Default.Check else Icons.Default.DragIndicator, null,
                    tint = if (arrangeMode) YoOrange else YoGold, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (arrangeMode) "ГОТОВО" else "ПОРЯДОК", color = if (arrangeMode) YoOrange else YoGold, fontSize = 9.sp)
            }
            TextButton(onClick = { showAppManager = true }) {
                Icon(Icons.Default.Tune, null, tint = YoGold, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("УПРАВЛЯТЬ", color = YoGold, fontSize = 9.sp)
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
        ) {
            if (children.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    Text("SYSTEM MODULES  /  ПОДКАТЕГОРИИ", color = YoGold, fontSize = 9.sp,
                        letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                }
                items(children, key = { "child-${it.id}" }) { child ->
                    var offset by remember(child.id) { mutableStateOf(Offset.Zero) }
                    var delta by remember(child.id) { mutableStateOf(Offset.Zero) }
                    Column(
                        Modifier.fillMaxWidth().height(104.dp)
                            .graphicsLayer { translationX = offset.x; translationY = offset.y; scaleX = if (offset != Offset.Zero) 1.04f else 1f; scaleY = if (offset != Offset.Zero) 1.04f else 1f }
                            .background(Color(0xFF141319), RoundedCornerShape(13.dp))
                            .border(1.dp, Color(child.color).copy(alpha = if (arrangeMode) 0.85f else 0.34f), RoundedCornerShape(13.dp))
                            .pointerInput(child.id, arrangeMode) {
                                if (arrangeMode) detectDragGesturesAfterLongPress(
                                    onDragStart = { delta = Offset.Zero; offset = Offset.Zero },
                                    onDrag = { change, amount -> change.consume(); delta += amount; offset += amount },
                                    onDragEnd = {
                                        if (kotlin.math.abs(delta.x) + kotlin.math.abs(delta.y) > 35f) {
                                            val siblings = children.toMutableList()
                                            val from = siblings.indexOfFirst { it.id == child.id }
                                            val primary = if (kotlin.math.abs(delta.x) > kotlin.math.abs(delta.y)) delta.x else delta.y
                                            val step = (kotlin.math.max(1, (kotlin.math.max(kotlin.math.abs(delta.x), kotlin.math.abs(delta.y)) / 114f).toInt())) * if (primary > 0) 1 else -1
                                            val to = (from + step).coerceIn(siblings.indices)
                                            if (from != to) {
                                                val moved = siblings.removeAt(from); siblings.add(to, moved)
                                                val updated = categories.toMutableList()
                                                siblings.forEachIndexed { index, item ->
                                                    val pos = updated.indexOfFirst { it.id == item.id }
                                                    updated[pos] = item.copy(order = index)
                                                }
                                                onCategories(updated)
                                            }
                                        }
                                        offset = Offset.Zero; delta = Offset.Zero
                                    },
                                    onDragCancel = { offset = Offset.Zero; delta = Offset.Zero }
                                )
                            }
                            .clickable(enabled = !arrangeMode) { onOpenCategory(child.id) }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(Modifier.size(42.dp).background(Color(child.color).copy(alpha = 0.12f), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                            Icon(categoryIcon(child.iconKey), child.name, tint = Color(child.color), modifier = Modifier.size(23.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(child.name, color = YoWhite, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (categoryApps.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    Text("APPLICATIONS  /  ПРИЛОЖЕНИЯ", color = YoGold, fontSize = 9.sp,
                        letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 5.dp))
                }
                items(categoryApps, key = { "app-${it.packageName}" }) { app ->
                    var offset by remember(app.packageName) { mutableStateOf(Offset.Zero) }
                    var delta by remember(app.packageName) { mutableStateOf(Offset.Zero) }
                    Column(
                        Modifier.fillMaxWidth().height(100.dp)
                            .graphicsLayer { translationX = offset.x; translationY = offset.y; scaleX = if (offset != Offset.Zero) 1.04f else 1f; scaleY = if (offset != Offset.Zero) 1.04f else 1f }
                            .background(
                                androidx.compose.ui.graphics.Brush.linearGradient(
                                    listOf(Color(0xFF24212B), Color(0xFF111117), Color(0xFF0C0D12))
                                ), RoundedCornerShape(16.dp)
                            )
                            .border(1.dp, categoryColor.copy(alpha = if (arrangeMode) 0.95f else 0.52f), RoundedCornerShape(16.dp))
                            .pointerInput(app.packageName, arrangeMode) {
                                if (arrangeMode) detectDragGesturesAfterLongPress(
                                    onDragStart = { delta = Offset.Zero; offset = Offset.Zero },
                                    onDrag = { change, amount -> change.consume(); delta += amount; offset += amount },
                                    onDragEnd = {
                                        if (kotlin.math.abs(delta.x) + kotlin.math.abs(delta.y) > 35f) {
                                            val ordered = categoryApps.toMutableList()
                                            val from = ordered.indexOfFirst { it.packageName == app.packageName }
                                            val primary = if (kotlin.math.abs(delta.x) > kotlin.math.abs(delta.y)) delta.x else delta.y
                                            val step = (kotlin.math.max(1, (kotlin.math.max(kotlin.math.abs(delta.x), kotlin.math.abs(delta.y)) / 110f).toInt())) * if (primary > 0) 1 else -1
                                            val to = (from + step).coerceIn(ordered.indices)
                                            if (from != to) {
                                                val moved = ordered.removeAt(from); ordered.add(to, moved)
                                                val packageOrder = ordered.map { it.packageName }.toSet()
                                                onCategories(categories.map { if (it.id == category.id) it.copy(appPackages = packageOrder) else it })
                                            }
                                        }
                                        offset = Offset.Zero; delta = Offset.Zero
                                    },
                                    onDragCancel = { offset = Offset.Zero; delta = Offset.Zero }
                                )
                            }
                            .clickable(enabled = !arrangeMode) { activity.launchApp(app.packageName) }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            Modifier.size(56.dp)
                                .background(
                                    androidx.compose.ui.graphics.Brush.radialGradient(
                                        listOf(categoryColor.copy(alpha = 0.28f), categoryColor.copy(alpha = 0.07f), Color.Transparent)
                                    ), CircleShape
                                )
                                .border(1.dp, categoryColor.copy(alpha = 0.30f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) { AndroidAppIcon(app, 39.dp) }
                        Spacer(Modifier.height(8.dp))
                        Text(app.label, color = YoWhite, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("APPLICATION", color = categoryColor.copy(alpha = 0.78f), fontSize = 6.sp,
                            letterSpacing = 1.1.sp, maxLines = 1)
                    }
                }
            }
            if (children.isEmpty() && categoryApps.isEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.FolderOpen, null, tint = YoMuted, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(9.dp))
                        Text("СЕКТОР ПУСТ", color = YoWhite, fontSize = 11.sp, letterSpacing = 1.2.sp)
                        Text("Добавь приложения через «УПРАВЛЯТЬ» или создай подкатегорию.",
                            color = YoMuted, fontSize = 9.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }

    if (showAppManager) {
        AlertDialog(
            onDismissRequest = { showAppManager = false },
            title = { Text("ПРИЛОЖЕНИЯ / ${category.name}", color = YoGold, fontSize = 15.sp) },
            text = {
                Column {
                    BasicTextField(
                        value = appQuery, onValueChange = { appQuery = it }, singleLine = true,
                        textStyle = LocalTextStyle.current.copy(color = YoWhite, fontSize = 12.sp),
                        modifier = Modifier.fillMaxWidth().background(YoPanel, RoundedCornerShape(8.dp)).padding(10.dp),
                        decorationBox = { inner ->
                            if (appQuery.isBlank()) Text("Поиск приложения…", color = YoMuted, fontSize = 12.sp)
                            inner()
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 390.dp)) {
                        items(apps.filter { it.label.contains(appQuery, true) || it.packageName.contains(appQuery, true) },
                            key = { it.packageName }) { app ->
                            val checked = app.packageName in category.appPackages
                            Row(Modifier.fillMaxWidth().clickable {
                                val next = if (checked) category.appPackages - app.packageName else category.appPackages + app.packageName
                                onCategories(categories.map { if (it.id == category.id) it.copy(appPackages = next) else it })
                            }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                AndroidAppIcon(app, 28.dp)
                                Text(app.label, color = YoWhite, fontSize = 11.sp,
                                    modifier = Modifier.weight(1f).padding(start = 9.dp), maxLines = 1)
                                Checkbox(checked = checked, onCheckedChange = { value ->
                                    val next = if (value) category.appPackages + app.packageName else category.appPackages - app.packageName
                                    onCategories(categories.map { if (it.id == category.id) it.copy(appPackages = next) else it })
                                })
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAppManager = false }) { Text("ГОТОВО", color = YoGold) } }
        )
    }
}

@Composable
private fun CategoryNameDialog(
            title: String,
            initialName: String,
            onDismiss: () -> Unit,
            onConfirm: (String) -> Unit
        ) {
            var name by remember { mutableStateOf(initialName) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(title) },
                text = {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text("Название") }
                    )
                },
                confirmButton = {
                    TextButton(onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                        enabled = name.isNotBlank()) { Text("СОХРАНИТЬ") }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text("ОТМЕНА") } }
            )
}


@Composable
private fun WeatherModule(activity: LauncherActivity, compact: Boolean = false) {
    val prefs = remember { activity.getSharedPreferences("yo_weather", Context.MODE_PRIVATE) }
    var city by remember { mutableStateOf(prefs.getString("city", "") ?: "") }
    var refresh by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<WeatherSnapshot?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(city, refresh) {
        if (city.isBlank()) {
            result = null
            error = null
            loading = false
        } else {
            loading = true
            error = null
            try {
                result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val encoded = java.net.URLEncoder.encode(city, "UTF-8")
                    val geo = java.net.URL("https://geocoding-api.open-meteo.com/v1/search?name=" + encoded + "&count=1&language=ru&format=json")
                    val gc = geo.openConnection() as java.net.HttpURLConnection
                    gc.connectTimeout = 8000
                    gc.readTimeout = 8000
                    val geoText = gc.inputStream.bufferedReader().use { it.readText() }
                    gc.disconnect()
                    val places = org.json.JSONObject(geoText).optJSONArray("results")
                        ?: throw IllegalStateException("Город не найден")
                    if (places.length() == 0) throw IllegalStateException("Город не найден")
                    val place = places.getJSONObject(0)
                    val lat = place.getDouble("latitude")
                    val lon = place.getDouble("longitude")
                    val name = place.optString("name", city)
                    val country = place.optString("country", "")
                    val url = java.net.URL("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m&timezone=auto")
                    val wc = url.openConnection() as java.net.HttpURLConnection
                    wc.connectTimeout = 8000
                    wc.readTimeout = 8000
                    val weatherText = wc.inputStream.bufferedReader().use { it.readText() }
                    wc.disconnect()
                    val current = org.json.JSONObject(weatherText).getJSONObject("current")
                    WeatherSnapshot(
                        city = if (country.isBlank()) name else name + ", " + country,
                        temperature = current.getDouble("temperature_2m"),
                        feelsLike = current.getDouble("apparent_temperature"),
                        humidity = current.getInt("relative_humidity_2m"),
                        wind = current.getDouble("wind_speed_10m"),
                        code = current.getInt("weather_code"),
                        isDay = current.optInt("is_day", 1) == 1
                    )
                }
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "Не удалось получить данные"
            } finally {
                loading = false
            }
        }
    }

    if (compact) {
        Row(
            Modifier.width(112.dp).fillMaxHeight().padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            when {
                city.isBlank() -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ПОГОДА", color = YoGold, fontSize = 8.sp, letterSpacing = 1.sp)
                    Text("ГОРОД?", color = YoMuted, fontSize = 8.sp)
                }
                loading -> CircularProgressIndicator(Modifier.size(19.dp), color = YoGold, strokeWidth = 2.dp)
                result != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(weatherIcon(result!!.code, result!!.isDay), fontSize = 27.sp)
                    Spacer(Modifier.width(5.dp))
                    Column {
                        Text(result!!.temperature.toInt().toString() + "°", color = YoWhite, fontSize = 23.sp, fontWeight = FontWeight.Light)
                        Text(weatherDescription(result!!.code), color = YoGold, fontSize = 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(city.uppercase(Locale.getDefault()), color = YoMuted, fontSize = 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ПОГОДА", color = YoGold, fontSize = 8.sp)
                    Text("НЕТ ДАННЫХ", color = YoOrange, fontSize = 7.sp)
                }
            }
        }
    } else {
        Column(Modifier.fillMaxWidth().background(Color(0xE8151821), RoundedCornerShape(13.dp))
            .border(1.dp, YoPurple.copy(alpha = 0.42f), RoundedCornerShape(13.dp)).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ATMOSPHERE / ПОГОДА", color = YoGold, fontSize = 9.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                    Text(if (city.isBlank()) "ГОРОД НЕ ВЫБРАН" else city.uppercase(Locale.getDefault()),
                        color = YoMuted, fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { refresh++ }, enabled = city.isNotBlank() && !loading) {
                    Icon(Icons.Default.Refresh, "Обновить погоду", tint = YoGold)
                }
            }
            when {
                city.isBlank() -> Text("Укажи город в настройках, чтобы активировать погодный модуль.", color = YoWhite, fontSize = 10.sp)
                loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = YoGold, strokeWidth = 2.dp)
                    Text("  ПОЛУЧЕНИЕ ДАННЫХ…", color = YoMuted, fontSize = 9.sp)
                }
                result != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(weatherIcon(result!!.code, result!!.isDay), fontSize = 31.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(result!!.temperature.toInt().toString() + "°", color = YoWhite, fontSize = 27.sp, fontWeight = FontWeight.Light)
                        Text(weatherDescription(result!!.code), color = YoGold, fontSize = 10.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("ОЩУЩАЕТСЯ " + result!!.feelsLike.toInt() + "°", color = YoWhite, fontSize = 8.sp)
                        Text("ВЛАЖНОСТЬ " + result!!.humidity + "%", color = YoMuted, fontSize = 8.sp)
                        Text("ВЕТЕР " + result!!.wind.toInt() + " КМ/Ч", color = YoMuted, fontSize = 8.sp)
                    }
                }
                else -> Text(error ?: "Нет данных. Проверь подключение и название города.", color = YoOrange, fontSize = 10.sp)
            }
        }
    }
}

private data class WeatherSnapshot(
    val city: String, val temperature: Double, val feelsLike: Double,
    val humidity: Int, val wind: Double, val code: Int, val isDay: Boolean
)

private fun weatherDescription(code: Int): String = when (code) {
    0 -> "ЯСНО"; 1 -> "ПРЕИМУЩЕСТВЕННО ЯСНО"; 2 -> "ПЕРЕМЕННАЯ ОБЛАЧНОСТЬ"; 3 -> "ПАСМУРНО"
    45, 48 -> "ТУМАН"; 51, 53, 55, 56, 57 -> "МОРОСЬ"; 61, 63, 65, 66, 67 -> "ДОЖДЬ"
    71, 73, 75, 77, 85, 86 -> "СНЕГ"; 80, 81, 82 -> "ЛИВЕНЬ"; 95, 96, 99 -> "ГРОЗА"
    else -> "ПОГОДА НЕИЗВЕСТНА"
}

private fun weatherIcon(code: Int, day: Boolean): String = when (code) {
    0 -> if (day) "☀" else "☾"
    1, 2 -> "⛅"; 3, 45, 48 -> "☁"
    51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧"
    71, 73, 75, 77, 85, 86 -> "❄"; 95, 96, 99 -> "⛈"
    else -> "✦"
}


private fun normalizeAiCommand(value: String): String =
    value.lowercase(Locale.ROOT).replace('ё', 'е')
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim().replace(Regex("\\s+"), " ")

private fun aiEditDistance(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    var previous = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val current = IntArray(b.length + 1)
        current[0] = i + 1
        for (j in b.indices) {
            val cost = if (a[i] == b[j]) 0 else 1
            current[j + 1] = minOf(
                current[j] + 1,
                previous[j + 1] + 1,
                previous[j] + cost
            )
        }
        previous = current
    }
    return previous[b.length]
}

private fun aiWordSimilarity(a: String, b: String): Double {
    if (a == b) return 1.0
    if (a.length < 3 || b.length < 3) return 0.0
    val distance = aiEditDistance(a, b)
    return 1.0 - distance.toDouble() / maxOf(a.length, b.length)
}

private fun resolveAiAppMatches(query: String, apps: List<Launchable>): List<Launchable> {
    val target = normalizeAiCommand(query)
    if (target.isBlank()) return emptyList()
    val aliases = listOf(
        setOf("telegram", "телеграм", "телеграмм", "телега", "телегу", "тележка", "тг"),
        setOf("whatsapp", "ватсап", "вотсап", "вацап", "ватсапп", "вацапчик"),
        setOf("instagram", "инстаграм", "инста", "инсту"),
        setOf("youtube", "ютуб", "ютюб", "ютубчик"),
        setOf("chrome", "хром", "гугл хром", "браузер хром"),
        setOf("tiktok", "тикток", "тик ток"),
        setOf("discord", "дискорд", "дис"),
        setOf("spotify", "спотифай", "споти"),
        setOf("vk", "вк", "вконтакте", "контакт"),
        setOf("google", "гугл", "поиск гугл"),
        setOf("gmail", "почта", "джимейл", "гмейл"),
        setOf("maps", "карты", "гугл карты", "навигатор"),
        setOf("camera", "камера", "фотик")
    )
    val alias = aliases.firstOrNull { group ->
        group.any { candidate ->
            val normalized = normalizeAiCommand(candidate)
            target == normalized || target.endsWith(" $normalized") || target.startsWith("$normalized ")
        }
    }
    val scored = apps.map { app ->
        val label = normalizeAiCommand(app.label)
        val score = when {
            label == target -> 1.0
            alias != null && alias.any { normalizeAiCommand(it) == label } -> 1.0
            label.contains(target) || target.contains(label) -> 0.94
            else -> {
                val wanted = target.split(' ').filter { it.length > 1 }
                val actual = label.split(' ').filter { it.length > 1 }
                if (wanted.isEmpty() || actual.isEmpty()) 0.0
                else {
                    val matches = wanted.map { word -> actual.maxOfOrNull { aiWordSimilarity(word, it) } ?: 0.0 }
                    val strong = matches.count { it >= 0.72 }.toDouble() / wanted.size
                    val average = matches.average()
                    strong * 0.65 + average * 0.35
                }
            }
        }
        app to score
    }.filter { it.second >= 0.70 }
        .sortedByDescending { it.second }
    if (scored.isEmpty()) return emptyList()
    val best = scored.first().second
    return scored.filter { best - it.second < 0.10 }.take(3).map { it.first }
}

@Composable
private fun YoAiScreen(activity: LauncherActivity, apps: List<Launchable>, accent: Color, onBack: () -> Unit, onOpenSettings: () -> Unit, onOpenAppLibrary: () -> Unit) {
    val prefs = activity.getSharedPreferences("yo_ai", Context.MODE_PRIVATE)
    var endpoint by remember { mutableStateOf(prefs.getString("endpoint", "https://api.openai.com/v1") ?: "https://api.openai.com/v1") }
    var model by remember { mutableStateOf(prefs.getString("model", "") ?: "") }
    var apiKey by remember { mutableStateOf(YoAiRepository.getApiKey(activity)) }
    var activeProfileId by remember { mutableStateOf(YoAiProfileRepository.activeId(activity)) }
    var profileName by remember { mutableStateOf(YoAiProfileRepository.active(activity)?.name ?: "Основной") }
    var showProfiles by remember { mutableStateOf(false) }
    var profileNameDraft by remember { mutableStateOf(profileName) }
    var systemPrompt by remember { mutableStateOf(YoAiRepository.getSystemPrompt(activity)) }
    var memory by remember { mutableStateOf(YoAiRepository.getMemory(activity)) }
    var aiTone by remember { mutableStateOf(prefs.getString("ai_tone", "Естественный") ?: "Естественный") }
    var aiVerbosity by remember { mutableStateOf(prefs.getString("ai_verbosity", "Сбалансированно") ?: "Сбалансированно") }
    var aiTemperature by remember { mutableFloatStateOf(prefs.getFloat("ai_temperature", 0.7f).coerceIn(0f, 2f)) }
    var aiCustomInstructions by remember { mutableStateOf(prefs.getString("ai_custom_instructions", "") ?: "") }
    var aiNickname by remember { mutableStateOf(prefs.getString("ai_nickname", "") ?: "") }
    var showConfig by remember { mutableStateOf(apiKey.isBlank() || model.isBlank()) }
    var endpointDraft by remember { mutableStateOf(endpoint) }
    var modelDraft by remember { mutableStateOf(model) }
    var keyDraft by remember { mutableStateOf(apiKey) }
    var profiles by remember { mutableStateOf(YoAiProfileRepository.load(activity)) }
    var promptDraft by remember { mutableStateOf(systemPrompt) }
    var memoryDraft by remember { mutableStateOf(memory) }
    var toneDraft by remember { mutableStateOf(aiTone) }
    var verbosityDraft by remember { mutableStateOf(aiVerbosity) }
    var temperatureDraft by remember { mutableFloatStateOf(aiTemperature) }
    var customInstructionsDraft by remember { mutableStateOf(aiCustomInstructions) }
    var nicknameDraft by remember { mutableStateOf(aiNickname) }
    var settingsTab by remember { mutableStateOf("Поведение") }
    var connectionTestResult by remember { mutableStateOf<String?>(null) }
    var testingConnection by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var autoVoice by remember { mutableStateOf(prefs.getBoolean("voice_auto", false)) }
    var releaseContext by remember { mutableStateOf("Сведения об истории версий YO! OS пока загружаются.") }
    var ttsReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        releaseContext = runCatching {
            val releases = withContext(Dispatchers.IO) { UpdateRepository.fetchReleases() }
            UpdateRepository.releaseContext(
                releases,
                UpdateRepository.currentVersionName(activity),
                UpdateRepository.currentVersionCode(activity)
            )
        }.getOrElse { "Не удалось получить историю версий YO! OS: ${it.message ?: "ошибка сети"}. Не выдумывай сведения об обновлениях." }
    }
    val tts = remember(activity) {
        TextToSpeech(activity) { status -> ttsReady = status == TextToSpeech.SUCCESS }
    }
    DisposableEffect(tts) {
        onDispose { runCatching { tts.stop(); tts.shutdown() } }
    }
    LaunchedEffect(ttsReady) {
        if (ttsReady) runCatching { tts.language = Locale("ru", "RU") }
    }
    var chats by remember { mutableStateOf(YoAiChatRepository.load(activity)) }
    var activeChatId by remember { mutableStateOf(YoAiChatRepository.activeId(activity)) }
    var showChats by remember { mutableStateOf(false) }
    var pendingDeleteChatId by remember { mutableStateOf<String?>(null) }
    var pendingRenameChatId by remember { mutableStateOf<String?>(null) }
    var renameChatDraft by remember { mutableStateOf("") }
    var chatSearch by remember { mutableStateOf("") }
    var messages by remember {
        mutableStateOf(
            chats.firstOrNull { it.id == activeChatId }?.messages
                ?: chats.firstOrNull()?.messages
                ?: YoAiRepository.loadMessages(activity).ifEmpty {
                    listOf(YoAiMessage("assistant", "Привет. Я YO! AI. Теперь можно общаться текстом и голосом. Нажми на микрофон, чтобы надиктовать сообщение."))
                }
        )
    }
    LaunchedEffect(Unit) {
        if (chats.isEmpty()) {
            val legacy = YoAiRepository.loadMessages(activity)
            val initial = YoAiChatRepository.create(activity).copy(
                title = legacy.firstOrNull { it.role == "user" }?.content?.take(42) ?: "Основной диалог",
                messages = legacy.ifEmpty { listOf(YoAiMessage("assistant", "Привет. Я YO! AI. Теперь можно общаться текстом и голосом. Нажми на микрофон, чтобы надиктовать сообщение.")) }
            )
            YoAiChatRepository.save(activity, initial)
            chats = YoAiChatRepository.load(activity)
            activeChatId = initial.id
            messages = initial.messages
        } else {
            val current = chats.firstOrNull { it.id == activeChatId } ?: chats.first()
            activeChatId = current.id
            messages = current.messages
            YoAiChatRepository.activate(activity, current.id)
        }
    }
    val scope = rememberCoroutineScope()
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) draft = listOf(draft.trim(), spoken).filter { it.isNotBlank() }.joinToString(" ")
        }
    }
    fun speak(text: String) {
        if (ttsReady) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "yo-ai-answer")
        else Toast.makeText(activity, "Синтез речи ещё запускается", Toast.LENGTH_SHORT).show()
    }
    fun persist(next: List<YoAiMessage>) {
        messages = next
        val existing = chats.firstOrNull { it.id == activeChatId }
        val firstUser = next.firstOrNull { it.role == "user" }?.content
        val title = if (existing?.title == "Новый диалог" || existing == null) firstUser?.take(42) ?: "Новый диалог" else existing.title
        val updated = YoAiChat(activeChatId.ifBlank { java.util.UUID.randomUUID().toString() }, title, System.currentTimeMillis(), next)
        activeChatId = updated.id
        YoAiChatRepository.save(activity, updated)
        chats = YoAiChatRepository.load(activity)
        YoAiRepository.saveMessages(activity, next)
    }
    fun send() {
        val q = draft.trim()
        if (q.isBlank() || busy) return
        draft = ""
        val history = messages + YoAiMessage("user", q)
        persist(history)
        busy = true
        scope.launch {
            val cmd = normalizeAiCommand(q)
            val words = cmd.split(' ').filter { it.isNotBlank() }
            val launchVerbs = listOf("открой", "открыть", "откройте", "запусти", "запустить", "запускай", "зайди", "зайти", "перейди", "перейти", "включи", "покажи")
            val verbIndex = words.indexOfFirst { word ->
                launchVerbs.any { verb -> word == verb || (minOf(word.length, verb.length) >= 5 && aiEditDistance(word, verb) <= 1) }
            }
            val launchTarget = if (verbIndex >= 0) words.drop(verbIndex + 1)
                .filterNot { it in setOf("мне", "меня", "мой", "моя", "мое", "мои", "пожалуйста", "приложение", "приложения", "апку", "апп", "аппку", "прогу", "приложуху", "в", "на", "мессенджер", "соцсеть", "браузер") }
                .joinToString(" ") else ""
            val local = when {
                cmd == "настройки" || cmd == "параметры" ||
                    (launchTarget.isNotBlank() && (launchTarget == "настройки" || launchTarget == "параметры" || aiWordSimilarity(launchTarget, "настройки") >= 0.82)) -> {
                    onOpenSettings(); "Открываю настройки YO! OS."
                }
                cmd in setOf("библиотека", "приложения", "все приложения", "список приложений") ||
                    (launchTarget.isNotBlank() && launchTarget in setOf("библиотека", "приложения", "все приложения", "список приложений", "приложухи", "аппки")) -> {
                    onOpenAppLibrary(); "Открываю библиотеку приложений."
                }
                cmd in setOf("дата", "какое сегодня число", "какое число") ->
                    "Сегодня " + java.text.SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(Date()) + "."
                cmd in setOf("время", "сколько времени", "который час") ->
                    "Сейчас " + java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()) + "."
                verbIndex >= 0 && launchTarget.isNotBlank() -> {
                    val matches = resolveAiAppMatches(launchTarget, apps)
                    when {
                        matches.size == 1 -> {
                            val app = matches.first()
                            activity.launchApp(app.packageName)
                            "Запускаю «${app.label}»."
                        }
                        matches.size > 1 -> "Нашёл несколько похожих приложений: ${matches.joinToString(" или ") { it.label }}. Уточни, какое открыть."
                        else -> "Не нашёл приложение «$launchTarget». Попробуй назвать его иначе или открой библиотеку приложений."
                    }
                }
                else -> null
            }
            val answer = try {
                if (local != null) local
                else if (apiKey.isBlank() || model.isBlank()) "Настрой подключение к ИИ через шестерёнку. Локальные команды работают без API-ключа."
                else {
                    YoAiRepository.sendAgentMessage(
                        endpoint, model, apiKey, history,
                        systemPrompt + "\n\nСтиль общения: " + aiTone + ". Подробность ответов: " + aiVerbosity +
                            (if (aiNickname.isBlank()) "" else ". Обращение к пользователю: " + aiNickname) +
                            (if (aiCustomInstructions.isBlank()) "" else ". Дополнительные предпочтения: " + aiCustomInstructions) +
                            "\n\n" + releaseContext, memory, aiTemperature.toDouble()
                    ) { toolName, arguments ->
                        when (toolName) {
                            "open_app" -> {
                                val query = arguments.optString("query").trim()
                                if (query.isBlank()) "Не указано название приложения."
                                else {
                                    val matches = resolveAiAppMatches(query, apps)
                                    when {
                                        matches.size == 1 -> {
                                            val app = matches.first()
                                            runCatching { activity.launchApp(app.packageName) }
                                                .fold({ "Приложение «${app.label}» запущено." }, { "Не удалось открыть «${app.label}»: ${it.message ?: "ошибка Android"}" })
                                        }
                                        matches.size > 1 -> "Найдено несколько приложений: ${matches.joinToString(", ") { it.label }}. Попроси пользователя уточнить выбор."
                                        else -> "Приложение «$query» не найдено среди установленных."
                                    }
                                }
                            }
                            "open_settings" -> { onOpenSettings(); "Экран настроек YO! OS открыт." }
                            "open_app_library" -> { onOpenAppLibrary(); "Библиотека приложений открыта." }
                            "get_date_time" -> {
                                val now = Date()
                                "Дата: " + java.text.SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(now) +
                                    "; время: " + java.text.SimpleDateFormat("HH:mm:ss z", Locale.getDefault()).format(now)
                            }
                            "list_apps" -> "Установленные приложения: " + apps.take(100).joinToString(", ") { it.label }
                            else -> "Неизвестная функция: $toolName"
                        }
                    }
                }
            } catch (e: Exception) {
                "Ошибка подключения: ${e.message ?: "неизвестная ошибка"}. Проверь адрес API, модель, ключ и интернет."
            }
            persist(messages + YoAiMessage("assistant", answer))
            busy = false
            if (autoVoice) speak(answer)
        }
    }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = accent) }
            Column(Modifier.weight(1f)) {
                Text("YO! AI", color = YoWhite, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(if (apiKey.isNotBlank() && model.isNotBlank()) "ИИ-ПОМОЩНИК ПОДКЛЮЧЁН" else "ЛОКАЛЬНЫЕ КОМАНДЫ · НАСТРОЙ API", color = YoMuted, fontSize = 8.sp)
            }
            IconButton(onClick = {
                val created = YoAiChatRepository.create(activity)
                chats = YoAiChatRepository.load(activity)
                activeChatId = created.id
                messages = created.messages
                chatSearch = ""
            }) { Icon(Icons.Default.AddComment, "Новый диалог", tint = accent) }
            IconButton(onClick = { chats = YoAiChatRepository.load(activity); chatSearch = ""; showChats = true }) {
                Icon(Icons.Default.Forum, "История диалогов", tint = accent)
            }
            IconButton(onClick = {
                val transcript = messages.joinToString("\n\n") { (if (it.role == "user") "Я" else "YO! AI") + ":\n" + it.content }
                val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "YO! AI — " + (chats.firstOrNull { it.id == activeChatId }?.title ?: "Диалог"))
                    .putExtra(Intent.EXTRA_TEXT, transcript)
                activity.startActivity(Intent.createChooser(intent, "Экспорт диалога"))
            }) { Icon(Icons.Default.Share, "Экспорт диалога", tint = accent) }
            IconButton(onClick = {
                endpointDraft = endpoint; modelDraft = model; keyDraft = apiKey
                promptDraft = systemPrompt; memoryDraft = memory; profileNameDraft = profileName
                toneDraft = aiTone; verbosityDraft = aiVerbosity; temperatureDraft = aiTemperature; customInstructionsDraft = aiCustomInstructions; nicknameDraft = aiNickname
                settingsTab = "Поведение"
                showConfig = true
            }) { Icon(Icons.Default.Settings, "Настройки YO! AI", tint = accent) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(messages) { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.role == "user") Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.widthIn(max = 310.dp).clip(RoundedCornerShape(14.dp)).background(if (message.role == "user") accent.copy(alpha = .18f) else YoPanel).border(1.dp, if (message.role == "user") accent.copy(alpha = .4f) else YoBorder, RoundedCornerShape(14.dp)).padding(12.dp)) {
                        Text(if (message.role == "user") "ТЫ" else "YO! AI", color = if (message.role == "user") accent else YoGold, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        Text(message.content, color = YoWhite, fontSize = 13.sp, lineHeight = 19.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("YO! AI", message.content))
                                Toast.makeText(activity, "Сообщение скопировано", Toast.LENGTH_SHORT).show()
                            }, contentPadding = PaddingValues(0.dp)) {
                                Icon(Icons.Default.ContentCopy, null, tint = accent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Копировать", color = accent, fontSize = 10.sp)
                            }
                            if (message.role == "assistant") {
                                Spacer(Modifier.width(10.dp))
                                TextButton(onClick = { speak(message.content) }, contentPadding = PaddingValues(0.dp)) {
                                    Icon(Icons.Default.VolumeUp, null, tint = accent, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Озвучить", color = accent, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
            if (busy) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("YO! AI думает…", color = YoMuted, fontSize = 11.sp)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Говори — YO! AI слушает")
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                runCatching { speechLauncher.launch(intent) }
                    .onFailure { Toast.makeText(activity, "На устройстве не найден сервис распознавания речи", Toast.LENGTH_LONG).show() }
            }, enabled = !busy) {
                Icon(Icons.Default.Mic, "Голосовой ввод", tint = accent)
            }
            OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.weight(1f), placeholder = { Text("Напиши или надиктуй…") }, maxLines = 4)
            IconButton(onClick = ::send, enabled = draft.isNotBlank() && !busy, modifier = Modifier.size(50.dp).background(accent, CircleShape)) {
                Icon(Icons.Default.Send, "Отправить", tint = YoInk)
            }
        }
        Text(if (autoVoice) "Голосовой ввод доступен · ответы озвучиваются автоматически" else "Голосовой ввод доступен · нажми «Озвучить» для ответа", color = YoMuted, fontSize = 9.sp, modifier = Modifier.padding(start = 8.dp, top = 3.dp))
    }
    if (showChats) AlertDialog(
        onDismissRequest = { showChats = false },
        title = { Text("История диалогов") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = chatSearch,
                    onValueChange = { chatSearch = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Поиск по названию диалога") },
                    leadingIcon = { Icon(Icons.Default.Search, null) }
                )
                chats.filter { it.title.contains(chatSearch, ignoreCase = true) }.forEach { chat ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                activeChatId = chat.id
                                messages = chat.messages
                                YoAiChatRepository.activate(activity, chat.id)
                                showChats = false
                            }
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(if (chat.id == activeChatId) "✓ " + chat.title else chat.title, color = YoWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(chat.messages.count { it.role == "user" }.toString() + " сообщений", color = YoMuted, fontSize = 10.sp)
                            }
                        }
                        IconButton(onClick = {
                            pendingRenameChatId = chat.id
                            renameChatDraft = chat.title
                        }) { Icon(Icons.Default.Edit, "Переименовать диалог", tint = accent) }
                        IconButton(onClick = { pendingDeleteChatId = chat.id }) {
                            Icon(Icons.Default.DeleteOutline, "Удалить диалог", tint = YoMuted)
                        }
                    }
                }
                if (chats.isEmpty()) Text("История пока пуста.", color = YoMuted)
            }
        },
        confirmButton = { TextButton(onClick = { showChats = false }) { Text("Готово", color = accent) } }
    )
    if (pendingRenameChatId != null) AlertDialog(
        onDismissRequest = { pendingRenameChatId = null },
        title = { Text("Переименовать диалог") },
        text = {
            OutlinedTextField(
                value = renameChatDraft,
                onValueChange = { renameChatDraft = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Название") }
            )
        },
        confirmButton = {
            TextButton(onClick = {
                pendingRenameChatId?.let { id -> YoAiChatRepository.rename(activity, id, renameChatDraft) }
                chats = YoAiChatRepository.load(activity)
                pendingRenameChatId = null
            }) { Text("Сохранить", color = accent) }
        },
        dismissButton = { TextButton(onClick = { pendingRenameChatId = null }) { Text("Отмена") } }
    )
    if (pendingDeleteChatId != null) AlertDialog(
        onDismissRequest = { pendingDeleteChatId = null },
        title = { Text("Удалить диалог?") },
        text = { Text("Переписка будет удалена с устройства. Это действие нельзя отменить.") },
        confirmButton = {
            TextButton(onClick = {
                val id = pendingDeleteChatId
                if (id != null) {
                    YoAiChatRepository.delete(activity, id)
                    chats = YoAiChatRepository.load(activity)
                    if (id == activeChatId) {
                        val next = chats.firstOrNull() ?: YoAiChatRepository.create(activity)
                        chats = YoAiChatRepository.load(activity)
                        activeChatId = next.id
                        messages = next.messages
                    }
                }
                pendingDeleteChatId = null
            }) { Text("Удалить", color = Color(0xFFE57373)) }
        },
        dismissButton = { TextButton(onClick = { pendingDeleteChatId = null }) { Text("Отмена", color = accent) } }
    )
    if (showConfig) Dialog(
        onDismissRequest = { showConfig = false },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().background(YoInk)) {
            val wideLayout = maxWidth >= 720.dp
            val tabs = listOf("Подключение", "Поведение", "Память", "Голос", "Платформы")
            val settingsContent: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(end = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (settingsTab) {
                        "Подключение" -> {
                            Text("Профиль подключения", color = accent, fontWeight = FontWeight.SemiBold)
                            Text("Совместимый Chat Completions API. Ключ хранится в зашифрованном профиле Android.", color = YoMuted, fontSize = 12.sp)
                            OutlinedButton(onClick = { profiles = YoAiProfileRepository.load(activity); showProfiles = true }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.AccountCircle, null); Spacer(Modifier.width(8.dp)); Text("Управление профилями · ${profiles.size}")
                            }
                            OutlinedTextField(value = profileNameDraft, onValueChange = { profileNameDraft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Название профиля") }, singleLine = true)
                            OutlinedTextField(value = endpointDraft, onValueChange = { endpointDraft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Адрес API") }, singleLine = true, placeholder = { Text("https://api.openai.com/v1") })
                            OutlinedTextField(value = modelDraft, onValueChange = { modelDraft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Идентификатор модели") }, singleLine = true)
                            OutlinedTextField(value = keyDraft, onValueChange = { keyDraft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("API-ключ") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                            Text("Используй HTTPS и точный идентификатор модели своего провайдера.", color = YoMuted, fontSize = 11.sp)
                            OutlinedButton(
                                onClick = {
                                    if (endpointDraft.isBlank() || modelDraft.isBlank() || keyDraft.isBlank()) {
                                        connectionTestResult = "Заполни адрес API, модель и ключ."
                                    } else {
                                        testingConnection = true
                                        connectionTestResult = "Проверяю подключение…"
                                        scope.launch {
                                            val result = runCatching {
                                                withContext(Dispatchers.IO) {
                                                    YoAiRepository.sendMessage(endpointDraft, modelDraft, keyDraft,
                                                        listOf(YoAiMessage("user", "Ответь одним словом: подключение работает.")))
                                                }
                                            }
                                            connectionTestResult = result.fold(
                                                { "Подключение работает: " + it.take(100) },
                                                { "Ошибка: " + (it.message ?: "не удалось подключиться") }
                                            )
                                            testingConnection = false
                                        }
                                    }
                                },
                                enabled = !testingConnection,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(if (testingConnection) "Проверка…" else "Проверить подключение") }
                            connectionTestResult?.let { Text(it, color = if (it.startsWith("Подключение работает")) Color(0xFF78D6A4) else YoMuted, fontSize = 11.sp) }
                        }
                        "Поведение" -> {
                            Text("Как отвечает YO! AI", color = accent, fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(value = nicknameDraft, onValueChange = { nicknameDraft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Как к тебе обращаться") }, singleLine = true)
                            Text("Стиль общения", color = YoMuted, fontSize = 12.sp)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Естественный", "Дружелюбный", "Деловой").forEach { option -> FilterChip(selected = toneDraft == option, onClick = { toneDraft = option }, label = { Text(option, fontSize = 11.sp) }) }
                            }
                            Text("Подробность ответов", color = YoMuted, fontSize = 12.sp)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Кратко", "Сбалансированно", "Подробно").forEach { option -> FilterChip(selected = verbosityDraft == option, onClick = { verbosityDraft = option }, label = { Text(option, fontSize = 11.sp) }) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text("Креативность модели", color = YoWhite, fontWeight = FontWeight.Medium); Text("Temperature · вариативность ответов", color = YoMuted, fontSize = 10.sp) }
                                Text(String.format(Locale.US, "%.1f", temperatureDraft), color = accent, fontWeight = FontWeight.Bold)
                            }
                            Slider(value = temperatureDraft, onValueChange = { temperatureDraft = it }, valueRange = 0f..2f, steps = 19)
                            OutlinedTextField(value = customInstructionsDraft, onValueChange = { customInstructionsDraft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Дополнительные инструкции") }, minLines = 3, maxLines = 6)
                            OutlinedTextField(value = promptDraft, onValueChange = { promptDraft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Системная инструкция") }, minLines = 4, maxLines = 8)
                        }
                        "Память" -> {
                            Text("Долговременная память", color = accent, fontWeight = FontWeight.SemiBold)
                            Text("Добавляй устойчивые факты и предпочтения для новых диалогов. Не сохраняй здесь пароли и секретные ключи.", color = YoMuted, fontSize = 12.sp)
                            OutlinedTextField(value = memoryDraft, onValueChange = { memoryDraft = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp), label = { Text("Память YO! AI") }, minLines = 7, maxLines = 14)
                        }
                        "Голос" -> {
                            Text("Голос и речь", color = accent, fontWeight = FontWeight.SemiBold)
                            Text("Голосовой ввод зависит от сервиса распознавания речи на устройстве. Озвучивание использует системный синтез речи Android.", color = YoMuted, fontSize = 12.sp)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(YoInk).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text("Автоматически озвучивать ответы", color = YoWhite, fontSize = 13.sp, fontWeight = FontWeight.Medium); Text("Произносить ответ после получения.", color = YoMuted, fontSize = 11.sp) }
                                Switch(checked = autoVoice, onCheckedChange = { autoVoice = it; prefs.edit().putBoolean("voice_auto", it).apply() })
                            }
                            Text("Для ручного чтения используй кнопку «Озвучить» под сообщением.", color = YoMuted, fontSize = 11.sp)
                        }
                        else -> {
                            Text("YO! AI на разных устройствах", color = accent, fontWeight = FontWeight.SemiBold)
                            Text("YO! OS остаётся нативным Android-лаунчером. Для других систем подготовлена отдельная адаптивная веб-версия, которую можно открыть в браузере и установить как PWA.", color = YoWhite, fontSize = 13.sp, lineHeight = 19.sp)
                            listOf("Android" to "Нативное приложение и веб-версия в браузере.", "iPhone и iPad" to "Веб-версия через Safari; можно добавить на экран «Домой».", "Windows и macOS" to "Веб-версия в современном браузере; установка зависит от браузера.", "Linux и другие системы" to "Веб-версия в браузере с поддержкой современных стандартов.").forEach { (name, detail) ->
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(YoInk).padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(name, color = YoWhite, fontWeight = FontWeight.SemiBold); Text(detail, color = YoMuted, fontSize = 11.sp, lineHeight = 16.sp) }
                            }
                            Text("Профиль и история веб-версии хранятся локально в браузере и не синхронизируются между устройствами. Нужен интернет и API-провайдер, разрешающий запросы из браузера (CORS).", color = YoMuted, fontSize = 11.sp, lineHeight = 16.sp)
                            Text("Запуск установленных Android-приложений, системные виджеты и доступ к уведомлениям доступны только в Android-приложении.", color = YoMuted, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                    }
                }
            }
            Column(Modifier.fillMaxSize().padding(if (wideLayout) 24.dp else 10.dp).clip(RoundedCornerShape(22.dp)).background(YoPanel).border(1.dp, YoBorder, RoundedCornerShape(22.dp)).padding(if (wideLayout) 22.dp else 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("YO! AI", color = YoWhite, fontSize = 21.sp, fontWeight = FontWeight.Bold); Text("НАСТРОЙКИ ПОМОЩНИКА", color = YoMuted, fontSize = 9.sp, letterSpacing = 1.sp) }
                    IconButton(onClick = { showConfig = false }) { Icon(Icons.Default.Close, "Закрыть", tint = YoMuted) }
                }
                Spacer(Modifier.height(12.dp))
                if (wideLayout) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Column(Modifier.width(176.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            tabs.forEach { tab ->
                                val selected = settingsTab == tab
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(if (selected) accent.copy(alpha = .16f) else Color.Transparent).clickable { settingsTab = tab }.padding(horizontal = 10.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (selected) accent else YoMuted)); Spacer(Modifier.width(9.dp))
                                    Text(tab, color = if (selected) accent else YoWhite, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                                }
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxHeight()) { settingsContent() }
                    }
                } else {
                    Column(Modifier.weight(1f).fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            tabs.forEach { tab -> FilterChip(selected = settingsTab == tab, onClick = { settingsTab = tab }, label = { Text(tab, fontSize = 11.sp) }) }
                        }
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.weight(1f).fillMaxWidth()) { settingsContent() }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showConfig = false }) { Text("Отмена", color = YoMuted) }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        endpoint = endpointDraft.trim().ifBlank { "https://api.openai.com/v1" }
                        model = modelDraft.trim(); apiKey = keyDraft.trim()
                        profileName = profileNameDraft.trim().ifBlank { "Основной" }
                        if (activeProfileId.isBlank()) activeProfileId = java.util.UUID.randomUUID().toString()
                        YoAiProfileRepository.save(activity, YoAiProfile(activeProfileId, profileName, endpoint, model, apiKey))
                        profiles = YoAiProfileRepository.load(activity)
                        systemPrompt = promptDraft.trim(); memory = memoryDraft.trim()
                        aiTone = toneDraft; aiVerbosity = verbosityDraft
                        aiTemperature = temperatureDraft.coerceIn(0f, 2f)
                        aiCustomInstructions = customInstructionsDraft.trim(); aiNickname = nicknameDraft.trim()
                        prefs.edit().putString("endpoint", endpoint).putString("model", model).putString("ai_tone", aiTone).putString("ai_verbosity", aiVerbosity).putFloat("ai_temperature", aiTemperature).putString("ai_custom_instructions", aiCustomInstructions).putString("ai_nickname", aiNickname).apply()
                        YoAiRepository.saveApiKey(activity, apiKey); YoAiRepository.saveSystemPrompt(activity, systemPrompt); YoAiRepository.saveMemory(activity, memory)
                        showConfig = false
                    }) { Text("Сохранить") }
                }
            }
        }
    }
    if (showProfiles) AlertDialog(
        onDismissRequest = { showProfiles = false },
        title = { Text("Профили YO! AI") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("У каждого профиля свои API-адрес, модель и зашифрованный ключ.", color = YoMuted, fontSize = 11.sp)
                profiles.forEach { profile ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val selected = YoAiProfileRepository.activate(activity, profile.id)
                                if (selected != null) {
                                    activeProfileId = selected.id
                                    profileName = selected.name
                                    endpoint = selected.endpoint
                                    model = selected.model
                                    apiKey = selected.apiKey
                                    prefs.edit().putString("endpoint", endpoint).putString("model", model).apply()
                                    YoAiRepository.saveApiKey(activity, apiKey)
                                }
                                showProfiles = false
                            }
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(if (profile.id == activeProfileId) "✓ " + profile.name else profile.name, color = YoWhite)
                                Text(profile.model.ifBlank { "Модель не указана" }, color = YoMuted, fontSize = 10.sp)
                            }
                        }
                        IconButton(onClick = {
                            YoAiProfileRepository.delete(activity, profile.id)
                            profiles = YoAiProfileRepository.load(activity)
                            if (profile.id == activeProfileId) {
                                activeProfileId = ""
                                profileName = "Основной"
                                endpoint = "https://api.openai.com/v1"
                                model = ""
                                apiKey = ""
                                prefs.edit().putString("endpoint", endpoint).putString("model", "").apply()
                                YoAiRepository.saveApiKey(activity, "")
                            }
                        }) { Icon(Icons.Default.DeleteOutline, "Удалить профиль", tint = YoMuted) }
                    }
                }
                if (profiles.isEmpty()) Text("Профилей пока нет. Создай первый через настройки.", color = YoMuted)
            }
        },
        confirmButton = { TextButton(onClick = { showProfiles = false }) { Text("Готово", color = accent) } },
        dismissButton = { TextButton(onClick = {
            endpointDraft = endpoint; modelDraft = model; keyDraft = apiKey
            activeProfileId = ""; promptDraft = systemPrompt; memoryDraft = memory; profileNameDraft = "Новый профиль"; showProfiles = false; showConfig = true
        }) { Text("Добавить профиль", color = accent) } }
    )
}

@Composable
private fun SettingsScreen(
 activity:LauncherActivity, accent:Color, columns:Int, homeColumns:Int, backgroundStyle:Int,
 interfaceScale:Float, wallpaperUri:String?, animationsEnabled:Boolean, categories:List<Category>,
 manager:CategoryManager, widgetIds:List<Int>, onAddWidget:()->Unit, onRemoveWidget:(Int)->Unit,
 onGestures:()->Unit, onVersionHistory:()->Unit, onBackupRestored:()->Unit, onAccent:(Int)->Unit, onColumns:(Int)->Unit,
 onHomeColumns:(Int)->Unit, onBackgroundStyle:(Int)->Unit, onInterfaceScale:(Float)->Unit,
 onWallpaper:(String?)->Unit, onAnimationsEnabled:(Boolean)->Unit,
 onCategories:(List<Category>)->Unit, onBack:()->Unit
) {
 val exportLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
  if(uri!=null) runCatching { activity.contentResolver.openOutputStream(uri)?.use{it.write(AppBackupManager.exportJson(activity).toByteArray())}; Toast.makeText(activity,"Копия экспортирована",Toast.LENGTH_SHORT).show() }
   .onFailure{Toast.makeText(activity,"Ошибка экспорта",Toast.LENGTH_SHORT).show()}
 }
 val wallpaperPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  if(uri!=null) runCatching { activity.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION); onWallpaper(uri.toString()) }
   .onFailure{Toast.makeText(activity,"Не удалось сохранить доступ к изображению",Toast.LENGTH_SHORT).show()}
 }
 val importLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  if(uri!=null) runCatching { val json=activity.contentResolver.openInputStream(uri)?.bufferedReader()?.use{it.readText()} ?: error("Файл недоступен"); onCategories(AppBackupManager.restore(activity,json,manager)); onBackupRestored(); Toast.makeText(activity,"Копия восстановлена",Toast.LENGTH_SHORT).show() }
   .onFailure{Toast.makeText(activity,"Ошибка восстановления: "+(it.message ?: "неверный файл"),Toast.LENGTH_LONG).show()}
 }
 var city by remember{mutableStateOf(activity.getSharedPreferences("yo_weather",Context.MODE_PRIVATE).getString("city","") ?: "")}
 var releases by remember{mutableStateOf<List<YoRelease>>(emptyList())}
 var checkingUpdates by remember{mutableStateOf(false)}
 var updateError by remember{mutableStateOf<String?>(null)}
 val updatePrefs=remember{activity.getSharedPreferences("yo_launcher",Context.MODE_PRIVATE)}
 val installedCode=remember{UpdateRepository.currentVersionCode(activity)}
 var downloadId by remember{mutableStateOf(updatePrefs.getLong("yo_update_download_id",-1L).takeIf{it>0 && updatePrefs.getInt("yo_update_download_version_code",-1)>installedCode})}
 val updateScope=rememberCoroutineScope()
 fun checkUpdates(){updateScope.launch{
  checkingUpdates=true; updateError=null
  try{releases=withContext(Dispatchers.IO){UpdateRepository.fetchReleases()}; if(releases.isEmpty()) updateError="Не удалось найти опубликованные APK-релизы."}
  catch(e:Exception){updateError=e.message ?: "Не удалось проверить обновления."}
  finally{checkingUpdates=false}
 }}
 LaunchedEffect(Unit){checkUpdates()}
 val availableUpdate=releases.firstOrNull{it.versionCode>installedCode}

 val palette=listOf(0xFF9B83D5.toInt(),0xFFFFA33A.toInt(),0xFF22D3EE.toInt(),0xFFA3E635.toInt(),0xFFE879F9.toInt(),0xFF60A5FA.toInt(),0xFF34D399.toInt(),0xFFF4F0E9.toInt())
 val selected=accent.toArgb()
 LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(top=10.dp,bottom=28.dp)){
  item{Row(verticalAlignment=Alignment.CenterVertically){
   IconButton(onClick=onBack){Icon(Icons.Default.ArrowBack,"Назад",tint=accent)}
   Column(Modifier.weight(1f)){Text("НАСТРОЙКИ",color=YoWhite,fontSize=22.sp,fontWeight=FontWeight.Bold);Text("Персонализация и система",color=YoMuted,fontSize=11.sp)}
   Text("v" + UpdateRepository.currentVersionName(activity),color=accent,fontWeight=FontWeight.Bold)
  }}
  item{SettingsSection("Цвет интерфейса","Основной акцент кнопок, выделений и декоративных элементов.",accent){
   Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha=.14f)).padding(12.dp),verticalAlignment=Alignment.CenterVertically){
    Box(Modifier.size(34.dp).background(accent,CircleShape));Spacer(Modifier.width(10.dp))
    Column(Modifier.weight(1f)){Text("Текущий акцент",color=YoWhite,fontWeight=FontWeight.SemiBold);Text("#"+String.format("%06X",0xFFFFFF and selected),color=YoMuted,fontSize=10.sp)}
    Icon(Icons.Default.CheckCircle,null,tint=accent)
   }
   palette.chunked(4).forEach{row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)){row.forEach{v->Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(11.dp)).background(Color(v)).border(if(selected==v)3.dp else 1.dp,if(selected==v)YoWhite else YoBorder,RoundedCornerShape(11.dp)).clickable{onAccent(v)},contentAlignment=Alignment.Center){if(selected==v)Icon(Icons.Default.Check,null,tint=Color.Black)}};repeat(4-row.size){Spacer(Modifier.weight(1f))}};Spacer(Modifier.height(7.dp))}
  }}
  item{SettingsSection("Сетка приложений","Количество столбцов в библиотеке и на рабочем столе.",accent){
   Text("Библиотека",color=YoWhite);Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){(1..5).forEach{n->FilterChip(selected=columns==n,onClick={onColumns(n)},label={Text(n.toString())})}}
   Text("Рабочий стол",color=YoWhite);Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){(1..5).forEach{n->FilterChip(selected=homeColumns==n,onClick={onHomeColumns(n)},label={Text(n.toString())})}}
  }}
  item{SettingsSection("Размер интерфейса","Масштаб элементов и текста.",accent){Text((interfaceScale*100).toInt().toString()+"%",color=YoWhite,fontSize=20.sp);Slider(value=interfaceScale,onValueChange=onInterfaceScale,valueRange=.85f..1.15f,steps=5)}}
  item{SettingsSection("Обои","Изображение из галереи или стандартный фон.",accent){Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick={wallpaperPicker.launch(arrayOf("image/*"))}){Text(if(wallpaperUri.isNullOrBlank())"Выбрать" else "Изменить")};if(!wallpaperUri.isNullOrBlank())OutlinedButton(onClick={onWallpaper(null)}){Text("Убрать")}}}}
  item{SettingsSection("Фон системы","Выбери атмосферу рабочего пространства.",accent){
   val options=listOf(Triple(0,"VOID",Color(0xFF08090D)),Triple(1,"EMBER",Color(0xFF100D0C)),Triple(2,"ECLIPSE",Color(0xFF080D16)))
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)){options.forEach{(v,name,c)->Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(c).border(if(backgroundStyle==v)2.dp else 1.dp,if(backgroundStyle==v)accent else YoBorder,RoundedCornerShape(10.dp)).clickable{onBackgroundStyle(v)}.padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally){Box(Modifier.size(22.dp).background(if(v==0)accent else if(v==1)Color(0xFFFF9B61) else Color(0xFF70B9FF),CircleShape));Text(name,color=YoWhite,fontSize=9.sp);if(backgroundStyle==v)Text("ВЫБРАН",color=accent,fontSize=8.sp)}}}
  }}
  item{SettingsSection("Анимации","Эффекты частиц и движение фона.",accent){Row(verticalAlignment=Alignment.CenterVertically){Text(if(animationsEnabled)"Включены" else "Выключены",color=YoWhite,modifier=Modifier.weight(1f));Switch(checked=animationsEnabled,onCheckedChange=onAnimationsEnabled)}}}
  item{SettingsSection("Android-виджеты","Добавление и управление системными виджетами.",accent){Text("Подключено: "+widgetIds.size,color=YoMuted);Button(onClick=onAddWidget,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Add,null);Text("Добавить виджет")};widgetIds.forEachIndexed{i,id->Row(verticalAlignment=Alignment.CenterVertically){Text("Виджет "+(i+1),color=YoWhite,modifier=Modifier.weight(1f));TextButton(onClick={onRemoveWidget(id)}){Text("Удалить")}}}}}
  item{SettingsSection("Погода","Город погодного модуля. Геолокация не используется.",accent){OutlinedTextField(value=city,onValueChange={city=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Город")});Button(onClick={activity.getSharedPreferences("yo_weather",Context.MODE_PRIVATE).edit().putString("city",city.trim()).apply();Toast.makeText(activity,"Город сохранён",Toast.LENGTH_SHORT).show()},enabled=city.isNotBlank()){Text("Сохранить")}}}
  item{SettingsSection("Резервная копия","Категории, рабочее пространство, жесты и оформление. Android-виджеты и разрешения не переносятся.",accent){Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick={exportLauncher.launch("yo-os-backup.json")}){Text("Экспорт")};OutlinedButton(onClick={importLauncher.launch(arrayOf("application/json","*/*"))}){Text("Импорт")}}}}
  item{SettingsSection("Обновление системы","Проверка и установка новой версии. Подробности изменений — в истории версий.",accent){
   Row(verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f)){
     Text("Установлена " + UpdateRepository.currentVersionName(activity),color=YoWhite,fontSize=12.sp)
     Text(if(checkingUpdates) "Проверяю наличие обновлений…" else "Проверка доступных версий",color=YoMuted,fontSize=10.sp)
    }
    TextButton(onClick=::checkUpdates,enabled=!checkingUpdates){Text(if(checkingUpdates) "…" else "Проверить")}
   }
   if(checkingUpdates)LinearProgressIndicator(Modifier.fillMaxWidth(),color=accent)
   updateError?.let{Text(it,color=YoMuted,fontSize=11.sp)}
   if(availableUpdate!=null){
    Text("Доступна YO! OS " + (availableUpdate.versionName ?: "новая версия"),color=accent,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
    Button(onClick={
     runCatching{
      val id=UpdateRepository.enqueueDownload(activity,availableUpdate)
      downloadId=id
      updatePrefs.edit().putLong("yo_update_download_id",id).putInt("yo_update_download_version_code",availableUpdate.versionCode).apply()
      Toast.makeText(activity,"Загрузка началась. После уведомления нажми «Установить APK».",Toast.LENGTH_LONG).show()
     }.onFailure{Toast.makeText(activity,"Ошибка загрузки: "+(it.message ?: "неизвестная ошибка"),Toast.LENGTH_LONG).show()}
    },modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Download,null);Text("Скачать обновление")}
   } else if(!checkingUpdates && updateError==null && releases.isNotEmpty()) {
    Text("Установлена последняя опубликованная версия.",color=YoWhite,fontSize=11.sp)
   }
   if(downloadId!=null)OutlinedButton(onClick={UpdateRepository.openDownloadedInstaller(activity,downloadId!!)},modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.InstallMobile,null);Text("Установить APK")}
  }}
  item{SettingsSection("История версий","Список опубликованных версий и изменений YO! OS.",accent){
   OutlinedButton(onClick=onVersionHistory,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.History,null);Text("Открыть историю версий")}
  }}
  item{SettingsSection("Доступы Android","Для музыкального управления и ленты уведомлений используются системные разрешения.",accent){OutlinedButton(onClick={activity.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))},modifier=Modifier.fillMaxWidth()){Text("Доступ к уведомлениям")}}}
  item{Text("YO! OS · PERSONAL SYSTEM",color=YoMuted,fontSize=9.sp,modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Center)}
 }
}
@Composable
private fun VersionHistoryScreen(
    activity: LauncherActivity,
    accent: Color,
    onBack: () -> Unit
) {
    var releases by remember { mutableStateOf<List<YoRelease>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            releases = withContext(Dispatchers.IO) { UpdateRepository.fetchReleases() }
        } catch (e: Exception) {
            error = e.message ?: "Не удалось загрузить историю версий."
        } finally {
            loading = false
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp, bottom = 12.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = accent) }
            Column(Modifier.weight(1f)) {
                Text("ИСТОРИЯ ВЕРСИЙ", color = YoWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Опубликованные релизы YO! OS", color = YoMuted, fontSize = 11.sp)
            }
            Text("v" + UpdateRepository.currentVersionName(activity), color = accent, fontWeight = FontWeight.Bold)
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = accent)
            }
            error != null -> Text(error!!, color = YoMuted, fontSize = 12.sp)
            releases.isEmpty() -> Text("История версий пока недоступна.", color = YoMuted, fontSize = 12.sp)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(releases, key = { it.versionCode }) { release ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                            .background(YoPanel).border(1.dp, YoBorder, RoundedCornerShape(15.dp)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                release.versionName?.let { "YO! OS $it" } ?: release.title,
                                color = YoWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text("build " + release.versionCode, color = accent, fontSize = 10.sp)
                        }
                        if (release.notes.isNotBlank()) Text(release.notes, color = YoMuted, fontSize = 11.sp, lineHeight = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title:String,description:String,accent:Color,content:@Composable ()->Unit){
 Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(YoPanel.copy(alpha=.97f)).border(1.dp,YoBorder,RoundedCornerShape(17.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
  Text(title,color=accent,fontSize=15.sp,fontWeight=FontWeight.SemiBold);Text(description,color=YoMuted,fontSize=10.sp,lineHeight=14.sp);content()
 }
}

private fun categoryVisualKey(category: Category): String {
    if (category.iconKey != "folder") return category.iconKey
    return when (category.name.lowercase(Locale.getDefault())) {
        "банки" -> "bank"
        "мессенджеры" -> "chat"
        "музыка" -> "music"
        "маркетплейсы" -> "cart"
        "поиск" -> "search"
        "работа" -> "work"
        "развлечения" -> "games"
        "инструменты" -> "tools"
        "жизнь" -> "favorite"
        else -> "folder"
    }
}

private fun categoryIcon(key: String): ImageVector =
    when (key) {
        "bank" -> Icons.Default.AccountBalance
        "chat" -> Icons.Default.Chat
        "music" -> Icons.Default.MusicNote
        "cart" -> Icons.Default.ShoppingCart
        "search" -> Icons.Default.Search
        "work" -> Icons.Default.Work
        "games" -> Icons.Default.SportsEsports
        "tools" -> Icons.Default.Build
        "favorite" -> Icons.Default.Favorite
        else -> Icons.Default.Folder
    }