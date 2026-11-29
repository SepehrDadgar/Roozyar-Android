package com.sepehr.timebox

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.calendar.saturdayBasedDayIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/*
 * One time grid for the whole app (Calendar day / 3-day / week, and the Time Box day timeline).
 *  - Pinch with two fingers to zoom the hours. The point under your fingers stays put.
 *  - Long-press and drag on a day column to choose a time range (snaps to 15 minutes).
 *  - Overlapping items are laid out side by side instead of hiding each other.
 */

/** Something that occupies time on the grid. [tag] carries the source object back to click handlers. */
data class GridEvent(
    val title: String,
    val subtitle: String,
    val startMillis: Long,
    val endMillis: Long,
    val colorHex: String,
    val allDay: Boolean = false,
    val done: Boolean = false,
    val tag: Any? = null
)

private const val DefaultHourHeightDp = 60f
private const val MinHourHeightDp = 26f
private const val MaxHourHeightDp = 170f
private const val SnapMinutes = 15

private val EventTitleStyle = TextStyle(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold)
private val EventSubtitleStyle = TextStyle(fontSize = 9.sp, lineHeight = 11.sp)
private val GutterLabelStyle = TextStyle(fontSize = 10.sp, lineHeight = 12.sp)

/** Hour height shared by Calendar and Time Box, remembered between launches. */
@Composable
fun rememberHourHeightState(): MutableState<Dp> {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("daymark_settings", Context.MODE_PRIVATE) }
    val state = remember {
        mutableStateOf(preferences.getFloat("hour_height_dp", DefaultHourHeightDp).coerceIn(MinHourHeightDp, MaxHourHeightDp).dp)
    }
    LaunchedEffect(state.value) {
        delay(600)
        preferences.edit().putFloat("hour_height_dp", state.value.value).apply()
    }
    return state
}

private data class GridSelection(val date: LocalDate, val anchor: Int, val current: Int) {
    /** Selected range in minutes of the day: at least 30 minutes, inside the grid. */
    fun range(minBound: Int, maxBound: Int): Pair<Int, Int> {
        var low = minOf(anchor, current)
        var high = maxOf(anchor, current) + SnapMinutes
        if (high - low < 30) high = low + 30
        if (high > maxBound) {
            high = maxBound
            low = minOf(low, high - 30).coerceAtLeast(minBound)
        }
        return low to high
    }
}

private data class PlacedEvent(val event: GridEvent, val startMinute: Int, val endMinute: Int, val column: Int, val columns: Int)

/**
 * @param selfScroll true when the grid owns the vertical scroll (Calendar). false when it sits inside a
 * page that scrolls (Time Box); then [scrollState] must be that page's scroll state so zoom can keep its anchor.
 */
