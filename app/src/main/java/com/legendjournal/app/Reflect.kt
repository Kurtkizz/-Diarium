package com.legendjournal.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.LocalDate

private val QUESTIONS = listOf(
    "What did I avoid today, and why?",
    "What gave me energy today?",
    "What drained me today?",
    "What am I proud of, even if it is small?",
    "What did I learn about myself today?",
    "When did I feel most like myself?",
    "What worried me, and was it in my control?",
    "What would I do differently tomorrow?",
    "Who made my day better?",
    "How did I treat other people today?",
    "How did I treat myself today?",
    "What did I spend time on that did not matter?",
    "What deserves more of my time?",
    "What was the hardest moment, and how did I respond?",
    "What made me smile?",
    "What am I holding on to that I could let go?",
    "What promise to myself did I keep?",
    "What promise to myself did I break, and what got in the way?",
    "What did I want to say but did not?",
    "What emotion visited me most today?",
    "What made that emotion appear?",
    "Where did I show courage?",
    "Where did fear decide for me?",
    "What did I do only to please others?",
    "What did I do purely because I enjoy it?",
    "What small step moved me toward my goal?",
    "What is one thing I keep postponing?",
    "What would make that postponed thing easier to start?",
    "When was I fully focused?",
    "What distracted me most?",
    "What did my body need today?",
    "Did I rest enough, and how could I tell?",
    "What surprised me today?",
    "What did I assume that might be wrong?",
    "What did someone teach me today?",
    "Who do I need to thank?",
    "Who do I need to forgive?",
    "What do I need to forgive myself for?",
    "What kindness did I receive?",
    "What kindness did I give?",
    "What am I looking forward to?",
    "What am I dreading, and what is one way to prepare?",
    "What problem have I been circling?",
    "What would a wise friend tell me about that problem?",
    "What did I handle better than before?",
    "What habit helped me today?",
    "What habit worked against me today?",
    "When did I feel calm?",
    "When did I feel rushed, and why?",
    "What boundary did I keep or need?",
    "What matters most to me right now?",
    "Did today reflect what matters to me?",
    "What would my future self thank me for today?",
    "What would I tell my younger self about today?",
    "What am I curious about lately?",
    "What did I create or build today?",
    "What did I finish?",
    "What did I start?",
    "What can wait?",
    "What is enough for tomorrow?",
    "Where did I compare myself to others?",
    "What strength did I use today?",
    "What weakness showed up, and what did it need?",
    "What did I not ask for help with?",
    "Who could I reach out to this week?",
    "What conversation stayed in my mind?",
    "What did I hear that I should remember?",
    "What made me feel grateful unexpectedly?",
    "What frustrated me, and what was under it?",
    "What did I control well?",
    "What did I try to control but could not?",
    "What risk would be worth taking?",
    "What did I say yes to that I should have declined?",
    "What did I say no to that was right?",
    "How did my morning shape my day?",
    "How do I want tomorrow to feel?",
    "What is one word for today, and why?",
    "What moment would I like to relive?",
    "What moment taught me patience?",
    "What did I notice that I usually miss?",
    "What kind of person was I today?",
    "What kind of person do I want to be tomorrow?",
    "What belief helped me today?",
    "What belief held me back?",
    "What did I do when nobody was watching?",
    "What gave today meaning?",
    "What am I still unsure about?",
    "What decision am I avoiding?",
    "What do I already know about that decision?",
    "What did I enjoy learning?",
    "Where can I be gentler with myself?",
    "Where can I ask more of myself?",
    "What did I do for my health?",
    "What did I do for someone I love?",
    "What would make tomorrow ten percent better?",
    "What should I stop doing?",
    "What should I keep doing?",
    "What should I begin?",
    "What went right that I expected to go wrong?",
    "What is my heart asking for lately?",
)

/** Keeps the day's question. A new one must not have been used in the 90 days around it. */
private fun questionFor(dao: JournalDao, day: String): String? {
    dao.setting("q_$day")?.let { return it }
    val date = LocalDate.parse(day)
    val today = LocalDate.now()
    if (date != today && date != today.minusDays(1)) return null
    val used = (-90L..90L).mapNotNull { dao.setting("q_" + date.plusDays(it)) }.toSet()
    val question = (QUESTIONS - used).ifEmpty { QUESTIONS }.random()
    dao.save(Setting("q_$day", question))
    return question
}

@Composable fun Saved(dao: JournalDao, name: String, label: String, lines: Int = 1) {
    var text by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { val old = writer.async { dao.setting(name) ?: "" }.await(); saved = old; text = old }
    text?.let { value ->
        OutlinedTextField(value, { new -> text = new; if (new.isNotBlank()) { saved = new; writer.launch { dao.save(Setting(name, new)) } } },
            Modifier.fillMaxWidth(), minLines = lines, label = { Text(label) })
        if (value.isBlank() && saved.isNotBlank())
            ConfirmErase { saved = ""; writer.launch { dao.save(Setting(name, "")) } }
    }
}

@Composable fun Reflect(dao: JournalDao, day: String, part: Int = 0) {
    var question by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { question = writer.async { questionFor(dao, day) }.await() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (part == 0 || part == 1 || part == 4) Panel {
        MoodPicker(dao, day)
        question?.let {
            Text(it, style = MaterialTheme.typography.titleLarge)
            Saved(dao, "a_$day", "Your answer", 3)
        }
        }
        if (part == 0 || part == 2 || part == 4) Panel {
        Text("Three things I am grateful for", style = MaterialTheme.typography.titleLarge)
        for (i in 1..3) Saved(dao, "g${i}_$day", "Grateful for #$i")
        }
        if (part == 0 || part == 3) Panel {
        Text("Before sleep", style = MaterialTheme.typography.titleLarge)
        Saved(dao, "r_$day", "A short reflection on today", 3)
        }
    }
}
