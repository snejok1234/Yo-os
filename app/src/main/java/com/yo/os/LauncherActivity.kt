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

private val YoInk = Color(0xFF09090D)
private val YoPanel = Color(0xFF14131A)
private val YoBorder = Color(0xFF26232E)
private val YoPurple = Color(0xFFA855F7)
private val YoOrange = Color(0xFFFF851B)
private val YoWhite = Color(0xFFF2F0F5)
private val YoMuted = Color(0xFF77727F)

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

    fun loadApps(): List<Launchable> =
        packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_DEFAULT_ONLY
        ).asSequence()
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map {
                Launchable(
                    it.loadLabel(packageManager).toString(),
                    it.activityInfo.packageName,
                    it.loadIcon(packageManager)
                )
            }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
            .toList()

    fun openBrowser(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val activities = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        if (activities.isNotEmpty()) startActivity(intent)
        else Toast.makeText(this, "Браузер не найден", Toast.LENGTH_SHORT).show()
    }
}

private enum class Screen { Home, Search, Categories, CategoryContents, Settings }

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
    val apps = remember { activity.loadApps() }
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
                            onOpenSearch = { screen = Screen.Search }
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
                BottomDock(
                    screen,
                    Color(accentArgb),
                    onHome = { screen = Screen.Home },
                    onSearch = { screen = Screen.Search },
                    onCategories = { screen = Screen.Categories },
                    onSettings = { screen = Screen.Settings }
                )
            }
        }
    }
}

