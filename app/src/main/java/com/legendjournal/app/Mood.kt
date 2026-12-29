package com.legendjournal.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.YearMonth

val FACES = listOf("😞", "😕", "😐", "🙂", "😄")

@Composable fun MoodPicker(dao: JournalDao, day: String) {
    var mood by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { mood = writer.async { dao.setting("mood_$day").orEmpty() }.await() }
    Text("How was your mood?", style = MaterialTheme.typography.titleLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        FACES.forEachIndexed { i, face ->
            val value = "${i + 1}"
            FilterChip(mood == value, {
                mood = if (mood == value) "" else value
                val chosen = mood
                writer.launch { dao.save(Setting("mood_$day", chosen)) }
            }, label = { Text(face, style = MaterialTheme.typography.titleLarge) })
        }
    }
}

/** One dot per logged day. Higher is brighter mood. */
@Composable fun MoodChart(dao: JournalDao, month: YearMonth) {
    var moods by remember(month) { mutableStateOf(emptyMap<Int, Int>()) }
    LaunchedEffect(month) {
        moods = writer.async {
            dao.matching("mood_$month-*").associate { it.name.takeLast(2).toInt() to (it.content.toIntOrNull() ?: 3).coerceIn(1, 5) }
        }.await()
    }
    if (moods.isEmpty()) { Text("No moods yet this month. Pick one on the Reflect page."); return }
    val accent = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outline
    Row {
        Column(Modifier.height(200.dp), verticalArrangement = Arrangement.SpaceBetween) { FACES.reversed().forEach { Text(it) } }
        Canvas(Modifier.weight(1f).height(200.dp).padding(horizontal = 8.dp, vertical = 10.dp)) {
            fun at(day: Int, mood: Int) = Offset(size.width * (day - 1) / (month.lengthOfMonth() - 1), size.height * (5 - mood) / 4)
            for (m in 1..5) drawLine(line.copy(alpha = 0.3f), Offset(0f, at(1, m).y), Offset(size.width, at(1, m).y))
            val points = moods.toSortedMap().map { at(it.key, it.value) }
            points.zipWithNext().forEach { drawLine(accent, it.first, it.second, 2.dp.toPx()) }
            points.forEach { drawCircle(accent, 4.dp.toPx(), it) }
        }
    }
    Text("Days with a mood: ${moods.size}. Every feeling is welcome here.")
}
