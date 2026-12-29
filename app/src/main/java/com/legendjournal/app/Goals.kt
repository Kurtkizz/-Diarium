package com.legendjournal.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class Step(val text: String, val done: Boolean)
data class Goal(val id: String, val title: String, val steps: List<Step>)

private fun read(s: Setting): Goal {
    val json = JSONObject(s.content)
    val list = json.getJSONArray("steps")
    return Goal(s.name, json.getString("title"), (0 until list.length()).map {
        Step(list.getJSONObject(it).getString("text"), list.getJSONObject(it).getBoolean("done"))
    })
}

private fun write(g: Goal) = Setting(g.id, JSONObject().put("title", g.title)
    .put("steps", JSONArray(g.steps.map { JSONObject().put("text", it.text).put("done", it.done) })).toString())

@Composable private fun AddRow(label: String, add: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(text, { text = it }, Modifier.weight(1f), label = { Text(label) })
        TextButton({ if (text.isNotBlank()) { add(text.trim()); text = "" } }) { Text("Add") }
    }
}

@Composable fun Goals(dao: JournalDao) {
    var goals by remember { mutableStateOf<List<Goal>?>(null) }
    var removing by remember { mutableStateOf<Pair<Goal, Int>?>(null) }
    LaunchedEffect(Unit) { goals = writer.async { dao.matching("gl_*").map { read(it) } }.await() }
    val list = goals ?: return
    fun save(goal: Goal) {
        goals = if (list.any { it.id == goal.id }) list.map { if (it.id == goal.id) goal else it } else list + goal
        writer.launch { dao.save(write(goal)) }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AddRow("New goal") { save(Goal("gl_${System.currentTimeMillis()}", it, emptyList())) }
        list.forEach { goal ->
            key(goal.id) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        val done = goal.steps.count { it.done }
                        Text(goal.title, style = MaterialTheme.typography.titleMedium)
                        Text("$done of ${goal.steps.size} milestones")
                        LinearProgressIndicator(progress = { if (goal.steps.isEmpty()) 0f else done.toFloat() / goal.steps.size },
                            modifier = Modifier.fillMaxWidth())
                        goal.steps.forEachIndexed { i, step ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(step.done, { checked -> save(goal.copy(steps = goal.steps.mapIndexed { n, s -> if (n == i) s.copy(done = checked) else s })) })
                                Text(step.text, Modifier.weight(1f))
                                TextButton({ removing = goal to i }) { Text("✕") }
                            }
                        }
                        AddRow("New milestone") { save(goal.copy(steps = goal.steps + Step(it, false))) }
                        TextButton({ removing = goal to -1 }) { Text("Delete goal") }
                    }
                }
            }
        }
    }
    removing?.let { (goal, i) ->
        AlertDialog(onDismissRequest = { removing = null },
            title = { Text(if (i < 0) "Delete this goal?" else "Delete this milestone?") },
            text = { Text(if (i < 0) goal.title else goal.steps[i].text) },
            confirmButton = { TextButton({
                if (i < 0) {
                    goals = list.filter { it.id != goal.id }
                    writer.launch { dao.save(Setting(goal.id, "")) }
                } else save(goal.copy(steps = goal.steps.filterIndexed { n, _ -> n != i }))
                removing = null
            }) { Text("Delete") } },
            dismissButton = { TextButton({ removing = null }) { Text("Keep") } })
    }
}
