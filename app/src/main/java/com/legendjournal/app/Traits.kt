package com.legendjournal.app

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.*

internal val TRAITS = listOf(
    "Athlete" to "Exercise, drink water, sleep well",
    "Strategist" to "Plan my top 3 tasks",
    "Soldier" to "Finish one thing on time",
    "King" to "Review my long-term goal",
    "Farmer" to "Do small steady work on a long goal",
    "Lion" to "Do one brave act",
    "Poet" to "Write a few lines or do one kind act",
    "Monk" to "Focus timer, no phone distractions",
    "Aura" to "Grows when you do 3 or more quests in a day"
)

private fun kept(value: String?) = value == "1" || value == "rest"

internal fun points(data: Map<String, String>, trait: Int): Int {
    val start = data["start_date"].orEmpty()
    val done = data.filterKeys { it.startsWith("done_") && it.substring(5, 15) >= start }
    if (trait == 8) return 10 * done.entries.filter { kept(it.value) }.groupBy { it.key.substring(5, 15) }.count { it.value.size >= 3 }
    return done.filterKeys { it.endsWith("_$trait") }.values.sumOf { v -> (if (v == "1") 10 else if (v == "rest") 5 else 0).toInt() }
}

@Composable fun Traits(dao: JournalDao, day: String) {
    var loaded by remember { mutableStateOf<Map<String, String>?>(null) }
    LaunchedEffect(Unit) { loaded = writer.async { dao.allSettings().associate { it.name to it.content } }.await() }
    val data = loaded ?: return
    fun put(name: String, value: String) {
        loaded = (loaded ?: data) + (name to value)
        writer.launch { dao.save(Setting(name, value)) }
    }
    val haptic = LocalHapticFeedback.current
    var timer by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }
    val future = LocalDate.parse(day) > LocalDate.now()
    val traits = traitsFrom(data)
    val scores = traits.map { points(data, it.id) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Trait?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        data["start_date"]?.takeIf { it.isNotBlank() }?.let { Text("Points count from $it") }
        Radar(scores, traits.map { it.name.take(14) })
        traits.forEachIndexed { index, trait ->
            val i = trait.id
            val quest = data["quest_$i"] ?: trait.quest
            val state = data["done_${day}_$i"]
            val done = state == "1" || state == "rest"
            val tint by animateColorAsState(
                if (done) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer, label = "card")
            val progress by animateFloatAsState(scores[index] % 50 / 50f, label = "level")
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = tint)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${trait.name}  •  Level ${scores[index] / 50 + 1}  •  ${scores[index]} pts", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text(quest)
                    if (i == 1) for (n in 1..3) Saved(dao, "task${n}_$day", "Task $n")
                    if (i == 3) Saved(dao, "goal", "My long-term goal", 2)
                    if (i == 8) TextButton({ editing = i }) { Text("Rename") }
                    if (i != 8) {
                        BigButton(if (state == "1") "Done ✓ (tap to undo)" else "Mark done", Modifier.fillMaxWidth()) {
                            if (!future) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                put("done_${day}_$i", if (state == "1") "0" else "1")
                            }
                        }
                        Row {
                            TextButton({ editing = i }) { Text("Edit") }
                            if (i >= 9) TextButton({ removing = trait }) { Text("Remove") }
                            if (i == 0) TextButton({ if (!future) put("done_${day}_0", if (state == "rest") "0" else "rest") }) {
                                Text(if (state == "rest") "Rest day ✓" else "Rest day")
                            }
                            if (i == 7 && day == LocalDate.now().toString()) TextButton({ timer = true }) { Text("Start 25 min") }
                        }
                    }
                }
            }
        }
        if (traits.size < 15) BigButton("+ Add my own trait", Modifier.fillMaxWidth()) { adding = true }
        val today = LocalDate.now()
        val week = (0L..6L).map { today.minusDays(it).toString() }
        Text("Last 7 days", style = MaterialTheme.typography.titleLarge)
        traits.filter { it.id != 8 }.forEach { trait ->
            val days = week.count { kept(data["done_${it}_${trait.id}"]) }
            Text("${trait.name}: $days of 7")
        }
        Text("Every day you show up counts. Nothing is lost on the days you do not.")
        Saved(dao, "week_" + today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), "What went well this week? What is next?", 3)
    }

    editing?.let { i ->
        val trait = traits.first { it.id == i }
        TraitDialog("Edit trait", trait.name, data["quest_$i"] ?: trait.quest, i != 8, { editing = null }) { name, quest ->
            put("tname_$i", name)
            if (i != 8) put("quest_$i", quest)
            editing = null
        }
    }
    if (adding) TraitDialog("New trait", "", "", true, { adding = false }) { name, quest ->
        // Never reuse an old number, so a removed trait's history stays separate.
        val id = maxOf(8, data.keys.filter { it.startsWith("tname_") }.maxOfOrNull { it.removePrefix("tname_").toInt() } ?: 8) + 1
        put("quest_$id", quest)
        put("tname_$id", name)
        adding = false
    }
    removing?.let { trait ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Remove ${trait.name}?") },
            text = { Text("It is hidden from your traits. Its past check marks stay saved.") },
            confirmButton = { TextButton({ put("tname_${trait.id}", ""); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton({ removing = null }) { Text("Keep") } })
    }
    if (timer) FocusTimer(onFinished = { put("done_${day}_7", "1") }, onClose = { timer = false })
}

