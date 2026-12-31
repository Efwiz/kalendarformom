package com.efwiz.kalendar

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

private val Blue = Color(0xFF2962FF)
private val BlueSoft = Color(0xFFEAF1FF)
private val Ink = Color(0xFF1A1A1A)
private val Muted = Color(0xFF8E9299)
private val Soft = Color(0xFFF5F6F8)
private val Hairline = Color(0xFFE9EAED)
private val GeistSans = FontFamily(Font(R.font.geist_sans_variable))
private val GeistMono = FontFamily(Font(R.font.geist_mono_variable))
private val Russian = Locale("ru", "RU")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = AndroidColor.WHITE
        window.navigationBarColor = AndroidColor.WHITE
        @Suppress("DEPRECATION")
        run {
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        ReminderScheduler.ensureChannel(this)
        setContent { KalendarTheme { CalendarHome() } }
    }
}

@Composable
private fun KalendarTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = Blue, onPrimary = Color.White, background = Color.White,
        surface = Color.White, surfaceVariant = Soft, onSurface = Ink, onSurfaceVariant = Muted, outline = Hairline
    )
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = GeistSans, color = Ink)) {
            content()
        }
    }
}

private enum class CalendarTab(val title: String) {
    YEAR("Год"), MONTH("Месяц"), WEEK("Неделя"), DAY("День")
}

private object UiFeedback {
    private var tone: ToneGenerator? = null
    fun tap(view: View, enabled: Boolean) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (enabled) play(ToneGenerator.TONE_PROP_BEEP, 24)
    }
    fun status(view: View, enabled: Boolean) {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        if (enabled) play(ToneGenerator.TONE_PROP_ACK, 38)
    }
    fun saved(view: View, enabled: Boolean) {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        if (enabled) play(ToneGenerator.TONE_PROP_PROMPT, 65)
    }
    private fun play(toneType: Int, duration: Int) {
        runCatching {
            if (tone == null) tone = ToneGenerator(AudioManager.STREAM_MUSIC, 8)
            tone?.startTone(toneType, duration)
        }
    }
}

