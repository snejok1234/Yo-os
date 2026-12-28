package com.yo.os

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.text.SimpleDateFormat
import java.util.*

private val YoInk = Color(0xFF08090D)
private val YoPanel = Color(0xFF12131A)
private val YoBorder = Color(0xFF34303A)
private val YoPurple = Color(0xFF9B83D5)
private val YoOrange = Color(0xFFFFA33A)
private val YoGold = Color(0xFFFFC66D)
private val YoWhite = Color(0xFFF4F0E9)
private val YoMuted = Color(0xFF89838A)

class LauncherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { YoLauncherTheme(this) }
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

private enum class Screen { Home, Search, Categories, AppLibrary, CategoryContents, Settings }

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
    var accentArgb by remember { mutableIntStateOf(
        activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
            .getInt("accent", 0xFFA855F7.toInt())
    ) }
    var columns by remember { mutableIntStateOf(
        activity.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
            .getInt("columns", 2).coerceIn(2, 4)
    ) }
    var appCatalogRevision by remember { mutableIntStateOf(0) }
    val apps = remember(appCatalogRevision) { activity.loadApps() }
    val manager = remember { CategoryManager(activity) }
    var categories by remember { mutableStateOf(manager.load(apps)) }
    var editMode by remember { mutableStateOf(false) }
    var selectedPage by remember { mutableIntStateOf(0) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }

    fun persist(next: List<Category>) {
        categories = next
        manager.save(next)
    }

    BackHandler(enabled = screen != Screen.Home) {
        if (screen == Screen.CategoryContents) {
            val category = categories.firstOrNull { it.id == selectedCategoryId }
            if (category?.parentId != null) selectedCategoryId = category.parentId
            else screen = Screen.Home
        } else {
            screen = Screen.Home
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
        Box(Modifier.fillMaxSize().background(YoInk)) {
            TechnicalBackground(Color(accentArgb))
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    when (screen) {
                        Screen.Home -> HomeCategories(
                            activity, apps, categories, columns, selectedPage, editMode,
                            accent = Color(accentArgb),
                            onPage = { selectedPage = it.coerceAtLeast(0) },
                            onEdit = { editMode = it },
                            onCategories = { persist(it) },
                            onAddPage = {
                                val maxPage = (categories.maxOfOrNull { it.page } ?: 0) + 1
                                selectedPage = maxPage
                            },
                            onCategoriesScreen = { screen = Screen.Categories },
                            onSettings = { screen = Screen.Settings },
                            onOpenCategory = {
                                selectedCategoryId = it
                                screen = Screen.CategoryContents
                            }
                        )
                        Screen.Search -> SearchScreen(activity, apps)
                        Screen.Categories -> CategorySettings(
                            apps, categories, manager,
                            onBack = { screen = Screen.Home },
                            onCategories = { persist(it) },
                            onOpenSearch = { screen = Screen.Search },
                            onOpenAppLibrary = { screen = Screen.AppLibrary }
                        )
                        Screen.AppLibrary -> AppLibraryScreen(
                            apps = apps,
                            categories = categories,
                            onBack = { screen = Screen.Categories },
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
                            categories = categories,
                            manager = manager,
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
                            onCategories = { persist(it) },
                            onBack = { screen = Screen.Home }
                        )
                    }
                }
                if (screen == Screen.Home) {
                    FloatingActionButton(
                        onClick = { screen = Screen.Search },
                        modifier = Modifier.align(Alignment.End).padding(end = 20.dp, bottom = 22.dp),
                        containerColor = YoGold,
                        contentColor = YoInk,
                        shape = CircleShape
                    ) {
                        Icon(Icons.Default.Search, contentDescription = "Поиск")
                    }
                }
            }
        }
    }
}

