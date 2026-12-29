package com.legendjournal.app

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

// Kept outside the screen, so you return to the same place after editing.
private object Where {
    var view by mutableIntStateOf(0)
    var selected by mutableStateOf<String?>(null)
    var month by mutableStateOf(YearMonth.now())
    var word by mutableStateOf("")
    var from by mutableStateOf("2000-01-01")
    var to by mutableStateOf(LocalDate.now().toString())
    var trait by mutableIntStateOf(-1)
}

/** Reads in the background, after any save that is still waiting. */
@Composable private fun <T> load(vararg keys: Any?, read: () -> T): T? {
    var value by remember(*keys) { mutableStateOf<T?>(null) }
    LaunchedEffect(*keys) { value = writer.async { read() }.await() }
    return value
}

@Composable fun Past(dao: JournalDao, open: (String, Int) -> Unit) {
    val selected = Where.selected
    if (selected != null) {
        BackHandler { Where.selected = null }
        Day(dao, selected, open)
        return
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Calendar", "Month", "Year", "Search", "On this day", "Mood").forEachIndexed { i, name ->
            FilterChip(Where.view == i, { Where.view = i }, label = { Text(name) })
        }
    }
    when (Where.view) {
        0 -> Calendar(dao)
        1 -> Month(dao)
        2 -> Year(dao)
        3 -> Search(dao)
        4 -> OnThisDay(dao)
        else -> {
            Stepper(Where.month.format(MONTH), { Where.month = Where.month.minusMonths(1) }, { Where.month = Where.month.plusMonths(1) })
            MoodChart(dao, Where.month)
        }
    }
}

@Composable private fun Stepper(title: String, back: () -> Unit, next: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(back) { Text("◀") }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        TextButton(next) { Text("▶") }
    }
}

private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy")
private fun YearMonth.first() = atDay(1).toString()
private fun YearMonth.last() = atEndOfMonth().toString()