@Composable
private fun TechnicalBackground(accent: Color) {
    Canvas(Modifier.fillMaxSize()) {
        val step = 38f
        var x = 0f
        while (x < size.width) {
            drawLine(Color(0xFF1E1B25), Offset(x, 0f), Offset(x, size.height), 0.6f)
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(Color(0xFF1E1B25), Offset(0f, y), Offset(size.width, y), 0.6f)
            y += step
        }
        drawLine(accent, Offset(0f, 0f), Offset(54f, 0f), 3f)
        drawLine(YoOrange, Offset(size.width - 54f, size.height), Offset(size.width, size.height), 3f)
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

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("YO!", color = accent, fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 3.sp)
                Text(time, color = YoWhite, fontWeight = FontWeight.Light, fontSize = 42.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(date.uppercase(Locale.getDefault()), color = YoMuted, fontSize = 9.sp)
                Text(if (editMode) "РЕДАКТИРОВАНИЕ" else "● ONLINE", color = if (editMode) YoOrange else accent, fontSize = 9.sp)
                TextButton(onClick = { onEdit(!editMode) }) {
                    Text(if (editMode) "ГОТОВО" else "ИЗМЕНИТЬ", color = if (editMode) YoOrange else accent)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onPage(selectedPage - 1) }, enabled = selectedPage > 0) {
                Icon(Icons.Default.ArrowBack, "Предыдущая страница")
            }
            Text("СТРАНИЦА ${selectedPage + 1}", color = YoWhite, modifier = Modifier.weight(1f))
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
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
    Column(
        Modifier
            .fillMaxWidth()
            .height(if (category.size > 1) 180.dp else 150.dp)
            .background(YoPanel.copy(alpha = 0.96f), RoundedCornerShape(14.dp))
            .border(1.dp, categoryColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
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
            .padding(10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !editMode) { onOpenCategory(category.id) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                categoryIcon(category.iconKey),
                category.name,
                tint = categoryColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(category.name, color = YoWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${apps.size}", color = YoMuted, fontSize = 9.sp)
        }
        Spacer(Modifier.height(8.dp))
        if (apps.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.height(48.dp)) {
                apps.take(5).forEach { app ->
                    Column(
                        Modifier.clickable { activity.launchApp(app.packageName) }.width(42.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AndroidAppIcon(app, 30.dp)
                        Text(app.label, color = YoWhite, fontSize = 7.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            Text("Нет приложений", color = YoMuted, fontSize = 9.sp)
        }
        if (children.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                children.take(3).forEach { child ->
                    Text(child.name, color = categoryColor, fontSize = 8.sp,
                        modifier = Modifier.background(categoryColor.copy(alpha = 0.10f), RoundedCornerShape(6.dp))
                            .clickable(enabled = !editMode) { onOpenCategory(child.id) }
                            .padding(horizontal = 5.dp, vertical = 3.dp), maxLines = 1)
                }
            }
        }
        if (editMode) {
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onMove(-1) }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.ArrowBack, "Повернуть влево", tint = accent)
                }
                IconButton(onClick = { onMove(1) }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.ArrowForward, "Повернуть вправо", tint = accent)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { onResize(-1) }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Remove, "Уменьшить", tint = YoMuted)
                }
                Text("${category.size}", color = YoWhite, fontSize = 10.sp)
                IconButton(onClick = { onResize(1) }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Add, "Увеличить", tint = categoryColor)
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

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("ПОИСК", color = YoPurple, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().background(YoPanel, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, "Поиск", tint = YoMuted)
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                textStyle = LocalTextStyle.current.copy(color = YoWhite),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                if (query.isNotBlank()) {
                    val url = engine.template.replace("%s", Uri.encode(query.trim()))
                    activity.openBrowser(url)
                }
            }) { Icon(Icons.Default.ArrowForward, "Открыть в интернете", tint = YoOrange) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            searchEngines.forEach {
                FilterChip(
                    selected = engineName == it.name,
                    onClick = {
                        engineName = it.name
                        prefs.edit().putString("engine", it.name).apply()
                    },
                    label = { Text(it.name) }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                Column(
                    Modifier.background(YoPanel, RoundedCornerShape(10.dp)).clickable {
                        activity.launchApp(app.packageName)
                    }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AndroidAppIcon(app, 32.dp)
                    Spacer(Modifier.height(5.dp))
                    Text(app.label, color = YoWhite, fontSize = 8.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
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
            onOpenSearch: () -> Unit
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
                    OutlinedButton(onClick = { onOpenSearch() }) {
                        Icon(Icons.Default.Search, null)
                        Spacer(Modifier.width(7.dp))
                        Text("ОТКРЫТЬ ПОИСК")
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
            val color = Color(category.color)
            Column(
                Modifier.fillMaxWidth().background(YoPanel, RoundedCornerShape(12.dp))
                    .border(1.dp, color.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(categoryIcon(category.iconKey), category.name, tint = color)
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
    onBack: () -> Unit
) {
    val children = categories.filter { it.parentId == category.id && !it.hidden }.sortedBy { it.order }
    val categoryApps = apps.filter { it.packageName in category.appPackages }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = YoOrange) }
                Icon(categoryIcon(category.iconKey), category.name, tint = Color(category.color))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(category.name, color = YoWhite, fontWeight = FontWeight.Bold)
                    Text("${categoryApps.size} приложений", color = YoMuted, fontSize = 9.sp)
                }
            }
        }
        if (children.isNotEmpty()) {
            item { Text("ПОДКАТЕГОРИИ", color = YoMuted, fontSize = 9.sp) }
            items(children, key = { "child-${it.id}" }) { child ->
                Row(
                    Modifier.fillMaxWidth().background(YoPanel, RoundedCornerShape(10.dp))
                        .clickable { onOpenCategory(child.id) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(categoryIcon(child.iconKey), child.name, tint = Color(child.color))
                    Text(child.name, color = YoWhite, modifier = Modifier.weight(1f).padding(start = 9.dp))
                    Icon(Icons.Default.ChevronRight, "Открыть", tint = YoMuted)
                }
            }
        }
        if (categoryApps.isNotEmpty()) {
            item { Text("ПРИЛОЖЕНИЯ", color = YoMuted, fontSize = 9.sp) }
            items(categoryApps, key = { "app-${it.packageName}" }) { app ->
                Row(
                    Modifier.fillMaxWidth().background(YoPanel, RoundedCornerShape(10.dp))
                        .clickable { activity.launchApp(app.packageName) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AndroidAppIcon(app, 32.dp)
                    Text(app.label, color = YoWhite, modifier = Modifier.weight(1f).padding(start = 10.dp))
                    Icon(Icons.Default.OpenInNew, "Запустить", tint = Color(category.color))
                }
            }
        }
        if (children.isEmpty() && categoryApps.isEmpty()) {
            item { Text("Категория пуста. Добавьте приложения в режиме управления категориями.", color = YoMuted) }
        }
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
                        Text("НАСТРОЙКИ YO!", color = accent, fontWeight = FontWeight.Black)
                    }
                }
                item {
                    Text("АКЦЕНТ", color = YoMuted, fontSize = 9.sp)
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
                    Text("СЕТКА", color = YoMuted, fontSize = 9.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (2..4).forEach { count ->
                            FilterChip(selected = columns == count, onClick = { onColumns(count) }, label = { Text("$count") })
                        }
                    }
                }
                item {
                    Text("РЕЗЕРВНАЯ КОПИЯ", color = YoMuted, fontSize = 9.sp)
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
                    Text("ОГРАНИЧЕНИЯ", color = YoMuted, fontSize = 9.sp)
                    Text(
                        "Погода требует виджет или внешний источник данных. Экран блокировки и системная шторка заменяются только системными компонентами Android.",
                        color = YoWhite,
                        fontSize = 11.sp
                    )
                }
            }
}

@Composable
private fun BottomDock(
            screen: Screen,
            accent: Color,
            onHome: () -> Unit,
            onSearch: () -> Unit,
            onCategories: () -> Unit,
            onSettings: () -> Unit
        ) {
            Row(
                Modifier.fillMaxWidth().height(58.dp).background(YoPanel)
                    .border(1.dp, YoBorder, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                DockItem(Icons.Default.Home, "Домой", screen == Screen.Home, accent, onHome)
                DockItem(Icons.Default.Search, "Поиск", screen == Screen.Search, accent, onSearch)
                DockItem(Icons.Default.Folder, "Категории", screen == Screen.Categories, accent, onCategories)
                DockItem(Icons.Default.Settings, "Настройки", screen == Screen.Settings, accent, onSettings)
            }
}

@Composable
private fun DockItem(icon: ImageVector, label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
            IconButton(onClick = onClick) {
                Icon(icon, label, tint = if (selected) accent else YoMuted)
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