@Composable
private fun CalendarHome() {
    val context = LocalContext.current
    val view = LocalView.current
    val store = remember(context) { CalendarStore(context) }
    DisposableEffect(store) { onDispose { store.close() } }

    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var tab by remember { mutableStateOf(CalendarTab.MONTH) }
    var refresh by remember { mutableIntStateOf(0) }
    var showEventEditor by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<CalendarEvent?>(null) }
    var showStatusSheet by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var landscapeIndex by remember { mutableIntStateOf(0) }

    val anchor = remember(refresh) { store.anchor() }
    val overrides = remember(refresh) { store.overrides() }
    val allEvents = remember(refresh) { store.allEvents() }
    val soundEnabled = remember(refresh) { store.soundsEnabled() }
    val selectedEvents = remember(selectedDate, allEvents) { allEvents.filter { it.occursOn(selectedDate) } }
    val selectedWorking = remember(selectedDate, anchor, overrides) {
        CalendarRules.isWorking(selectedDate, anchor, overrides)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun refreshData() { refresh++ }
    fun openNewEvent() {
        editingEvent = null
        showEventEditor = true
        UiFeedback.tap(view, soundEnabled)
    }
    fun openEditEvent(event: CalendarEvent) {
        editingEvent = event
        showEventEditor = true
        UiFeedback.tap(view, soundEnabled)
    }
    fun saveEvent(event: CalendarEvent) {
        val saved = store.saveEvent(event)
        ReminderScheduler.schedule(context, saved)
        if (saved.reminderMinutes > 0 && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        showEventEditor = false
        refreshData()
        UiFeedback.saved(view, soundEnabled)
    }

    val weekStart = mondayOfWeek(selectedDate)
    val headerTitle = when (tab) {
        CalendarTab.YEAR -> selectedDate.year.toString()
        CalendarTab.MONTH -> "${selectedDate.monthValue} . ${selectedDate.year}"
        CalendarTab.WEEK -> "${weekStart.dayOfMonth}–${weekStart.plusDays(6).dayOfMonth} ${weekStart.month.getDisplayName(DateTextStyle.SHORT, Russian)} ${weekStart.year}"
        CalendarTab.DAY -> formatRussianDate(selectedDate)
    }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            Column(Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(68.dp).padding(start = 22.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = headerTitle, fontSize = if (tab == CalendarTab.YEAR) 34.sp else 32.sp,
                        fontWeight = FontWeight.Normal, letterSpacing = (-1.1).sp,
                        modifier = Modifier.weight(1f), maxLines = 1
                    )
                    IconButton(onClick = ::openNewEvent) {
                        Icon(Icons.Outlined.Add, contentDescription = "Добавить событие", tint = Ink, modifier = Modifier.size(31.dp))
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Меню", tint = Ink)
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text(if (soundEnabled) "Звуки интерфейса: вкл." else "Звуки интерфейса: выкл.") },
                                onClick = {
                                    store.setSoundsEnabled(!soundEnabled)
                                    menuExpanded = false
                                    refreshData()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Сбросить правки за месяц") },
                                onClick = {
                                    store.resetMonth(selectedDate)
                                    menuExpanded = false
                                    refreshData()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Сбросить весь график") },
                                onClick = { menuExpanded = false; confirmReset = true }
                            )
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFF2F2F2), thickness = 0.5.dp)
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 0.dp, windowInsets = WindowInsets.navigationBars) {
                val icons = listOf(Icons.Outlined.CalendarMonth, Icons.Outlined.DateRange, Icons.Outlined.ViewWeek, Icons.Outlined.Today)
                CalendarTab.entries.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item; UiFeedback.tap(view, soundEnabled) },
                        icon = { Icon(icons[index], contentDescription = item.title, modifier = Modifier.size(25.dp)) },
                        label = { Text(item.title, fontSize = 12.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Ink, selectedTextColor = Ink,
                            unselectedIconColor = Color(0xFF9B9EA3), unselectedTextColor = Color(0xFF9B9EA3),
                            indicatorColor = Color.Transparent
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    (fadeIn(animationSpec = androidx.compose.animation.core.tween(150)) +
                        androidx.compose.animation.slideInHorizontally(
                            animationSpec = androidx.compose.animation.core.tween(180),
                            initialOffsetX = { it / 14 }
                        )) togetherWith
                        (fadeOut(animationSpec = androidx.compose.animation.core.tween(100)) +
                            androidx.compose.animation.slideOutHorizontally(
                                animationSpec = androidx.compose.animation.core.tween(140),
                                targetOffsetX = { -it / 18 }
                            ))
                },
                label = "calendar-tab"
            ) { target ->
                when (target) {
                    CalendarTab.MONTH -> MonthScreen(
                        selectedDate, anchor, overrides, allEvents,
                        onSelect = { selectedDate = it; UiFeedback.tap(view, soundEnabled) },
                        onMonthMove = { delta ->
                            val oldDay = selectedDate.dayOfMonth
                            val newMonth = YearMonth.from(selectedDate).plusMonths(delta.toLong())
                            selectedDate = newMonth.atDay(oldDay.coerceAtMost(newMonth.lengthOfMonth()))
                        },
                        onStatus = { showStatusSheet = true },
                        onEvent = ::openEditEvent
                    )
                    CalendarTab.YEAR -> YearScreen(
                        selectedDate, anchor, overrides, allEvents,
                        onSelect = { selectedDate = it; UiFeedback.tap(view, soundEnabled) }
                    )
                    CalendarTab.WEEK -> WeekScreen(
                        selectedDate, anchor, overrides, allEvents,
                        onSelect = { selectedDate = it; UiFeedback.tap(view, soundEnabled) },
                        onStatus = { showStatusSheet = true }, onEvent = ::openEditEvent
                    )
                    CalendarTab.DAY -> DayScreen(
                        selectedDate, selectedWorking, selectedEvents, CalendarRules.holiday(selectedDate),
                        landscapeIndex,
                        onPrevious = { selectedDate = selectedDate.minusDays(1) },
                        onNext = { selectedDate = selectedDate.plusDays(1) },
                        onChangeBackground = { landscapeIndex = (landscapeIndex + 1) % 3 },
                        onEvent = ::openEditEvent, onStatus = { showStatusSheet = true }
                    )
                }
            }
        }
    }

    if (showEventEditor) {
        EventEditorDialog(
            event = editingEvent, initialDate = selectedDate,
            onDismiss = { showEventEditor = false }, onSave = ::saveEvent,
            onDelete = { id ->
                store.deleteEvent(id)
                showEventEditor = false
                refreshData()
                UiFeedback.saved(view, soundEnabled)
            }
        )
    }

    if (showStatusSheet) {
        StatusSheet(
            date = selectedDate, isWorking = selectedWorking,
            onDismiss = { showStatusSheet = false },
            onToggleDay = {
                store.setOverride(selectedDate, !selectedWorking)
                showStatusSheet = false; refreshData(); UiFeedback.status(view, soundEnabled)
            },
            onWeekWorking = { value ->
                store.setWeek(mondayOfWeek(selectedDate), value)
                showStatusSheet = false; refreshData(); UiFeedback.status(view, soundEnabled)
            },
            onInvertWeek = {
                store.invertWeek(mondayOfWeek(selectedDate), anchor, overrides)
                showStatusSheet = false; refreshData(); UiFeedback.status(view, soundEnabled)
            },
            onShift = {
                store.resetOverridesFrom(selectedDate)
                store.setAnchor(selectedDate, !selectedWorking)
                showStatusSheet = false; refreshData(); UiFeedback.status(view, soundEnabled)
            },
            onResetDay = {
                store.resetDay(selectedDate); showStatusSheet = false; refreshData()
            },
            onResetMonth = {
                store.resetMonth(selectedDate); showStatusSheet = false; refreshData()
            }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Сбросить график?") },
            text = { Text("Все ручные изменения будут удалены. Базовый цикл 2/2 восстановится от 1 января 2027 года.") },
            confirmButton = {
                TextButton(onClick = {
                    store.resetAllSchedule(); confirmReset = false; refreshData()
                }) { Text("Сбросить", color = Blue) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun MonthScreen(
    selectedDate: LocalDate, anchor: ScheduleAnchor, overrides: Map<LocalDate, Boolean>,
    events: List<CalendarEvent>, onSelect: (LocalDate) -> Unit, onMonthMove: (Int) -> Unit,
    onStatus: () -> Unit, onEvent: (CalendarEvent) -> Unit
) {
    val month = YearMonth.from(selectedDate)
    val gridStart = month.atDay(1).minusDays((month.atDay(1).dayOfWeek.value - 1).toLong())
    var dragAmount by remember(month) { mutableFloatStateOf(0f) }
    Column(
        modifier = Modifier.fillMaxSize().pointerInput(month) {
            detectHorizontalDragGestures(
                onHorizontalDrag = { change, amount -> dragAmount += amount; change.consume() },
                onDragEnd = {
                    if (dragAmount < -55f) onMonthMove(1)
                    if (dragAmount > 55f) onMonthMove(-1)
                    dragAmount = 0f
                }
            )
        }.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС").forEachIndexed { index, label ->
                Text(label, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp,
                    color = if (index >= 5) Blue else Muted, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(8.dp))
        val days = (0 until 42).map { gridStart.plusDays(it.toLong()) }
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    DayCell(
                        day = day, selected = day == selectedDate, inMonth = day.month == month.month && day.year == month.year,
                        working = CalendarRules.isWorking(day, anchor, overrides), holiday = CalendarRules.holiday(day) != null,
                        event = events.any { it.occursOn(day) }, modifier = Modifier.weight(1f).height(51.dp),
                        onClick = { onSelect(day) }
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LegendDot(Blue); Text("Выходной по графику", fontSize = 11.sp, color = Muted)
            LegendDot(Color(0xFF2E9B62)); Text("Календарный", fontSize = 11.sp, color = Muted)
            LegendDot(Color(0xFFE2A23A)); Text("Праздник", fontSize = 11.sp, color = Muted)
        }
        Spacer(Modifier.height(16.dp))
        DayAgenda(
            date = selectedDate, working = CalendarRules.isWorking(selectedDate, anchor, overrides),
            holiday = CalendarRules.holiday(selectedDate), events = events.filter { it.occursOn(selectedDate) },
            onStatus = onStatus, onEvent = onEvent
        )
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
private fun DayCell(
    day: LocalDate, selected: Boolean, inMonth: Boolean, working: Boolean,
    holiday: Boolean, event: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit
) {
    val textColor = when {
        selected -> Color.White
        !inMonth -> Color(0xFFD0D2D6)
        holiday -> Color(0xFFB7791F)
        !working -> Blue
        day.dayOfWeek.value >= 6 -> Color(0xFF2E9B62)
        else -> Ink
    }
    Column(modifier = modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(39.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) Blue else Color.Transparent), contentAlignment = Alignment.Center) {
            Text(day.dayOfMonth.toString(), fontFamily = GeistMono, fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, color = textColor)
        }
        Spacer(Modifier.height(1.dp))
        val dot = when {
            holiday -> Color(0xFFE1A33B)
            event -> Blue
            else -> Color.Transparent
        }
        Box(Modifier.size(4.dp).clip(CircleShape).background(dot))
    }
}

@Composable
private fun LegendDot(color: Color) {
    Box(Modifier.size(6.dp).clip(CircleShape).background(color))
}

@Composable
private fun YearScreen(
    selectedDate: LocalDate, anchor: ScheduleAnchor, overrides: Map<LocalDate, Boolean>,
    events: List<CalendarEvent>, onSelect: (LocalDate) -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
        Spacer(Modifier.height(10.dp))
        (1..12).chunked(3).forEach { rowMonths ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowMonths.forEach { monthNumber ->
                    MiniMonth(
                        month = YearMonth.of(selectedDate.year, monthNumber), selectedDate = selectedDate,
                        anchor = anchor, overrides = overrides, events = events,
                        modifier = Modifier.weight(1f), onSelect = onSelect
                    )
                }
                if (rowMonths.size < 3) repeat(3 - rowMonths.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MiniMonth(
    month: YearMonth, selectedDate: LocalDate, anchor: ScheduleAnchor, overrides: Map<LocalDate, Boolean>,
    events: List<CalendarEvent>, modifier: Modifier = Modifier, onSelect: (LocalDate) -> Unit
) {
    val first = month.atDay(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val days = (0 until 42).map { start.plusDays(it.toLong()) }
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(horizontal = 4.dp, vertical = 7.dp)) {
        Text(month.month.getDisplayName(DateTextStyle.SHORT_STANDALONE, Russian).replaceFirstChar { it.titlecase(Russian) },
            fontSize = 19.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("П", "В", "С", "Ч", "П", "С", "В").forEachIndexed { index, letter ->
                Text(letter, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 8.sp, color = if (index >= 5) Blue else Muted)
            }
        }
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    val inMonth = day.month == month.month
                    val working = CalendarRules.isWorking(day, anchor, overrides)
                    val selected = day == selectedDate
                    val color = when {
                        selected -> Color.White
                        !inMonth -> Color.Transparent
                        CalendarRules.holiday(day) != null -> Color(0xFFB7791F)
                        !working -> Blue
                        day.dayOfWeek.value >= 6 -> Color(0xFF2E9B62)
                        else -> Ink
                    }
                    Box(
                        Modifier.weight(1f).aspectRatio(0.9f).clip(RoundedCornerShape(5.dp))
                            .background(if (selected) Blue else Color.Transparent).clickable(enabled = inMonth) { onSelect(day) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (inMonth) Text(day.dayOfMonth.toString(), fontFamily = GeistMono, fontSize = 9.sp, color = color)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekScreen(
    selectedDate: LocalDate, anchor: ScheduleAnchor, overrides: Map<LocalDate, Boolean>,
    events: List<CalendarEvent>, onSelect: (LocalDate) -> Unit, onStatus: () -> Unit,
    onEvent: (CalendarEvent) -> Unit
) {
    val monday = mondayOfWeek(selectedDate)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(7) { index ->
                val day = monday.plusDays(index.toLong())
                val working = CalendarRules.isWorking(day, anchor, overrides)
                val selected = day == selectedDate
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(15.dp)).background(if (selected) Blue else Soft)
                        .clickable { onSelect(day) }.padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(day.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Russian).uppercase(Russian).take(2),
                        fontSize = 10.sp, color = if (selected) Color.White.copy(alpha = 0.8f) else Muted)
                    Spacer(Modifier.height(8.dp))
                    Text(day.dayOfMonth.toString(), fontFamily = GeistMono, fontSize = 18.sp,
                        color = if (selected) Color.White else if (!working) Blue else if (day.dayOfWeek.value >= 6) Color(0xFF2E9B62) else Ink)
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.size(5.dp).clip(CircleShape).background(
                        if (CalendarRules.holiday(day) != null) Color(0xFFFFC45C)
                        else if (selected) Color.White
                        else if (events.any { it.occursOn(day) }) Blue
                        else Color.Transparent
                    ))
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        DayAgenda(
            date = selectedDate, working = CalendarRules.isWorking(selectedDate, anchor, overrides),
            holiday = CalendarRules.holiday(selectedDate), events = events.filter { it.occursOn(selectedDate) },
            onStatus = onStatus, onEvent = onEvent
        )
    }
}

@Composable
private fun DayScreen(
    date: LocalDate, working: Boolean, events: List<CalendarEvent>, holiday: String?,
    landscapeIndex: Int, onPrevious: () -> Unit, onNext: () -> Unit,
    onChangeBackground: () -> Unit, onEvent: (CalendarEvent) -> Unit, onStatus: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(228.dp).clip(RoundedCornerShape(27.dp)).background(Brush.verticalGradient(daySky(landscapeIndex)))) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val far = Path().apply {
                    moveTo(0f, h * 0.64f); lineTo(w * 0.22f, h * 0.27f); lineTo(w * 0.39f, h * 0.56f)
                    lineTo(w * 0.57f, h * 0.19f); lineTo(w * 0.82f, h * 0.62f); lineTo(w, h * 0.39f)
                    lineTo(w, h); lineTo(0f, h); close()
                }
                drawPath(far, Color(0xFF678DA2).copy(alpha = 0.72f))
                val near = Path().apply {
                    moveTo(0f, h * 0.77f); lineTo(w * 0.18f, h * 0.54f); lineTo(w * 0.4f, h * 0.73f)
                    lineTo(w * 0.67f, h * 0.48f); lineTo(w, h * 0.78f); lineTo(w, h); lineTo(0f, h); close()
                }
                drawPath(near, Color(0xFF335D70).copy(alpha = 0.82f))
                drawRect(Color(0xFF6FA6AD).copy(alpha = 0.55f),
                    topLeft = androidx.compose.ui.geometry.Offset(0f, h * 0.78f),
                    size = androidx.compose.ui.geometry.Size(w, h * 0.22f))
            }
            Column(Modifier.align(Alignment.TopStart).padding(22.dp)) {
                Text(formatRussianWeekday(date).uppercase(Russian), color = Color.White.copy(alpha = 0.92f),
                    fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
                Text(date.dayOfMonth.toString(), fontFamily = GeistMono, fontSize = 72.sp,
                    fontWeight = FontWeight.Light, color = Color.White, lineHeight = 76.sp)
                Text("${date.month.getDisplayName(DateTextStyle.FULL_STANDALONE, Russian)} ${date.year}", color = Color.White, fontSize = 17.sp)
            }
            Row(Modifier.align(Alignment.BottomEnd).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onPrevious, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("‹") }
                TextButton(onClick = onNext, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("›") }
            }
            TextButton(onClick = onChangeBackground, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("Фон", fontSize = 12.sp) }
        }
        Spacer(Modifier.height(16.dp))
        DayAgenda(date, working, holiday, events, onStatus, onEvent)
        Spacer(Modifier.height(24.dp))
    }
}

private fun daySky(index: Int): List<Color> = when (index % 3) {
    1 -> listOf(Color(0xFF9BC3D6), Color(0xFF547C96), Color(0xFF214E63))
    2 -> listOf(Color(0xFFE8BFA2), Color(0xFF9D9A9A), Color(0xFF456579))
    else -> listOf(Color(0xFFB7D1E8), Color(0xFF7FA6B9), Color(0xFF3A657C))
}

@Composable
private fun DayAgenda(
    date: LocalDate, working: Boolean, holiday: String?, events: List<CalendarEvent>,
    onStatus: () -> Unit, onEvent: (CalendarEvent) -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(formatRussianWeekday(date), fontSize = 21.sp, fontWeight = FontWeight.Medium)
                Text(formatRussianDate(date), fontSize = 13.sp, color = Muted)
            }
            Surface(shape = RoundedCornerShape(12.dp), color = if (working) Soft else BlueSoft) {
                Text(if (working) "Рабочий" else "Выходной",
                    color = if (working) Color(0xFF46505D) else Blue, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Soft), shape = RoundedCornerShape(22.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(17.dp)) {
                if (holiday != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFE2A23A)))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(holiday, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("Праздничная дата", color = Muted, fontSize = 12.sp)
                        }
                    }
                    if (events.isNotEmpty()) Spacer(Modifier.height(13.dp))
                }
                if (events.isEmpty() && holiday == null) {
                    Text("Событий пока нет", fontSize = 15.sp, color = Muted)
                    Text("Нажмите +, чтобы добавить событие", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
                }
                events.forEachIndexed { index, event ->
                    if (index > 0 || holiday != null) Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onEvent(event) }.padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Blue))
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(event.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(if (event.allDay) "Весь день" else "${event.startTime} – ${event.endTime}", fontSize = 12.sp, color = Muted)
                        }
                        Text("›", color = Muted, fontSize = 20.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = Color(0xFFE8E9EC))
                TextButton(onClick = onStatus, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)) {
                    Text("Изменить статус дня", color = Blue, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusSheet(
    date: LocalDate, isWorking: Boolean, onDismiss: () -> Unit, onToggleDay: () -> Unit,
    onWeekWorking: (Boolean) -> Unit, onInvertWeek: () -> Unit, onShift: () -> Unit,
    onResetDay: () -> Unit, onResetMonth: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 26.dp)) {
            Text("График на ${formatRussianDate(date)}", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            Text(if (isWorking) "Сейчас: рабочий день" else "Сейчас: выходной", color = Muted, fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
            SheetAction("Изменить только этот день", if (isWorking) "Сделать выходным" else "Сделать рабочим", onToggleDay)
            SheetAction("Вся неделя · ПН–ВС", "Сделать рабочей", { onWeekWorking(true) })
            SheetAction("Вся неделя · ПН–ВС", "Сделать выходной", { onWeekWorking(false) })
            SheetAction("Вся неделя · ПН–ВС", "Инвертировать дни недели", onInvertWeek)
            SheetAction("Сдвинуть график с этой даты", "Продолжить цикл 2/2 отсюда", onShift)
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Hairline)
            SheetAction("Сбросить ручную правку", "Только выбранный день", onResetDay)
            SheetAction("Сбросить ручные правки", "Весь выбранный месяц", onResetMonth)
        }
    }
}