@Composable
fun TimeGrid(
    dates: List<LocalDate>,
    events: List<GridEvent>,
    hourHeight: Dp,
    onHourHeightChange: (Dp) -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    selfScroll: Boolean = true,
    startHour: Int = 0,
    endHour: Int = 24,
    showDayHeader: Boolean = true,
    onDateClick: ((LocalDate) -> Unit)? = null,
    onEventClick: ((GridEvent) -> Unit)? = null,
    onRangeSelected: ((LocalDate, Int, Int) -> Unit)? = null
) {
    val zone = ZoneId.systemDefault()
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val hourPx = with(density) { hourHeight.toPx() }
    val gridStartMinute = startHour * 60
    val gridEndMinute = endHour * 60
    val gridHeight = hourHeight * (endHour - startHour).toFloat()
    val gutter = 44.dp

    var selection by remember { mutableStateOf<GridSelection?>(null) }
    val latestHourHeight by rememberUpdatedState(hourHeight)
    val latestOnHourHeightChange by rememberUpdatedState(onHourHeightChange)
    val latestOnRangeSelected by rememberUpdatedState(onRangeSelected)

    // Start near "now" (or 07:00) the first time the grid is shown; never re-scroll while zooming or paging.
    LaunchedEffect(Unit) {
        if (selfScroll && scrollState.value == 0) {
            snapshotFlow { scrollState.maxValue }.first { it > 0 }
            val now = LocalTime.now()
            val focusMinute = if (dates.contains(LocalDate.now())) now.hour * 60 + now.minute - 60 else 7 * 60
            val target = ((focusMinute - gridStartMinute).coerceAtLeast(0) / 60f * hourPx).toInt()
            scrollState.scrollTo(target.coerceAtMost(scrollState.maxValue))
        }
    }

    // Two-finger pinch. Handled in the Initial pass so the scroller never sees (and fights) the gesture.
    val zoomModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) {
                    val zoom = event.calculateZoom()
                    if (zoom != 1f) {
                        val old = latestHourHeight.value
                        val new = (old * zoom).coerceIn(MinHourHeightDp, MaxHourHeightDp)
                        if (new != old) {
                            val focalY = event.calculateCentroid(useCurrent = true).y
                            val base = if (selfScroll) scrollState.value.toFloat() else 0f
                            scrollState.dispatchRawDelta((base + focalY) * (new / old - 1f))
                            latestOnHourHeightChange(new.dp)
                        }
                    }
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }

    Column(modifier) {
        if (showDayHeader) {
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(gutter))
                dates.forEach { date ->
                    val isToday = date == LocalDate.now()
                    val allDayEvents = events.filter { it.allDay && touchesDate(it, date, zone) }
                    Column(
                        Modifier.weight(1f)
                            .then(if (onDateClick != null) Modifier.clickable { onDateClick(date) } else Modifier)
                            .padding(vertical = 4.dp, horizontal = 1.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            if (dates.size <= 3) JalaliDate.weekdayName(date.saturdayBasedDayIndex()) else JalaliDate.weekdayShort(date.saturdayBasedDayIndex()),
                            maxLines = 1,
                            softWrap = false,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isToday) scheme.primary else scheme.onSurfaceVariant
                        )
                        Box(
                            Modifier.size(30.dp).background(if (isToday) scheme.primary else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${JalaliDate.from(date).day}",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isToday) scheme.onPrimary else scheme.onSurface
                            )
                        }
                        if (dates.size <= 3) {
                            Text(date.format(DateTimeFormatter.ofPattern("d MMM")), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                        allDayEvents.take(2).forEach { event ->
                            Surface(color = parseHexColor(event.colorHex).copy(alpha = .22f), shape = RoundedCornerShape(5.dp)) {
                                Text(
                                    event.title,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    style = EventSubtitleStyle,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            Hairline()
        }

        val bodyModifier = Modifier.fillMaxWidth()
            .then(zoomModifier)
            .then(if (selfScroll) Modifier.weight(1f).verticalScroll(scrollState) else Modifier)

        Row(bodyModifier) {
            // Hour labels
            Box(Modifier.width(gutter).height(gridHeight)) {
                for (index in 1 until (endHour - startHour)) {
                    Text(
                        "%02d:00".format(startHour + index),
                        modifier = Modifier.align(Alignment.TopEnd).offset(y = hourHeight * index.toFloat() - 6.dp).padding(end = 6.dp),
                        style = GutterLabelStyle,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            dates.forEach { date ->
                val placed = placeEvents(events.filter { !it.allDay }, date, zone, gridStartMinute, gridEndMinute)
                val lineColor = scheme.outlineVariant
                Box(
                    Modifier.weight(1f).height(gridHeight)
                        .then(
                            if (onRangeSelected != null) {
                                Modifier.pointerInput(date, hourPx, gridStartMinute, gridEndMinute) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { offset ->
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val minute = snapMinute(offset.y, hourPx, gridStartMinute, gridEndMinute)
                                            selection = GridSelection(date, minute, minute)
                                        },
                                        onDrag = { change, _ ->
                                            val current = selection
                                            if (current != null) {
                                                selection = current.copy(current = snapMinute(change.position.y, hourPx, gridStartMinute, gridEndMinute))
                                            }
                                            change.consume()
                                        },
                                        onDragEnd = {
                                            val finished = selection
                                            selection = null
                                            if (finished != null) {
                                                val (start, end) = finished.range(gridStartMinute, gridEndMinute)
                                                latestOnRangeSelected?.invoke(finished.date, start, end - start)
                                            }
                                        },
                                        onDragCancel = { selection = null }
                                    )
                                }
                            } else Modifier
                        )
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        val hours = endHour - startHour
                        val showHalfHours = hourPx >= 44.dp.toPx()
                        for (hour in 0..hours) {
                            val y = hour * hourPx
                            drawLine(lineColor.copy(alpha = .8f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                            if (showHalfHours && hour < hours) {
                                drawLine(lineColor.copy(alpha = .35f), Offset(0f, y + hourPx / 2f), Offset(size.width, y + hourPx / 2f), .6.dp.toPx())
                            }
                        }
                        drawLine(lineColor.copy(alpha = .6f), Offset(size.width - 1.dp.toPx(), 0f), Offset(size.width - 1.dp.toPx(), size.height), 1.dp.toPx())
                    }

                    placed.forEach { item ->
                        val top = hourHeight * ((item.startMinute - gridStartMinute) / 60f)
                        val height = (hourHeight * ((item.endMinute - item.startMinute) / 60f)).coerceAtLeast(22.dp)
                        Row(Modifier.fillMaxWidth().offset(y = top).height(height)) {
                            if (item.column > 0) Spacer(Modifier.weight(item.column.toFloat()))
                            EventBlock(
                                event = item.event,
                                height = height,
                                modifier = Modifier.weight(1f),
                                onClick = onEventClick?.let { handler -> { handler(item.event) } }
                            )
                            val after = item.columns - item.column - 1
                            if (after > 0) Spacer(Modifier.weight(after.toFloat()))
                        }
                    }

                    val now = LocalTime.now()
                    val nowMinute = now.hour * 60 + now.minute
                    if (date == LocalDate.now() && nowMinute in gridStartMinute..gridEndMinute) {
                        val y = hourHeight * ((nowMinute - gridStartMinute) / 60f)
                        Box(Modifier.fillMaxWidth().offset(y = y).height(2.dp).background(scheme.error))
                        Box(Modifier.offset(y = y - 3.dp).size(8.dp).background(scheme.error, CircleShape))
                    }

                    val active = selection
                    if (active != null && active.date == date) {
                        val (start, end) = active.range(gridStartMinute, gridEndMinute)
                        val shape = RoundedCornerShape(6.dp)
                        Box(
                            Modifier.fillMaxWidth()
                                .offset(y = hourHeight * ((start - gridStartMinute) / 60f))
                                .height(hourHeight * ((end - start) / 60f))
                                .padding(1.dp)
                                .background(scheme.primary.copy(alpha = .22f), shape)
                                .border(1.5.dp, scheme.primary, shape)
                        ) {
                            Text(
                                "${formatTime(start)} – ${formatTime(end)}",
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                style = EventSubtitleStyle,
                                color = scheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventBlock(event: GridEvent, height: Dp, modifier: Modifier, onClick: (() -> Unit)?) {
    val color = parseHexColor(event.colorHex)
    val shape = RoundedCornerShape(6.dp)
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxHeight().padding(1.dp)
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = color.copy(alpha = if (event.done) .12f else .22f),
        border = BorderStroke(1.dp, color.copy(alpha = .55f))
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(color, RoundedCornerShape(3.dp)))
            Column {
                Text(
                    event.title,
                    style = EventTitleStyle,
                    color = if (event.done) scheme.onSurfaceVariant else scheme.onSurface,
                    textDecoration = if (event.done) TextDecoration.LineThrough else null,
                    maxLines = if (height < 40.dp) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (height >= 40.dp && event.subtitle.isNotBlank()) {
                    Text(event.subtitle, style = EventSubtitleStyle, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun snapMinute(y: Float, hourPx: Float, minBound: Int, maxBound: Int): Int {
    val raw = minBound + (y / hourPx * 60f).toInt()
    return ((raw / SnapMinutes) * SnapMinutes).coerceIn(minBound, maxBound - SnapMinutes)
}

private fun touchesDate(event: GridEvent, date: LocalDate, zone: ZoneId): Boolean {
    val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val nextStart = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return event.startMillis < nextStart && event.endMillis > dayStart
}

/** Minutes-of-day range this event covers on [date], clipped to the grid; null if it is not visible that day. */
private fun minutesOnDate(event: GridEvent, date: LocalDate, zone: ZoneId, minBound: Int, maxBound: Int): Pair<Int, Int>? {
    val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val nextStart = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    // Zero-length events still get a visible 15 minutes, but ONLY on the day(s) they really occupy.
    val eventEnd = maxOf(event.endMillis, event.startMillis + 15 * 60_000L)
    if (event.startMillis >= nextStart || eventEnd <= dayStart) return null
    val start = maxOf(event.startMillis, dayStart)
    val end = minOf(eventEnd, nextStart)
    val startMinute = ((start - dayStart) / 60_000L).toInt().coerceAtLeast(minBound)
    val endMinute = ((end - dayStart) / 60_000L).toInt().coerceAtMost(maxBound)
    return if (endMinute > startMinute) startMinute to endMinute else null
}

/** Side-by-side layout for overlapping events (same idea as Google Calendar). */
private fun placeEvents(events: List<GridEvent>, date: LocalDate, zone: ZoneId, minBound: Int, maxBound: Int): List<PlacedEvent> {
    val visible = events.mapNotNull { event ->
        minutesOnDate(event, date, zone, minBound, maxBound)?.let { (start, end) -> Triple(event, start, end) }
    }.sortedWith(compareBy({ it.second }, { -it.third }))

    val result = ArrayList<PlacedEvent>()
    var cluster = ArrayList<Triple<GridEvent, Int, Int>>()
    var clusterEnd = Int.MIN_VALUE

    fun flush() {
        if (cluster.isEmpty()) return
        val columnEnds = ArrayList<Int>()
        val assigned = ArrayList<Int>()
        cluster.forEach { item ->
            var column = columnEnds.indexOfFirst { it <= item.second }
            if (column == -1) {
                columnEnds.add(item.third)
                column = columnEnds.size - 1
            } else {
                columnEnds[column] = item.third
            }
            assigned.add(column)
        }
        cluster.forEachIndexed { index, item ->
            result.add(PlacedEvent(item.first, item.second, item.third, assigned[index], columnEnds.size))
        }
        cluster = ArrayList()
        clusterEnd = Int.MIN_VALUE
    }

    visible.forEach { item ->
        if (cluster.isNotEmpty() && item.second >= clusterEnd) flush()
        cluster.add(item)
        clusterEnd = maxOf(clusterEnd, item.third)
    }
    flush()
    return result
}