@Composable private fun Calendar(dao: JournalDao) {
    val month = Where.month
    val marked = load(month) { dao.logged(month.first(), month.last()).map { it.date }.toSet() } ?: emptySet()
    Stepper(month.format(MONTH), { Where.month = month.minusMonths(1) }, { Where.month = month.plusMonths(1) })
    Row { listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach { Text(it, Modifier.weight(1f)) } }
    val blank = month.atDay(1).dayOfWeek.value - 1
    val cells = List(blank) { 0 } + (1..month.lengthOfMonth()).toList()
    cells.chunked(7).forEach { week ->
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0..6) {
                val number = week.getOrElse(i) { 0 }
                if (number == 0) Spacer(Modifier.weight(1f)) else {
                    val date = month.atDay(number).toString()
                    val has = date in marked
                    Box(Modifier.weight(1f).height(48.dp)
                        .background(if (has) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                        .clickable { Where.selected = date }, contentAlignment = Alignment.Center) {
                        Text("$number", color = if (has) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable private fun Month(dao: JournalDao) {
    val names = load(Unit) { traitNames(dao) } ?: return
    val month = Where.month
    Stepper(month.format(MONTH), { Where.month = month.minusMonths(1) }, { Where.month = month.plusMonths(1) })
    val data = load(month) {
        Triple(dao.logged(month.first(), month.last()).size,
            dao.done(month.first(), month.last()).associate { it.name to it.content },
            dao.gratitudes(month.first(), month.last()))
    } ?: return
    val (days, done, thanks) = data
    val traits = traitsFrom(names)
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text("Days logged: $days") }
        item { Text("Trait points earned", style = MaterialTheme.typography.titleMedium) }
        items(traits) { Text("${it.name}: ${points(done, it.id)}") }
        item { Text("Gratitude highlights", style = MaterialTheme.typography.titleMedium) }
        items(thanks) { hit -> HitRow(hit) }
    }
}

@Composable private fun Year(dao: JournalDao) {
    val names = load(Unit) { traitNames(dao) } ?: return
    val traits = traitsFrom(names)
    val year = Where.month.year
    Stepper("$year", { Where.month = Where.month.minusYears(1) }, { Where.month = Where.month.plusYears(1) })
    val data = load(year) {
        dao.logged("$year-01-01", "$year-12-31").associate { it.date to it.n } to
            dao.done("$year-01-01", "$year-12-31").associate { it.name to it.content }
    } ?: return
    val (counts, done) = data
    val gold = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val monthly = remember(done, names) {
        (1..12).map { m -> done.filterKeys { it.substring(10, 12).toInt() == m } }
            .let { months -> traits.map { trait -> months.map { points(it, trait.id) } } }
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        item { Text("${counts.size} days logged. Brighter squares have more in them.") }
        items((1..12).toList()) { m ->
            val month = YearMonth.of(year, m)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(month.format(DateTimeFormatter.ofPattern("MMM")), Modifier.width(36.dp), style = MaterialTheme.typography.labelSmall)
                for (d in 1..31) {
                    if (d > month.lengthOfMonth()) Spacer(Modifier.weight(1f)) else {
                        val date = month.atDay(d).toString()
                        val n = counts[date] ?: 0
                        Box(Modifier.weight(1f).height(16.dp)
                            .background(if (n == 0) empty else gold.copy(alpha = (0.3f + n * 0.1f).coerceAtMost(1f)))
                            .clickable { Where.selected = date })
                    }
                }
            }
        }
        item { Text("Trait growth, January to December", style = MaterialTheme.typography.titleMedium) }
        val top = maxOf(1, monthly.maxOf { it.max() })
        items(traits.indices.toList()) { i ->
            Text("${traits[i].name}: +${monthly[i].sum()} pts")
            Row(Modifier.height(40.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                monthly[i].forEach { Box(Modifier.weight(1f).height((2 + 38 * it / top).dp).background(gold)) }
            }
        }
    }
}

@Composable private fun HitRow(hit: Hit) {
    Column(Modifier.fillMaxWidth().clickable { Where.selected = hit.date }.padding(vertical = 8.dp)) {
        Text(hit.date, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(hit.text, maxLines = 3)
    }
}

@Composable private fun DateButton(label: String, value: String, pick: (String) -> Unit) {
    val context = LocalContext.current
    TextButton({
        val date = LocalDate.parse(value)
        DatePickerDialog(context, { _, y, m, d -> pick(LocalDate.of(y, m + 1, d).toString()) },
            date.year, date.monthValue - 1, date.dayOfMonth).show()
    }) { Text("$label: $value") }
}

@Composable private fun Search(dao: JournalDao) {
    val traits = traitsFrom(load(Unit) { traitNames(dao) } ?: emptyMap())
    OutlinedTextField(Where.word, { Where.word = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Search a word, e.g. school") })
    Row {
        DateButton("From", Where.from) { Where.from = it }
        DateButton("To", Where.to) { Where.to = it }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        traits.filter { it.id != 8 }.forEach {
            FilterChip(Where.trait == it.id, { Where.trait = if (Where.trait == it.id) -1 else it.id }, label = { Text(it.name) })
        }
    }
    val word = Where.word.trim()
    val trait = Where.trait
    val from = Where.from
    val to = Where.to
    if (word.isEmpty() && trait < 0) { Text("Type a word or pick a trait."); return }
    val hits = load(word, trait, from, to) {
        val days = if (trait < 0) null else dao.done(from, to)
            .filter { it.name.endsWith("_$trait") && (it.content == "1" || it.content == "rest") }
            .map { it.name.substring(5, 15) }.toSet()
        if (word.isEmpty()) days.orEmpty().sortedDescending().map { Hit(it, "Completed: " + traits.firstOrNull { t -> t.id == trait }?.name.orEmpty()) }
        else dao.search(word, from, to).filter { days == null || it.date in days }
    } ?: return
    Text(if (hits.size > 200) "Showing the newest 200 of ${hits.size}" else "${hits.size} found")
    LazyColumn(Modifier.fillMaxSize()) { items(hits.take(200)) { HitRow(it) } }
}

@Composable private fun OnThisDay(dao: JournalDao) {
    val today = LocalDate.now()
    val hits = load(today) {
        dao.logged("2000-01-01", today.minusDays(1).toString())
            .filter { it.date.substring(8) == today.toString().substring(8) }
            .map { day ->
                val text = dao.page(day.date)?.takeIf { it.isNotBlank() }
                    ?: dao.entriesNow(day.date).joinToString(", ") { it.text }.ifBlank { "Tap to see this day" }
                Hit(day.date, text)
            }
    } ?: return
    Text("Day ${today.dayOfMonth} in past months and years")
    if (hits.isEmpty()) Text("Nothing yet. Your memories will gather here.")
    LazyColumn(Modifier.fillMaxSize()) { items(hits) { HitRow(it) } }
}

private class DayData(val entries: List<Entry>, val page: String, val values: Map<String, String>)

@Composable private fun Day(dao: JournalDao, date: String, open: (String, Int) -> Unit) {
    val data = load(date) {
        val ids = traitsFrom(traitNames(dao)).map { it.id }
        val keys = listOf("q", "a", "g1", "g2", "g3", "r").map { "${it}_$date" } +
            listOf("mood_$date") + (1..3).map { "task${it}_$date" } + ids.map { "done_${date}_$it" } + ids.map { "quest_$it" } + ids.map { "tname_$it" }
        DayData(dao.entriesNow(date), dao.page(date) ?: "", keys.mapNotNull { k -> dao.setting(k)?.let { k to it } }.toMap())
    } ?: return
    fun value(key: String) = data.values["${key}_$date"].orEmpty()
    TextButton({ Where.selected = null }) { Text("◀ Back to My Past") }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text(date, style = MaterialTheme.typography.titleLarge) }
        item { Heading("Timeline") { open(date, 0) } }
        items(data.entries) { Text("${clock(it.minute)}  ${it.text}") }
        item { Text("Mood: " + (value("mood").toIntOrNull()?.let { FACES.getOrNull(it - 1) } ?: "—")) }
        item { Heading("Journal") { open(date, 1) } }
        item { Column { Photos(dao, date, false) } }
        item { Text(data.page.ifBlank { "—" }) }
        item { Heading("Question, gratitude and reflection") { open(date, 2) } }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(value("q").ifBlank { "No question that day" })
                Text(value("a").ifBlank { "—" })
                Text("Grateful for: " + listOf("g1", "g2", "g3").map { value(it) }.filter { it.isNotBlank() }.joinToString(", ").ifBlank { "—" })
                Text("Reflection: " + value("r").ifBlank { "—" })
            }
        }
        item { Heading("Quests") { open(date, 3) } }
        items(traitsFrom(data.values).filter { data.values["done_${date}_${it.id}"].let { v -> v == "1" || v == "rest" } }) {
            val quest = data.values["quest_${it.id}"] ?: it.quest
            Text("✓ ${it.name}: $quest" + if (data.values["done_${date}_${it.id}"] == "rest") " (rest day)" else "")
        }
        items((1..3).map { value("task$it") }.filter { it.isNotBlank() }) { Text("Planned task: $it") }
    }
}

@Composable private fun Heading(title: String, edit: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(edit) { Text("Edit") }
    }
}