@Composable
private fun SheetAction(title: String, subtitle: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).clickable(onClick = onClick).padding(vertical = 11.dp)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Text(subtitle, fontSize = 12.sp, color = Muted)
    }
}

@Composable
private fun EventEditorDialog(
    event: CalendarEvent?, initialDate: LocalDate, onDismiss: () -> Unit,
    onSave: (CalendarEvent) -> Unit, onDelete: (Long) -> Unit
) {
    var title by remember(event?.id, initialDate) { mutableStateOf(event?.title.orEmpty()) }
    var type by remember(event?.id) { mutableStateOf(event?.type ?: "Мероприятие") }
    var allDay by remember(event?.id) { mutableStateOf(event?.allDay ?: false) }
    var startDate by remember(event?.id, initialDate) { mutableStateOf(formatRussianDate(event?.startDate ?: initialDate)) }
    var endDate by remember(event?.id, initialDate) { mutableStateOf(formatRussianDate(event?.endDate ?: initialDate)) }
    var startTime by remember(event?.id) { mutableStateOf(event?.startTime ?: "09:00") }
    var endTime by remember(event?.id) { mutableStateOf(event?.endTime ?: "10:00") }
    var repeatMode by remember(event?.id) { mutableStateOf(event?.repeat ?: "Никогда") }
    var reminder by remember(event?.id) { mutableIntStateOf(event?.reminderMinutes ?: 0) }
    var melody by remember(event?.id) { mutableStateOf(event?.melody ?: false) }
    var description by remember(event?.id) { mutableStateOf(event?.description.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    fun pickDate(current: String, onPicked: (String) -> Unit) {
        val date = parseCalendarDate(current) ?: initialDate
        DatePickerDialog(context, { _, year, month, day ->
            onPicked(formatRussianDate(LocalDate.of(year, month + 1, day)))
        }, date.year, date.monthValue - 1, date.dayOfMonth).show()
    }
    fun pickTime(current: String, onPicked: (String) -> Unit) {
        val time = runCatching { LocalTime.parse(current) }.getOrDefault(LocalTime.of(9, 0))
        TimePickerDialog(context, { _, hour, minute ->
            onPicked("%02d:%02d".format(hour, minute))
        }, time.hour, time.minute, true).show()
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(26.dp), color = Color.White, tonalElevation = 4.dp) {
            Column(Modifier.fillMaxWidth().heightIn(max = 690.dp).verticalScroll(rememberScrollState()).padding(19.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, contentPadding = PaddingValues(0.dp)) { Text("✕", color = Ink, fontSize = 20.sp) }
                    Text(if (event == null) "Новое событие" else "Изменить событие", modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = {
                        val start = parseCalendarDate(startDate)
                        val end = parseCalendarDate(endDate)
                        val startClock = runCatching { LocalTime.parse(startTime) }.getOrNull()
                        val endClock = runCatching { LocalTime.parse(endTime) }.getOrNull()
                        when {
                            title.isBlank() -> error = "Введите название события"
                            start == null || end == null -> error = "Проверьте дату в формате ДД.ММ.ГГГГ"
                            end.isBefore(start) -> error = "Окончание не может быть раньше начала"
                            !allDay && (startClock == null || endClock == null) -> error = "Укажите время в формате ЧЧ:ММ"
                            else -> onSave(CalendarEvent(
                                id = event?.id ?: 0L, title = title.trim(), type = type,
                                startDate = start, endDate = end, startTime = startClock?.toString() ?: "09:00",
                                endTime = endClock?.toString() ?: "10:00", allDay = allDay, repeat = repeatMode,
                                reminderMinutes = reminder, melody = melody, description = description.trim()
                            ))
                        }
                    }, contentPadding = PaddingValues(0.dp)) { Text("✓", color = Blue, fontSize = 23.sp, fontWeight = FontWeight.Medium) }
                }
                Text("Тип", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 7.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("Мероприятие", "День рождения", "Годовщина", "Событие").forEach { option ->
                        FilterChip(
                            selected = type == option,
                            onClick = { type = option },
                            label = { Text(option, fontSize = 10.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BlueSoft, selectedLabelColor = Blue)
                        )
                    }
                }
                Spacer(Modifier.height(9.dp))
                OutlinedTextField(value = title, onValueChange = { title = it; error = null }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Введите название события", color = Muted) }, singleLine = true, shape = RoundedCornerShape(15.dp))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Весь день", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = allDay, onCheckedChange = { allDay = it })
                }
                Text("Начало и окончание", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp, bottom = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedTextField(value = startDate, onValueChange = {}, readOnly = true,
                        modifier = Modifier.weight(1.25f),
                        trailingIcon = { IconButton(onClick = { pickDate(startDate) { startDate = it; error = null } }) {
                            Icon(Icons.Outlined.DateRange, contentDescription = "Выбрать дату")
                        } },
                        label = { Text("Начало · дата", fontSize = 10.sp) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                        textStyle = TextStyle(fontFamily = GeistMono, fontSize = 13.sp))
                    if (!allDay) {
                        OutlinedTextField(value = startTime, onValueChange = {}, readOnly = true,
                            modifier = Modifier.weight(0.75f),
                            trailingIcon = { IconButton(onClick = { pickTime(startTime) { startTime = it; error = null } }) {
                                Icon(Icons.Outlined.Today, contentDescription = "Выбрать время")
                            } },
                            label = { Text("Время", fontSize = 10.sp) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                            textStyle = TextStyle(fontFamily = GeistMono, fontSize = 13.sp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.padding(top = 7.dp)) {
                    OutlinedTextField(value = endDate, onValueChange = {}, readOnly = true,
                        modifier = Modifier.weight(1.25f),
                        trailingIcon = { IconButton(onClick = { pickDate(endDate) { endDate = it; error = null } }) {
                            Icon(Icons.Outlined.DateRange, contentDescription = "Выбрать дату")
                        } },
                        label = { Text("Окончание · дата", fontSize = 10.sp) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                        textStyle = TextStyle(fontFamily = GeistMono, fontSize = 13.sp))
                    if (!allDay) {
                        OutlinedTextField(value = endTime, onValueChange = {}, readOnly = true,
                            modifier = Modifier.weight(0.75f),
                            trailingIcon = { IconButton(onClick = { pickTime(endTime) { endTime = it; error = null } }) {
                                Icon(Icons.Outlined.Today, contentDescription = "Выбрать время")
                            } },
                            label = { Text("Время", fontSize = 10.sp) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                            textStyle = TextStyle(fontFamily = GeistMono, fontSize = 13.sp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                SelectOptionRow("Повтор", repeatMode, listOf("Никогда", "Каждый день", "Каждую неделю", "Каждый год")) { repeatMode = it }
                SelectOptionRow("Напоминания", when (reminder) {
                    5 -> "За 5 минут"; 15 -> "За 15 минут"; 60 -> "За 1 час"; 1440 -> "За 1 день"; else -> "Не напоминать"
                }, listOf("Не напоминать", "За 5 минут", "За 15 минут", "За 1 час", "За 1 день")) {
                    reminder = when (it) { "За 5 минут" -> 5; "За 15 минут" -> 15; "За 1 час" -> 60; "За 1 день" -> 1440; else -> 0 }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Напоминать мелодией", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = melody, onCheckedChange = { melody = it }, enabled = reminder > 0)
                }
                OutlinedTextField(value = description, onValueChange = { description = it }, modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                    label = { Text("Описание") }, minLines = 2, shape = RoundedCornerShape(15.dp))
                if (error != null) Text(error!!, color = Color(0xFFB3261E), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (event != null) TextButton(onClick = { onDelete(event.id) }) { Text("Удалить", color = Color(0xFFB3261E)) }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            val start = parseCalendarDate(startDate)
                            val end = parseCalendarDate(endDate)
                            val startClock = runCatching { LocalTime.parse(startTime) }.getOrNull()
                            val endClock = runCatching { LocalTime.parse(endTime) }.getOrNull()
                            when {
                                title.isBlank() -> error = "Введите название события"
                                start == null || end == null -> error = "Проверьте дату в формате ДД.ММ.ГГГГ"
                                end.isBefore(start) -> error = "Окончание не может быть раньше начала"
                                !allDay && (startClock == null || endClock == null) -> error = "Укажите время в формате ЧЧ:ММ"
                                else -> onSave(CalendarEvent(
                                    id = event?.id ?: 0L, title = title.trim(), type = type,
                                    startDate = start, endDate = end, startTime = startClock?.toString() ?: "09:00",
                                    endTime = endClock?.toString() ?: "10:00", allDay = allDay, repeat = repeatMode,
                                    reminderMinutes = reminder, melody = melody, description = description.trim()
                                ))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Blue), shape = RoundedCornerShape(14.dp)
                    ) { Text("Сохранить") }
                }
            }
        }
    }
}

@Composable
private fun SelectOptionRow(title: String, value: String, options: List<String>, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { expanded = true }.padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 14.sp)
            Text(value, fontSize = 13.sp, color = Blue)
            Text("  ⌄", color = Muted, fontSize = 15.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onSelected(option); expanded = false })
            }
        }
    }
}
