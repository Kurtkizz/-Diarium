package com.legendjournal.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import java.time.LocalDate

/** flow 1 is the morning, flow 2 is the evening. Everything saves as you type. */
@Composable fun Guide(dao: JournalDao, flow: Int, close: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val today = rememberSaveable { LocalDate.now().toString() }
    val yesterday = LocalDate.parse(today).minusDays(1).toString()
    val titles = if (flow == 1) listOf("Wake-up prayer", "Tell me about yesterday", "Plan today")
        else listOf("Today’s timeline", "Free writing", "Today’s question", "Gratitude", "Night prayer and reflection")
    BackHandler { if (step > 0) step-- else close() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Step ${step + 1} of ${titles.size}", style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(progress = { (step + 1f) / titles.size }, modifier = Modifier.fillMaxWidth())
        Text(titles[step], style = MaterialTheme.typography.headlineSmall)
        key(step) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (flow == 1) when (step) {
                    0 -> Column(Modifier.verticalScroll(rememberScrollState())) { Prayer(dao, "morning_prayer") }
                    1 -> Timeline(dao, yesterday)
                    else -> { for (n in 1..3) Saved(dao, "task${n}_$today", "Task $n") }
                } else when (step) {
                    0 -> Timeline(dao, today)
                    1 -> Journal(dao, today)
                    2 -> Reflect(dao, today, 1)
                    3 -> Reflect(dao, today, 2)
                    else -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Prayer(dao, "night_prayer")
                        Saved(dao, "r_$today", "A short reflection on today", 3)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ if (step > 0) step-- else close() }, Modifier.weight(1f).heightIn(min = 52.dp)) {
                Text(if (step > 0) "Back" else "Close")
            }
            BigButton(if (step == titles.lastIndex) "Finish" else "Next", Modifier.weight(1f)) {
                if (step == titles.lastIndex) close() else step++
            }
        }
    }
}

@Composable private fun Prayer(dao: JournalDao, name: String) {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { text = writer.async { dao.setting(name).orEmpty() }.await() }
    Text(text.ifBlank { "Write your own prayer in the Prayers tab, and it will appear here." },
        style = MaterialTheme.typography.bodyLarge)
}
