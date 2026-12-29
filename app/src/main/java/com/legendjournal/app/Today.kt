package com.legendjournal.app

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val STEPS = listOf("Morning prayer", "Yesterday’s log", "Top 3 tasks", "Timeline",
    "Journal and photos", "Mood, question and gratitude", "Night prayer and reflection")

private class Status(val done: List<Boolean>, val quests: Int, val total: Int, val start: String)

private fun status(dao: JournalDao, day: String): Status {
    fun has(name: String) = !dao.setting(name).isNullOrBlank()
    val yesterday = LocalDate.parse(day).minusDays(1).toString()
    val ids = traitsFrom(traitNames(dao)).map { it.id }.filter { it != 8 }
    return Status(listOf(
        has("prayed_$day"),
        dao.entriesNow(yesterday).isNotEmpty(),
        (1..3).any { has("task${it}_$day") },
        dao.entriesNow(day).isNotEmpty(),
        !dao.page(day).isNullOrBlank() || dao.matching("photo_${day}_*").isNotEmpty(),
        has("mood_$day") && has("a_$day") && (1..3).any { has("g${it}_$day") },
        has("r_$day")
    ), ids.count { dao.setting("done_${day}_$it").let { v -> v == "1" || v == "rest" } }, ids.size, dao.setting("start_date").orEmpty())
}

@Composable fun Today(dao: JournalDao, day: String, openTraits: () -> Unit, guide: (Int) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(-1) }
    if (step >= 0) {
        BackHandler { step = -1 }
        TextButton({ step = -1 }) { Text("◀ Back to checklist") }
        Text(STEPS[step], style = MaterialTheme.typography.headlineSmall)
        when (step) {
            0 -> PrayerStep(dao, "morning_prayer") {
                writer.launch { dao.save(Setting("prayed_$day", "1")) }
                step = -1
            }
            1 -> Timeline(dao, LocalDate.parse(day).minusDays(1).toString())
            2 -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (n in 1..3) Saved(dao, "task${n}_$day", "Task $n")
            }
            3 -> Timeline(dao, day)
            4 -> Journal(dao, day)
            5 -> Reflect(dao, day, 4)
            else -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PrayerStep(dao, "night_prayer", null)
                Saved(dao, "r_$day", "A short reflection on today", 3)
            }
        }
        return
    }
    var data by remember { mutableStateOf<Status?>(null) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) { data = writer.async { status(dao, day) }.await() }
    val now = data ?: return
    val count = now.done.count { it }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(progress = { count / 7f }, modifier = Modifier.size(72.dp), strokeWidth = 8.dp,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant)
                Text("$count/7", style = MaterialTheme.typography.titleMedium)
            }
            Column {
                Text(if (count == 7) "Your day is complete." else "One small step at a time.", style = MaterialTheme.typography.titleMedium)
                if (day == LocalDate.now().toString()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip({ guide(1) }, label = { Text("▶ Morning") })
                    AssistChip({ guide(2) }, label = { Text("▶ Evening") })
                }
            }
        }
        StartDate(day, now.start) { chosen ->
            writer.launch { dao.save(Setting("start_date", chosen)) }
            version++
        }
        STEPS.forEachIndexed { i, title ->
            Card(Modifier.fillMaxWidth().clickable { step = i },
                colors = CardDefaults.cardColors(containerColor = if (now.done[i]) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer)) {
                Row(Modifier.padding(16.dp)) {
                    Text(if (now.done[i]) "✓" else "○", Modifier.width(28.dp), color = MaterialTheme.colorScheme.primary)
                    Text(title, Modifier.weight(1f))
                    Text("›")
                }
            }
        }
        BigButton("Quests and goals: ${now.quests} of ${now.total} done", Modifier.fillMaxWidth(), openTraits)
    }
}

/** Your starting point. Shows which day of the journey you are looking at. */
@Composable private fun StartDate(day: String, start: String, save: (String) -> Unit) {
    val context = LocalContext.current
    fun pick() {
        val shown = if (start.isBlank()) LocalDate.now() else LocalDate.parse(start)
        DatePickerDialog(context, { _, y, m, d -> save(LocalDate.of(y, m + 1, d).toString()) },
            shown.year, shown.monthValue - 1, shown.dayOfMonth).show()
    }
    Panel {
        if (start.isBlank()) {
            Text("When does your journey begin?", style = MaterialTheme.typography.titleMedium)
            BigButton("Set my start date", Modifier.fillMaxWidth()) { pick() }
        } else {
            val first = LocalDate.parse(start)
            val gap = ChronoUnit.DAYS.between(first, LocalDate.parse(day))
            Text(when {
                gap >= 0 -> "Day ${gap + 1} of your journey"
                gap == -1L -> "Your journey starts in 1 day"
                else -> "Your journey starts in ${-gap} days"
            }, style = MaterialTheme.typography.titleLarge)
            Text("Since " + first.format(DateTimeFormatter.ofPattern("MMMM d, yyyy")))
            Row {
                TextButton({ pick() }) { Text("Change date") }
                TextButton({ save("") }) { Text("Remove") }
            }
        }
    }
}

@Composable private fun PrayerStep(dao: JournalDao, name: String, prayed: (() -> Unit)?) {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { text = writer.async { dao.setting(name).orEmpty() }.await() }
    Text(text.ifBlank { "Write your own prayer in the Prayers tab, and it will appear here." },
        style = MaterialTheme.typography.bodyLarge)
    if (prayed != null) BigButton("Amen", Modifier.fillMaxWidth(), prayed)
}
