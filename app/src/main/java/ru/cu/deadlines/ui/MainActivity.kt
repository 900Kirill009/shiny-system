package ru.cu.deadlines.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.cu.deadlines.model.ActivityWeight
import ru.cu.deadlines.model.DeadlineFilters
import ru.cu.deadlines.model.DeepLink
import ru.cu.deadlines.model.Entry
import ru.cu.deadlines.model.WidgetLogic
import ru.cu.deadlines.storage.RefreshState
import ru.cu.deadlines.ui.theme.CuDeadlinesTheme
import ru.cu.deadlines.ui.theme.NumericStyle
import java.time.Instant
import java.time.ZoneId

class MainActivity : ComponentActivity() {

    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            CuDeadlinesTheme {
                val vm: MainViewModel = viewModel()
                val state by vm.state.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val login = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                    vm.reload()
                }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                MainScreen(
                    state = state,
                    onSaveCookie = vm::saveCookie,
                    onRefresh = vm::refresh,
                    onForget = vm::clearSession,
                    onFilters = vm::setFilters,
                    onActivityCount = vm::setActivityCount,
                    onDismissMessage = vm::dismissMessage,
                    onOpenLogin = { login.launch(Intent(context, WebLoginActivity::class.java)) },
                )
            }
        }
    }
}