@Composable
private fun TechnicalBackground(accent: Color) {
    val transition = rememberInfiniteTransition(label = "spark-field")
    val drift by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "spark-drift"
    )
    Canvas(Modifier.fillMaxSize()) {
        // Very subtle celestial grid, almost lost in the darkness.
        val step = 52f
        var x = 0f
        while (x < size.width) {
            drawLine(Color(0xFF211D20).copy(alpha = 0.38f), Offset(x, 0f), Offset(x, size.height), 0.5f)
            x += step
        }
        // A deterministic field of drifting amber sparks.
        for (i in 0 until 34) {
            val seedX = ((i * 73) % 997) / 997f
            val seedY = ((i * 137) % 991) / 991f
            val y = (seedY + drift * (0.12f + (i % 4) * 0.035f)) % 1f
            val pulse = 0.35f + 0.65f * kotlin.math.abs(kotlin.math.sin((drift * 6.283f) + i))
            val radius = if (i % 7 == 0) 2.2f else 0.9f + (i % 3) * 0.35f
            drawCircle(
                color = if (i % 5 == 0) YoGold.copy(alpha = 0.72f * pulse) else YoOrange.copy(alpha = 0.48f * pulse),
                radius = radius,
                center = Offset(seedX * size.width, y * size.height)
            )
            if (i % 7 == 0) {
                val center = Offset(seedX * size.width, y * size.height)
                drawLine(YoGold.copy(alpha = 0.24f * pulse), Offset(center.x - 5f, center.y), Offset(center.x + 5f, center.y), 0.8f)
                drawLine(YoGold.copy(alpha = 0.24f * pulse), Offset(center.x, center.y - 5f), Offset(center.x, center.y + 5f), 0.8f)
            }
        }
        drawLine(YoGold.copy(alpha = 0.75f), Offset(0f, 0f), Offset(46f, 0f), 2f)
        drawLine(YoOrange.copy(alpha = 0.7f), Offset(size.width - 46f, size.height), Offset(size.width, size.height), 2f)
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
    onPage: (Int) -> Unit,
    onEdit: (Boolean) -> Unit,
    onCategories: (List<Category>) -> Unit,
    onAddPage: () -> Unit,
    onCategoriesScreen: () -> Unit,
    onSettings: () -> Unit,
    onOpenCategory: (String) -> Unit
) {
    val rootVisible = categories.filter {
        !it.hidden && it.parentId == null && it.page == selectedPage
    }.sortedWith(compareByDescending<Category> { it.pinned }.thenBy { it.order })
    val maxPage = (categories.maxOfOrNull { it.page } ?: 0)
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            now.longValue = System.currentTimeMillis()
            kotlinx.coroutines.delay(30_000)
        }
    }

    val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now.longValue))
    val date = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(now.longValue))

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("YO! / SYSTEM", color = YoGold, fontWeight = FontWeight.Black, fontSize = 12.sp, letterSpacing = 2.6.sp)
                Text(time, color = YoWhite, fontWeight = FontWeight.Light, fontSize = 36.sp, letterSpacing = (-1).sp)
                Text(date.uppercase(Locale.getDefault()), color = YoMuted, fontSize = 9.sp, letterSpacing = 1.2.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("✦  ENERGY ACTIVE", color = YoGold, fontSize = 9.sp, letterSpacing = 1.sp)
                Text(if (editMode) "РЕДАКТИРОВАНИЕ" else "SYSTEM ONLINE", color = if (editMode) YoOrange else YoMuted, fontSize = 9.sp)
                Text("YO! OS  /  BUILD 1.4", color = YoGold.copy(alpha = 0.92f), fontSize = 8.sp, letterSpacing = 1.1.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, "Настройки", tint = YoGold)
                    }
                    TextButton(onClick = { onEdit(!editMode) }) {
                        Text(if (editMode) "ГОТОВО" else "ИЗМЕНИТЬ", color = if (editMode) YoOrange else YoGold)
                    }
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        val coreTransition = rememberInfiniteTransition(label = "energy-core")
        val corePulse by coreTransition.animateFloat(
            initialValue = 0.82f, targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "core-pulse"
        )
        Row(
            Modifier.fillMaxWidth().height(84.dp)
                .background(Color(0xFF141217).copy(alpha = 0.96f), RoundedCornerShape(13.dp))
                .border(1.dp, YoGold.copy(alpha = 0.38f), RoundedCornerShape(13.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(Modifier.size(66.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * 0.36f
                drawCircle(YoOrange.copy(alpha = 0.08f), radius = radius * 1.8f * corePulse, center = c)
                drawCircle(YoGold.copy(alpha = 0.22f), radius = radius * 1.35f, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f))
                drawCircle(YoOrange.copy(alpha = 0.55f), radius = radius, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4f))
                drawCircle(YoGold.copy(alpha = 0.95f), radius = radius * 0.36f * corePulse, center = c)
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
                Text("ENERGY CORE", color = YoGold, fontSize = 9.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text("Ядро Искры", color = YoWhite, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("СИСТЕМА АКТИВНА  •  ЭНЕРГИЯ СТАБИЛЬНА", color = YoMuted, fontSize = 6.sp, letterSpacing = 0.35.sp)
            }
            Text("✦", color = YoGold.copy(alpha = 0.85f), fontSize = 22.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("SYSTEM MODULES", color = YoGold, fontSize = 9.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("MODULES", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.sp)
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onPage(selectedPage - 1) }, enabled = selectedPage > 0) {
                Icon(Icons.Default.ArrowBack, "Предыдущая страница")
            }
            Text("SECTOR  /  ${(selectedPage + 1).toString().padStart(2, '0')}", color = YoMuted, fontSize = 9.sp, letterSpacing = 1.3.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = { onPage(selectedPage + 1) }, enabled = selectedPage < maxPage) {
                Icon(Icons.Default.ArrowForward, "Следующая страница")
            }
            if (editMode) {
                IconButton(onClick = onAddPage) { Icon(Icons.Default.Add, "Добавить страницу", tint = YoOrange) }
                TextButton(onClick = onCategoriesScreen) { Text("КАТЕГОРИИ", color = accent) }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                rootVisible,
                key = { it.id },
                span = { GridItemSpan(it.size.coerceIn(1, columns)) }
            ) { category ->
                val categoryApps = apps.filter { it.packageName in category.appPackages }
                val children = categories.filter { it.parentId == category.id && !it.hidden }
                    .sortedBy { it.order }
                CategoryCard(
                    category, categoryApps, children,
                    editMode, accent, activity,
                    onOpenCategory = onOpenCategory,
                    onMove = { offset ->
                        val visible = rootVisible
                        val index = visible.indexOfFirst { it.id == category.id }
                        val target = index + offset
                        if (target in visible.indices) {
                            val list = visible.toMutableList()
                            list.add(target, list.removeAt(index))
                            val replacements = categories.toMutableList()
                            list.forEachIndexed { order, item ->
                                val original = replacements.indexOfFirst { it.id == item.id }
                                replacements[original] = item.copy(order = order)
                            }
                            onCategories(replacements)
                        }
                    },
                    onResize = { size ->
                        onCategories(categories.map {
                            if (it.id == category.id) it.copy(size = (it.size + size).coerceIn(1, 3))
                            else it
                        })
                    },
                    onPageMove = { page ->
                        onCategories(categories.map {
                            if (it.id == category.id) it.copy(page = page.coerceAtLeast(0))
                            else it
                        })
                    }
                )
            }
        }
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
    onPageMove: (Int) -> Unit
) {
    var dragDelta by remember(category.id) { mutableFloatStateOf(0f) }
    val categoryColor = Color(category.color)
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth()
            .height(if (category.size > 1) 158.dp else 132.dp)
            .background(Color(0xFF111117).copy(alpha = 0.97f), shape)
            .border(1.dp, categoryColor.copy(alpha = if (editMode) 0.82f else 0.42f), shape)
            .pointerInput(category.id, editMode) {
                if (editMode) detectHorizontalDragGestures(
                    onDragStart = { dragDelta = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragDelta += dragAmount },
                    onDragEnd = {
                        if (dragDelta > 80) onMove(1)
                        if (dragDelta < -80) onMove(-1)
                    }
                )
            }
            .clickable(enabled = !editMode) { onOpenCategory(category.id) }
            .padding(9.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(31.dp).background(categoryColor.copy(alpha = 0.13f), RoundedCornerShape(9.dp))
                    .border(1.dp, categoryColor.copy(alpha = 0.28f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center
            ) {
                CategoryEmblem(category.iconKey, categoryColor, Modifier.size(28.dp))
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(category.name.uppercase(Locale.getDefault()), color = YoWhite,
                    fontWeight = FontWeight.Bold, fontSize = 9.sp, letterSpacing = 0.65.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (children.isNotEmpty()) "MODULE  •  ${children.size} SUB" else "SYSTEM MODULE",
                    color = YoMuted, fontSize = 7.sp, letterSpacing = 0.65.sp)
            }
            if (category.pinned) {
                Icon(Icons.Default.Star, "Закреплено", tint = YoGold, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(apps.size.toString().padStart(2, '0'), color = YoGold,
                fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(
            androidx.compose.ui.graphics.Brush.horizontalGradient(
                listOf(categoryColor.copy(alpha = 0.55f), YoBorder.copy(alpha = 0.35f), Color.Transparent)
            )
        ))
        Spacer(Modifier.height(6.dp))
        if (apps.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.height(34.dp)) {
                apps.take(5).forEach { app ->
                    Column(
                        Modifier.width(38.dp).clickable { activity.launchApp(app.packageName) },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AndroidAppIcon(app, 25.dp)
                        Spacer(Modifier.height(3.dp))
                        Text(app.label, color = YoWhite.copy(alpha = 0.88f), fontSize = 7.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (apps.size > 5) {
                    Box(Modifier.size(34.dp).background(YoGold.copy(alpha = 0.09f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text("+${apps.size - 5}", color = YoGold, fontSize = 9.sp)
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(42.dp)) {
                Icon(Icons.Default.FolderOpen, null, tint = YoMuted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Нет приложений", color = YoMuted, fontSize = 8.sp)
            }
        }
        if (children.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                children.take(2).forEach { child ->
                    Text(child.name, color = categoryColor, fontSize = 7.sp,
                        modifier = Modifier.background(categoryColor.copy(alpha = 0.10f), RoundedCornerShape(5.dp))
                            .clickable(enabled = !editMode) { onOpenCategory(child.id) }
                            .padding(horizontal = 6.dp, vertical = 4.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                if (children.size > 2) Text("+${children.size - 2}", color = YoMuted, fontSize = 7.sp,
                    modifier = Modifier.padding(vertical = 4.dp))
            }
        }
        if (editMode) {
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onMove(-1) }, modifier = Modifier.size(27.dp)) {
                    Icon(Icons.Default.ArrowBack, "Переместить влево", tint = accent, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = { onMove(1) }, modifier = Modifier.size(27.dp)) {
                    Icon(Icons.Default.ArrowForward, "Переместить вправо", tint = accent, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.weight(1f))
                Text("SIZE", color = YoMuted, fontSize = 7.sp, letterSpacing = 1.sp)
                IconButton(onClick = { onResize(-1) }, modifier = Modifier.size(27.dp)) {
                    Icon(Icons.Default.Remove, "Уменьшить", tint = YoMuted, modifier = Modifier.size(16.dp))
                }
                Text("${category.size}", color = YoWhite, fontSize = 9.sp)
                IconButton(onClick = { onResize(1) }, modifier = Modifier.size(27.dp)) {
                    Icon(Icons.Default.Add, "Увеличить", tint = categoryColor, modifier = Modifier.size(16.dp))
                }
            }
        }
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
private fun AppLibraryScreen(
    apps: List<Launchable>,
    categories: List<Category>,
    onBack: () -> Unit,
    onCategories: (List<Category>) -> Unit,
    onRefresh: () -> Unit,
    onLaunch: (String) -> Unit,
    onAppInfo: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedApp by remember { mutableStateOf<Launchable?>(null) }
    var filter by remember { mutableStateOf("ВСЕ") }
    val filtered = remember(apps, query, filter) {
        val base = when (filter) {
            "ЗАПУСК" -> apps.filter { it.canLaunch }
            "СИСТЕМНЫЕ" -> apps.filter { it.isSystem }
            "БЕЗ ИКОНКИ" -> apps.filter { !it.canLaunch }
            else -> apps
        }
        if (query.isBlank()) base
        else base.filter { it.label.contains(query.trim(), ignoreCase = true) ||
            it.packageName.contains(query.trim(), ignoreCase = true) }
    }
    val assignedCount = apps.count { app -> categories.any { app.packageName in it.appPackages } }

    Column(Modifier.fillMaxSize().padding(horizontal = 15.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoGold) }
            Column(Modifier.weight(1f)) {
                Text("YO! / APPLICATION DATABASE", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.5.sp)
                Text("ВСЕ ПРИЛОЖЕНИЯ", color = YoGold, fontSize = 19.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            }
            Text("${filtered.size}", color = YoGold, fontSize = 17.sp)
        }
        Text("УСТАНОВЛЕНО: ${apps.size}  •  РАСПРЕДЕЛЕНО: $assignedCount  •  СИСТЕМНЫЕ: ${apps.count { it.isSystem }}",
            color = YoMuted, fontSize = 9.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ВСЕ", "ЗАПУСК", "СИСТЕМНЫЕ", "БЕЗ ИКОНКИ").forEach { item ->
                FilterChip(selected = filter == item, onClick = { filter = item },
                    label = { Text(item, fontSize = 8.sp) })
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Обновить список", tint = YoGold) }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF17151A), RoundedCornerShape(11.dp))
                .border(1.dp, YoGold.copy(alpha = 0.35f), RoundedCornerShape(11.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, "Поиск", tint = YoGold)
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text("Название или пакет приложения", color = YoMuted, fontSize = 12.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(color = YoWhite, fontSize = 12.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                Icon(Icons.Default.Close, "Очистить", tint = YoMuted)
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(filtered, key = { it.packageName }) { app ->
                val assigned = categories.count { app.packageName in it.appPackages }
                Row(
                    Modifier.fillMaxWidth().background(YoPanel, RoundedCornerShape(10.dp))
                        .border(1.dp, YoBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .clickable { selectedApp = app }
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AndroidAppIcon(app, 36.dp)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(app.label, color = YoWhite, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildString {
                                append(if (assigned == 0) "НЕ РАСПРЕДЕЛЕНО" else "КАТЕГОРИЙ: $assigned")
                                append(if (app.isSystem) "  •  СИСТЕМНОЕ" else "  •  ПОЛЬЗОВАТЕЛЬСКОЕ")
                                if (!app.canLaunch) append("  •  НЕТ ЯРЛЫКА")
                            },
                            color = if (assigned == 0) YoOrange else YoMuted, fontSize = 7.sp,
                            letterSpacing = 0.35.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Default.Tune, "Назначить категории", tint = YoGold)
                }
            }
            if (filtered.isEmpty()) item {
                Text("Приложения не найдены", color = YoMuted, modifier = Modifier.padding(20.dp))
            }
        }
    }

    val app = selectedApp
    if (app != null) {
        AlertDialog(
            onDismissRequest = { selectedApp = null },
            containerColor = YoPanel,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AndroidAppIcon(app, 34.dp)
                    Text(app.label, color = YoWhite, modifier = Modifier.padding(start = 10.dp),
                        fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            text = {
                Column {
                    Text(app.packageName, color = YoMuted, fontSize = 9.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (app.canLaunch) Button(onClick = { onLaunch(app.packageName); selectedApp = null }) {
                            Icon(Icons.Default.PlayArrow, null); Text("ОТКРЫТЬ")
                        }
                        OutlinedButton(onClick = { onAppInfo(app.packageName) }) { Text("СВЕДЕНИЯ") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("НАЗНАЧЕНИЕ ПО КАТЕГОРИЯМ", color = YoGold, fontSize = 9.sp, letterSpacing = 1.sp)
                    Spacer(Modifier.height(8.dp))
                    if (categories.isEmpty()) Text("Сначала создай категорию.", color = YoMuted)
                    else LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(categories.sortedWith(compareBy<Category> { it.parentId != null }.thenBy { it.name }),
                            key = { it.id }) { category ->
                            val checked = app.packageName in category.appPackages
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    val updated = category.copy(appPackages = if (checked)
                                        category.appPackages - app.packageName else category.appPackages + app.packageName)
                                    onCategories(categories.map { if (it.id == category.id) updated else it })
                                }.padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = { value ->
                                    val updated = category.copy(appPackages = if (value)
                                        category.appPackages + app.packageName else category.appPackages - app.packageName)
                                    onCategories(categories.map { if (it.id == category.id) updated else it })
                                })
                                Column(Modifier.weight(1f)) {
                                    Text(category.name, color = YoWhite, fontSize = 11.sp)
                                    Text(if (category.parentId == null) "КАТЕГОРИЯ" else "ПОДКАТЕГОРИЯ",
                                        color = YoMuted, fontSize = 7.sp)
                                }
                                Box(Modifier.size(8.dp).background(Color(category.color), CircleShape))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedApp = null }) { Text("ГОТОВО", color = YoGold) } }
        )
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
            val color = Color(category.color)
            Column(
                Modifier.fillMaxWidth().background(YoPanel, RoundedCornerShape(12.dp))
                    .border(1.dp, color.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryEmblem(category.iconKey, color, Modifier.size(36.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(category.name, color = YoWhite, fontWeight = FontWeight.Bold)
                        Text(
                            if (category.parentId == null) "Страница ${category.page + 1}" else "Подкатегория",
                            color = YoMuted,
                            fontSize = 9.sp
                        )
                    }
                    if (category.pinned) Text("PIN", color = YoOrange, fontSize = 8.sp)
                    IconButton(onClick = onExpand) {
                        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            "Развернуть", tint = YoMuted)
                    }
                }

                if (expanded) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = onRename) { Text("ИМЯ") }
                        OutlinedButton(onClick = { onSubcategory(category.id) }) { Text("ПОДКАТ.") }
                        OutlinedButton(onClick = {
                            onCategory(category.copy(hidden = !category.hidden))
                        }) { Text(if (category.hidden) "ПОКАЗАТЬ" else "СКРЫТЬ") }
                        OutlinedButton(onClick = {
                            onCategory(category.copy(pinned = !category.pinned))
                        }) { Text(if (category.pinned) "ОТКРЕПИТЬ" else "ЗАКРЕПИТЬ") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("ЦВЕТ", color = YoMuted, fontSize = 9.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CategoryDefaults.colors.forEach { value ->
                            val swatch = Color(value)
                            Box(
                                Modifier.size(34.dp).background(swatch, CircleShape)
                                    .border(if (category.color == value) 2.dp else 1.dp, YoWhite, CircleShape)
                                    .clickable { onCategory(category.copy(color = value)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("ИКОНКА", color = YoMuted, fontSize = 9.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("folder", "bank", "chat", "music", "cart", "search", "work", "games", "tools")
                            .forEach { key ->
                                val keyColor = if (category.iconKey == key) color else YoMuted
                                IconButton(onClick = { onCategory(category.copy(iconKey = key)) }) {
                                    Icon(categoryIcon(key), key, tint = keyColor)
                                }
                            }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("ПОРЯДОК", color = YoMuted, fontSize = 9.sp)
                        IconButton(onClick = {
                            onCategory(category.copy(order = (category.order - 1).coerceAtLeast(0)))
                        }) { Icon(Icons.Default.KeyboardArrowUp, "Выше") }
                        IconButton(onClick = {
                            onCategory(category.copy(order = category.order + 1))
                        }) { Icon(Icons.Default.KeyboardArrowDown, "Ниже") }
                        Text("РАЗМЕР", color = YoMuted, fontSize = 9.sp)
                        IconButton(onClick = {
                            onCategory(category.copy(size = (category.size - 1).coerceIn(1, 3)))
                        }) { Icon(Icons.Default.Remove, "Уменьшить") }
                        Text("${category.size}", color = YoWhite)
                        IconButton(onClick = {
                            onCategory(category.copy(size = (category.size + 1).coerceIn(1, 3)))
                        }) { Icon(Icons.Default.Add, "Увеличить") }
                        Text("СТР.", color = YoMuted, fontSize = 9.sp)
                        IconButton(onClick = {
                            onCategory(category.copy(page = (category.page - 1).coerceAtLeast(0)))
                        }) { Icon(Icons.Default.ArrowBack, "Предыдущая страница") }
                        Text("${category.page + 1}", color = YoWhite)
                        IconButton(onClick = {
                            onCategory(category.copy(page = category.page + 1))
                        }) { Icon(Icons.Default.ArrowForward, "Следующая страница") }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text("ПРИЛОЖЕНИЯ В КАТЕГОРИИ", color = YoMuted, fontSize = 9.sp)
                    apps.forEach { app ->
                        val selected = app.packageName in category.appPackages
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                val packages = if (selected) category.appPackages - app.packageName
                                else category.appPackages + app.packageName
                                onCategory(category.copy(appPackages = packages))
                            }.padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AndroidAppIcon(app, 24.dp)
                            Text(app.label, color = YoWhite, fontSize = 10.sp, modifier = Modifier.weight(1f).padding(start = 8.dp),
                                maxLines = 1)
                            Checkbox(checked = selected, onCheckedChange = { checked ->
                                val packages = if (checked) category.appPackages + app.packageName
                                else category.appPackages - app.packageName
                                onCategory(category.copy(appPackages = packages))
                            })
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onDelete) {
                        Text("УДАЛИТЬ КАТЕГОРИЮ", color = YoOrange)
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
    val children = categories.filter { it.parentId == category.id && !it.hidden }.sortedBy { it.order }
    val categoryApps = apps.filter { it.packageName in category.appPackages }
    val categoryColor = Color(category.color)

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoGold) }
                Spacer(Modifier.width(5.dp))
                Column(Modifier.weight(1f)) {
                    Text("YO! / MODULE DIRECTORY", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.6.sp)
                    Text(category.name.uppercase(Locale.getDefault()), color = YoWhite,
                        fontWeight = FontWeight.Black, fontSize = 19.sp, letterSpacing = 1.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                CategoryEmblem(category.iconKey, categoryColor, Modifier.size(42.dp))
            }
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("СОДЕРЖИМОЕ СЕКТОРА", color = YoMuted, fontSize = 8.sp, letterSpacing = 1.sp,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = { showAppManager = true }) {
                    Icon(Icons.Default.Tune, null, tint = YoGold, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("УПРАВЛЯТЬ", color = YoGold, fontSize = 9.sp)
                }
            }
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF151319), RoundedCornerShape(10.dp))
                    .border(1.dp, categoryColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 13.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("MODULE CONTENT", color = YoGold, fontSize = 8.sp, letterSpacing = 1.4.sp)
                    Text("Содержимое сектора", color = YoWhite, fontSize = 12.sp)
                }
                Text(categoryApps.size.toString().padStart(2, '0'), color = YoGold,
                    fontSize = 22.sp, fontWeight = FontWeight.Light)
                Text(" APPS", color = YoMuted, fontSize = 8.sp)
            }
        }
        if (children.isNotEmpty()) {
            item {
                Text("SYSTEM MODULES  /  ПОДКАТЕГОРИИ", color = YoGold, fontSize = 9.sp,
                    letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
            }
            items(children, key = { "child-${it.id}" }) { child ->
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF141319), RoundedCornerShape(11.dp))
                        .border(1.dp, Color(child.color).copy(alpha = 0.34f), RoundedCornerShape(11.dp))
                        .clickable { onOpenCategory(child.id) }.padding(horizontal = 12.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(34.dp).background(Color(child.color).copy(alpha = 0.12f), RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(categoryIcon(child.iconKey), child.name, tint = Color(child.color))
                    }
                    Column(Modifier.weight(1f).padding(start = 11.dp)) {
                        Text(child.name, color = YoWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("OPEN SUBMODULE", color = YoMuted, fontSize = 7.sp, letterSpacing = 1.sp)
                    }
                    Icon(Icons.Default.ChevronRight, "Открыть", tint = YoGold)
                }
            }
        }
        if (categoryApps.isNotEmpty()) {
            item {
                Spacer(Modifier.height(3.dp))
                Text("INSTALLED APPS  /  ПРИЛОЖЕНИЯ", color = YoGold, fontSize = 9.sp,
                    letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
            }
            items(categoryApps, key = { "app-${it.packageName}" }) { app ->
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF141319), RoundedCornerShape(11.dp))
                        .border(1.dp, YoBorder.copy(alpha = 0.7f), RoundedCornerShape(11.dp))
                        .clickable { activity.launchApp(app.packageName) }.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AndroidAppIcon(app, 34.dp)
                    Column(Modifier.weight(1f).padding(start = 11.dp)) {
                        Text(app.label, color = YoWhite, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Text("APPLICATION", color = YoMuted, fontSize = 7.sp, letterSpacing = 1.sp)
                    }
                    Icon(Icons.Default.OpenInNew, "Запустить", tint = categoryColor, modifier = Modifier.size(17.dp))
                }
            }
        }
        if (children.isEmpty() && categoryApps.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 28.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.FolderOpen, null, tint = YoMuted, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(9.dp))
                        Text("СЕКТОР ПУСТ", color = YoWhite, fontSize = 11.sp, letterSpacing = 1.2.sp)
                        Text("Добавьте приложения в режиме управления категориями.", color = YoMuted,
                            fontSize = 9.sp)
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
private fun SettingsScreen(
            activity: LauncherActivity,
            accent: Color,
            columns: Int,
            categories: List<Category>,
            manager: CategoryManager,
            onAccent: (Int) -> Unit,
            onColumns: (Int) -> Unit,
            onCategories: (List<Category>) -> Unit,
            onBack: () -> Unit
        ) {
            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json")
            ) { uri ->
                if (uri != null) {
                    try {
                        activity.contentResolver.openOutputStream(uri)?.use {
                            it.write(manager.exportJson(categories).toByteArray())
                        }
                        Toast.makeText(activity, "Конфигурация экспортирована", Toast.LENGTH_SHORT).show()
                    } catch (error: Exception) {
                        Toast.makeText(activity, "Ошибка экспорта", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    try {
                        val json = activity.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: throw IllegalArgumentException("Cannot read file")
                        onCategories(manager.importJson(json))
                        Toast.makeText(activity, "Конфигурация импортирована", Toast.LENGTH_SHORT).show()
                    } catch (error: Exception) {
                        Toast.makeText(activity, "Неверный файл конфигурации", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(top = 14.dp, bottom = 20.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoOrange) }
                        Text("SYSTEM CONFIGURATION", color = YoGold, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                    }
                }
                item {
                    Text("ENERGY COLOR / АКЦЕНТ", color = YoGold, fontSize = 9.sp, letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(YoPurple.value.toInt(), YoOrange.value.toInt(), 0xFF22D3EE.toInt(),
                            0xFFA3E635.toInt(), YoWhite.value.toInt()).forEach { value ->
                            Box(
                                Modifier.size(40.dp).background(Color(value), CircleShape)
                                    .border(if (accent.value.toInt() == value) 3.dp else 1.dp, YoWhite, CircleShape)
                                    .clickable { onAccent(value) }
                            )
                        }
                    }
                }
                item {
                    Text("LAYOUT GRID / СЕТКА", color = YoGold, fontSize = 9.sp, letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (2..4).forEach { count ->
                            FilterChip(selected = columns == count, onClick = { onColumns(count) }, label = { Text("$count") })
                        }
                    }
                }
                item {
                    Text("DATA CORE / РЕЗЕРВНАЯ КОПИЯ", color = YoGold, fontSize = 9.sp, letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { exportLauncher.launch("yo-os-categories.json") }) {
                            Text("ЭКСПОРТ")
                        }
                        OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }) {
                            Text("ИМПОРТ")
                        }
                    }
                }
                item {
                    Text("ANDROID LIMITATIONS / ОГРАНИЧЕНИЯ", color = YoGold, fontSize = 9.sp, letterSpacing = 1.2.sp)
                    Text(
                        "Погода требует виджет или внешний источник данных. Экран блокировки и системная шторка заменяются только системными компонентами Android.",
                        color = YoWhite,
                        fontSize = 11.sp
                    )
                }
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
        else -> Icons.Default.Folder
    }