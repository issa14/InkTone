package com.inktone.core.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * Jour du calendrier de lecture, selon le temps lu rapporté à l'objectif
 * quotidien : la teinte ne dépend pas du jour le plus lu, qu'une journée de
 * cinq heures écraserait.
 */
enum class ReadingDayState {
    NOT_READ,

    /** Lu, moins de la moitié de l'objectif. */
    READ_UNDER_HALF,

    /** Lu, au moins la moitié de l'objectif sans l'atteindre. */
    READ_OVER_HALF,
    GOAL_REACHED,
    FUTURE,
    ;

    val isRead: Boolean get() = this == READ_UNDER_HALF || this == READ_OVER_HALF || this == GOAL_REACHED
}

data class ReadingDay(val dayOfMonth: Int, val state: ReadingDayState, val isToday: Boolean)

/**
 * Un mois, semaines du lundi au dimanche : [leadingBlanks] cases vides avant le 1er,
 * puis un [ReadingDay] par jour du mois.
 */
data class ReadingMonth(val title: String, val leadingBlanks: Int, val days: List<ReadingDay>) {
    val readDays: Int get() = days.count { it.state.isRead }
    val goalDays: Int get() = days.count { it.state == ReadingDayState.GOAL_REACHED }
}

/**
 * Construit [month] depuis les minutes lues par jour (lecture et écoute ensemble,
 * comme pour l'objectif). Les jours après [today] sont à venir.
 */
fun buildReadingMonth(
    month: YearMonth,
    today: LocalDate,
    minutesByDate: Map<LocalDate, Long>,
    dailyGoalMinutes: Int,
): ReadingMonth {
    val goal = dailyGoalMinutes.coerceAtLeast(1).toLong()
    val first = month.atDay(1)
    val days = (1..month.lengthOfMonth()).map { dayOfMonth ->
        val date = month.atDay(dayOfMonth)
        val minutes = minutesByDate[date] ?: 0L
        val state = when {
            date.isAfter(today) -> ReadingDayState.FUTURE
            minutes >= goal -> ReadingDayState.GOAL_REACHED
            minutes * 2 >= goal -> ReadingDayState.READ_OVER_HALF
            minutes > 0 -> ReadingDayState.READ_UNDER_HALF
            else -> ReadingDayState.NOT_READ
        }
        ReadingDay(dayOfMonth, state, isToday = date == today)
    }
    val title = month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.FRENCH)
        .replaceFirstChar { it.titlecase(Locale.FRENCH) } + " " + month.year
    return ReadingMonth(title, leadingBlanks = first.dayOfWeek.value - 1, days = days)
}

/**
 * Calendrier d'un mois : sous le numéro de chaque jour lu, une flamme, pleine si
 * l'objectif est atteint, atténuée sinon. Aujourd'hui est cerclé.
 * Une seule annonce pour TalkBack plutôt que trente cases.
 */
@Composable
fun ReadingCalendar(month: ReadingMonth, modifier: Modifier = Modifier) {
    val summary = "${month.title} : ${month.readDays} jours de lecture, objectif atteint ${month.goalDays} jours"
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary }) {
        Text(month.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = InkToneSpacing.sm)) {
            WeekdayInitials.forEach { initial ->
                Text(
                    initial,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val cells = List(month.leadingBlanks) { null } + month.days
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                (0 until 7).forEach { i ->
                    Box(Modifier.weight(1f).height(CalendarCellHeight), contentAlignment = Alignment.Center) {
                        week.getOrNull(i)?.let { CalendarDay(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDay(day: ReadingDay) {
    val primary = MaterialTheme.colorScheme.primary
    // Le numéro reste lisible : la flamme se pose dessous, comme le point d'un agenda.
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(CalendarNumberSize)
                .then(if (day.isToday) Modifier.border(1.5.dp, primary, CircleShape) else Modifier),
        ) {
            Text(
                day.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
                    .copy(alpha = if (day.state == ReadingDayState.FUTURE) 0.4f else 1f),
            )
        }
        Box(Modifier.size(CalendarFlameSize), contentAlignment = Alignment.Center) {
            if (day.state.isRead) {
                AppIcon(
                    AppSymbol.Flame,
                    contentDescription = null,
                    tint = if (day.state == ReadingDayState.GOAL_REACHED) primary else primary.copy(alpha = 0.35f),
                    modifier = Modifier.size(CalendarFlameSize),
                )
            }
        }
    }
}

private val WeekdayInitials = listOf("L", "M", "M", "J", "V", "S", "D")
private val CalendarCellHeight = 40.dp
private val CalendarNumberSize = 24.dp
private val CalendarFlameSize = 14.dp