@Composable
fun MainScreen(
    state: UiState,
    onSaveCookie: (String) -> Unit,
    onRefresh: () -> Unit,
    onForget: () -> Unit,
    onFilters: (DeadlineFilters) -> Unit,
    onActivityCount: (String, Int?) -> Unit,
    onDismissMessage: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val context = LocalContext.current
    val open: (String) -> Unit = { url ->
        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 840.dp
            if (wide) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .widthIn(max = 1240.dp)
                        .padding(horizontal = 32.dp, vertical = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    Column(
                        Modifier
                            .width(420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Header(state, onRefresh)
                        SessionCard(state, onSaveCookie, onOpenLogin, onForget, onDismissMessage)
                        FiltersCard(state.filters, onFilters)
                        ActivityCountsCard(state, onActivityCount)
                    }
                    DeadlinesPane(state, open, onRefresh, Modifier.weight(1f))
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 20.dp, end = 20.dp, top = 20.dp, bottom = 32.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item { Header(state, onRefresh) }
                    item { SessionCard(state, onSaveCookie, onOpenLogin, onForget, onDismissMessage) }
                    item { FiltersCard(state.filters, onFilters) }
                    item { ActivityCountsCard(state, onActivityCount) }
                    item { SectionTitle("Дедлайны", state.entries.size) }
                    if (state.entries.isEmpty()) {
                        item { EmptyCard(state) }
                    } else {
                        items(state.entries, key = { it.exerciseId + it.deadline }) { entry ->
                            DeadlineRow(entry, state.activityCounts) { open(DeepLink.exercise(entry)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(state: UiState, onRefresh: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("CU Дедлайны", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(4.dp))
            Text(
                freshness(state),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.refreshing) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            TextButton(onClick = onRefresh) { Text("Обновить") }
        }
    }
}

@Composable
private fun SessionCard(
    state: UiState,
    onSave: (String) -> Unit,
    onOpenLogin: () -> Unit,
    onForget: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(
                            if (state.cookieSet) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (state.cookieSet) "Сессия подключена" else "Сессия не подключена",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (state.cookieSet) {
                Text(
                    "cookie bff.cookie ${state.cookieMask}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "Вставьте значение cookie bff.cookie — само значение, без имени и «=».",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("bff.cookie") },
                placeholder = { Text("например, eyJhbGciOi…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSave(input); input = "" },
                    modifier = Modifier.height(48.dp),
                ) { Text("Сохранить и проверить") }
                if (state.cookieSet) {
                    TextButton(onClick = onForget, modifier = Modifier.height(48.dp)) { Text("Забыть") }
                }
            }
            HorizontalDivider()
            Text(
                "Вход через сайт — запасной путь. Открывается только по этой кнопке, " +
                    "внутри нет мостов в приложение, работает один домен CU.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onOpenLogin, modifier = Modifier.height(48.dp)) {
                Text("Войти через сайт")
            }
            state.message?.let { text ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismissMessage) { Text("Ок") }
                }
            }
        }
    }
}

@Composable
private fun FiltersCard(filters: DeadlineFilters, onChange: (DeadlineFilters) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Что показывать", style = MaterialTheme.typography.titleMedium)
            Text(
                "Просрочка",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Chips(
                options = listOf(0 to "не показывать", 7 to "7 дней", 14 to "14 дней", DeadlineFilters.UNLIMITED to "все"),
                selected = filters.overdueGraceDays,
                label = { (_, text) -> if (text == "все") "любая" else text },
            ) { onChange(filters.copy(overdueGraceDays = it)) }
            Text(
                "Горизонт вперёд",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Chips(
                options = listOf(7 to "7 дней", 30 to "30 дней", 0 to "всё"),
                selected = filters.horizonDays,
                label = { (_, text) -> text },
            ) { onChange(filters.copy(horizonDays = it)) }
            Toggle("Скрывать сданное", filters.hideHandedIn) {
                onChange(filters.copy(hideHandedIn = it))
            }
            Toggle("Скрывать архивные курсы", filters.hideArchivedCourses) {
                onChange(filters.copy(hideArchivedCourses = it))
            }
            Toggle("Скрывать чужие работы (ошибка статуса)", filters.hideForeignWork) {
                onChange(filters.copy(hideForeignWork = it))
            }
            Toggle("Скрывать квизы и семинары", filters.hideAuditorium) {
                onChange(filters.copy(hideAuditorium = it))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Chips(
    options: List<Pair<Int, String>>,
    selected: Int,
    label: (Pair<Int, String>) -> String,
    onSelect: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option.first == selected,
                onClick = { onSelect(option.first) },
                label = { Text(label(option)) },
                modifier = Modifier.height(40.dp),
            )
        }
    }
}

@Composable
private fun Toggle(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun DeadlinesPane(state: UiState, open: (String) -> Unit, onRefresh: () -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Дедлайны", state.entries.size, Modifier.weight(1f))
            if (state.refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        Spacer(Modifier.height(12.dp))
        if (state.entries.isEmpty()) {
            EmptyCard(state)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.entries, key = { it.exerciseId + it.deadline }) { entry ->
                    DeadlineRow(entry, state.activityCounts) { open(DeepLink.exercise(entry)) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.width(10.dp))
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelLarge.merge(NumericStyle),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DeadlineRow(entry: Entry, counts: Map<String, Int>, onClick: () -> Unit) {
    val now = Instant.now()
    val level = ActivityWeight.level(entry, now, counts)
    val stripe = severityColor(level)
    val accent = when {
        entry.isOverdue(now) -> MaterialTheme.colorScheme.error
        entry.status.isHandedIn -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(stripe),
            )
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        entry.courseName.ifBlank { entry.longreadName },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        ActivityWeight.label(entry, counts),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (level >= 0) stripe else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        WidgetLogic.humanRemaining(entry.deadline, now),
                        style = MaterialTheme.typography.labelLarge.merge(NumericStyle),
                        color = accent,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        WidgetLogic.stateLabel(entry, now),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun severityColor(level: Int): Color = when (level) {
    0 -> Color(0xFF16A34A)
    1 -> Color(0xFF84CC16)
    2 -> Color(0xFFF59E0B)
    3 -> Color(0xFFF97316)
    4 -> Color(0xFFDC2626)
    else -> Color(0xFF94A3B8)
}

@Composable
private fun ActivityCountsCard(state: UiState, onChange: (String, Int?) -> Unit) {
    val kinds = remember(state.snapshot) {
        state.snapshot?.entries.orEmpty()
            .filter { !it.archived && it.kind.isNotBlank() }
            .distinctBy { ActivityWeight.key(it.courseId, it.kind) }
            .sortedWith(compareBy({ it.courseName }, { it.kind }))
    }
    if (kinds.isEmpty()) return
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Значимость работ", style = MaterialTheme.typography.titleMedium)
            Text(
                "LMS даёт вес на весь тип работы. Укажите, сколько таких работ за семестр — " +
                    "посчитаем долю одной и покрасим дедлайны: ближе срок и больше вес — краснее.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            kinds.forEach { entry ->
                ActivityCountRow(
                    entry = entry,
                    count = state.activityCounts[ActivityWeight.key(entry.courseId, entry.kind)],
                    onChange = onChange,
                )
            }
        }
    }
}

@Composable
private fun ActivityCountRow(entry: Entry, count: Int?, onChange: (String, Int?) -> Unit) {
    val key = ActivityWeight.key(entry.courseId, entry.kind)
    var text by remember(key) { mutableStateOf(count?.toString().orEmpty()) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.kind, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${entry.courseName} · вес типа " +
                    entry.weight?.let { ActivityWeight.percentText(it) }.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                count?.let { "одна работа = ${ActivityWeight.percentText((entry.weight ?: 0.0) / it)}" }
                    ?: ActivityWeight.UNSPECIFIED,
                style = MaterialTheme.typography.labelSmall,
                color = if (count == null) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = text,
            onValueChange = { value ->
                val digits = value.filter { it.isDigit() }.take(3)
                text = digits
                onChange(key, digits.toIntOrNull())
            },
            modifier = Modifier.width(96.dp),
            singleLine = true,
            placeholder = { Text("0") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
}

@Composable
private fun EmptyCard(state: UiState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                when {
                    !state.cookieSet -> "Нет подключения к LMS"
                    state.snapshot == null -> "Данных пока нет"
                    else -> "Под фильтры ничего не подходит"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                when {
                    !state.cookieSet -> "Вставьте cookie bff.cookie — виджет начнёт показывать работы."
                    state.snapshot == null -> "Нажмите «Обновить», чтобы загрузить дедлайны."
                    else -> "Ослабьте фильтры или обновите данные."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun freshness(state: UiState): String {
    val fetched = state.snapshot?.fetchedAt ?: return when (state.refreshState) {
        RefreshState.SESSION_EXPIRED -> "сессия истекла"
        RefreshState.ERROR -> "последняя попытка не удалась"
        else -> "данные ещё не загружались"
    }
    return WidgetLogic.updatedLabel(fetched, Instant.now(), ZoneId.systemDefault())
}