@Composable private fun TraitDialog(title: String, oldName: String, oldQuest: String, hasQuest: Boolean,
                                    cancel: () -> Unit, save: (String, String) -> Unit) {
    var name by remember { mutableStateOf(oldName) }
    var quest by remember { mutableStateOf(oldQuest) }
    AlertDialog(onDismissRequest = cancel, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(20) }, label = { Text("Trait name") })
                if (hasQuest) OutlinedTextField(quest, { quest = it }, label = { Text("Daily quest") })
            }
        },
        confirmButton = { TextButton({ if (name.isNotBlank()) save(name.trim(), quest.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(cancel) { Text("Cancel") } })
}

@Composable private fun FocusTimer(onFinished: () -> Unit, onClose: () -> Unit) {
    val view = LocalView.current
    val start = remember { SystemClock.elapsedRealtime() }
    val leftAtStart = remember { timesLeft.intValue }
    var seconds by remember { mutableIntStateOf(25 * 60) }
    val broken = timesLeft.intValue != leftAtStart && seconds > 0
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(broken) {
        while (!broken && seconds > 0) {
            seconds = max(0, 25 * 60 - ((SystemClock.elapsedRealtime() - start) / 1000).toInt())
            if (seconds == 0) onFinished()
            delay(500)
        }
    }
    AlertDialog(onDismissRequest = {}, title = { Text("Focus") },
        text = {
            Text(if (broken) "You left the app, so the timer stopped. You can start again anytime."
                else if (seconds == 0) "Well done. Your Monk quest is complete."
                else "%d:%02d\nStay here until it ends.".format(seconds / 60, seconds % 60))
        },
        confirmButton = { TextButton(onClose) { Text(if (seconds == 0 || broken) "Close" else "Stop") } })
}

@Composable private fun Radar(scores: List<Int>, names: List<String>) {
    val gold = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onBackground
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = ink)
    val top = max(100, scores.max())
    val shown = scores.map { animateFloatAsState(it.toFloat(), tween(600), label = "score").value }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(700)) }
    Canvas(Modifier.fillMaxWidth().height(300.dp)) {
        val radius = min(size.width, size.height) / 2 - 32.dp.toPx()
        fun at(i: Int, r: Float): Offset {
            val angle = 2 * PI * i / scores.size - PI / 2
            return center + Offset((cos(angle) * r).toFloat(), (sin(angle) * r).toFloat())
        }
        fun shape(r: (Int) -> Float) = Path().apply {
            scores.indices.forEach { val p = at(it, r(it)); if (it == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            close()
        }
        for (ring in 1..4) drawPath(shape { radius * ring / 4 }, ink.copy(alpha = 0.2f), style = Stroke(1.dp.toPx()))
        val filled = shape { radius * shown[it] / top * grow.value }
        drawPath(filled, gold.copy(alpha = 0.35f))
        drawPath(filled, gold, style = Stroke(2.dp.toPx()))
        scores.indices.forEach {
            val label = measurer.measure(names[it], style)
            drawText(label, topLeft = at(it, radius + 20.dp.toPx()) - Offset(label.size.width / 2f, label.size.height / 2f))
        }
    }
}
