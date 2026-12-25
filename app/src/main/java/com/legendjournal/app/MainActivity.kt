package com.legendjournal.app

import android.app.TimePickerDialog
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.LocalTime

// One writer at a time, so saves happen in the order you typed.
@OptIn(ExperimentalCoroutinesApi::class)
internal val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        val app = applicationContext
        writer.launch { Reminders.schedule(app) }
        val startTab = if (intent.getBooleanExtra("prayer", false)) 3 else 0
        val dao = Db.get(this).dao()
        val gold = Color(0xFFD4AF37)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = gold, onPrimary = Color.Black,
                background = Color(0xFF101018), surface = Color(0xFF1A1A24))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App(dao, startTab) }
            }
        }
    }
}

@Composable fun BigButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 52.dp)) { Text(label) }

@Composable fun App(dao: JournalDao, startTab: Int) {
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ day = LocalDate.parse(day).minusDays(1).toString() }) { Text("◀") }
            Text(if (day == LocalDate.now().toString()) "Today, $day" else day, Modifier.weight(1f))
            TextButton({ day = LocalDate.parse(day).plusDays(1).toString() }) { Text("▶") }
        }
        ScrollableTabRow(tab, edgePadding = 0.dp) {
            listOf("Timeline", "Journal", "Reflect", "Prayers", "Settings").forEachIndexed { i, name ->
                Tab(tab == i, { tab = i }, text = { Text(name) })
            }
        }
        key(day, tab) {
            when (tab) { 0 -> Timeline(dao, day); 1 -> Journal(dao, day)
                2 -> Reflect(dao, day)
                3 -> Prayers(dao, { day = LocalDate.now().toString(); tab = 2 }) { day = LocalDate.now().minusDays(1).toString(); tab = 0 }
                else -> SettingsPage(dao) }
        }
    }
}

@Composable fun Timeline(dao: JournalDao, day: String) {
    val entries by remember { dao.entries(day) }.collectAsState(emptyList())
    var story by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Entry?>(null) }
    OutlinedTextField(story, { story = it }, Modifier.fillMaxWidth(), maxLines = 5,
        label = { Text("What happened? e.g. 7:30 AM ate oatmeal") })
    BigButton("Add to timeline", Modifier.fillMaxWidth()) {
        if (story.isNotBlank()) {
            val now = LocalTime.now()
            val added = parseStory(story, day, now.hour * 60 + now.minute)
            writer.launch { added.forEach { dao.save(it) } }
            story = ""
        }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(entries, key = { it.id }) { e ->
            ListItem(headlineContent = { Text(e.text) }, overlineContent = { Text(clock(e.minute)) },
                modifier = Modifier.clickable { editing = e })
        }
    }
    editing?.let { e ->
        val context = LocalContext.current
        var text by remember(e.id) { mutableStateOf(e.text) }
        var minute by remember(e.id) { mutableIntStateOf(e.minute) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit entry") },
            text = {
                Column {
                    TextButton({ TimePickerDialog(context, { _, h, m -> minute = h * 60 + m }, minute / 60, minute % 60, false).show() }) {
                        Text("Time: ${clock(minute)}")
                    }
                    OutlinedTextField(text, { text = it })
                }
            },
            confirmButton = { TextButton({ writer.launch { dao.save(e.copy(text = text, minute = minute)) }; editing = null }) { Text("Save") } },
            dismissButton = { TextButton({ writer.launch { dao.delete(e) }; editing = null }) { Text("Delete") } }
        )
    }
}

@Composable fun Journal(dao: JournalDao, day: String) {
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { text = withContext(Dispatchers.IO) { dao.page(day) ?: "" } }
    text?.let { value ->
        OutlinedTextField(value, { new -> text = new; writer.launch { dao.save(Page(day, new)) } },
            Modifier.fillMaxSize(), label = { Text("Write freely. It saves by itself.") })
    }
}

@Composable fun Prayers(dao: JournalDao, reflect: () -> Unit, tellYesterday: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Reminders.all.forEach { reminder ->
            var prayer by remember { mutableStateOf<String?>(null) }
            var minute by remember { mutableIntStateOf(reminder.default) }
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    minute = dao.setting(reminder.id + "_time")?.toIntOrNull() ?: reminder.default
                    prayer = dao.setting(reminder.id + "_prayer") ?: ""
                }
            }
            Text(reminder.title, style = MaterialTheme.typography.titleLarge)
            prayer?.let { value ->
                OutlinedTextField(value, { new -> prayer = new; writer.launch { dao.save(Setting(reminder.id + "_prayer", new)) } },
                    Modifier.fillMaxWidth(), minLines = 3, label = { Text("Your own words") })
            }
            BigButton("Remind me at ${clock(minute)}", Modifier.fillMaxWidth()) {
                TimePickerDialog(context, { _, h, m ->
                    minute = h * 60 + m
                    val app = context.applicationContext
                    writer.launch { dao.save(Setting(reminder.id + "_time", (h * 60 + m).toString())); Reminders.schedule(app) }
                }, minute / 60, minute % 60, false).show()
            }
            if (reminder.id == "morning") BigButton("Amen. Tell me about yesterday", Modifier.fillMaxWidth(), tellYesterday)
            else BigButton("Amen. Now reflect", Modifier.fillMaxWidth(), reflect)
        }
        TextButton({ Reminders.test(context) }) { Text("Test a reminder in 1 minute") }
        TextButton({
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }) { Text("Notification and battery settings") }
    }
}

@Composable fun SettingsPage(dao: JournalDao) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    fun file(done: String, work: () -> Unit) = writer.launch {
        val result = runCatching(work).fold({ done }, { "Failed: ${it.message}" })
        withContext(Dispatchers.Main) { status = result }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) file("Backup saved.") { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(export(dao).toByteArray()) } }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) file("Backup imported.") { context.contentResolver.openInputStream(uri)!!.use { restore(dao, it.reader().readText()) } }
    }
    Text("Version ${BuildConfig.VERSION_NAME}")
    BigButton("Check for update", Modifier.fillMaxWidth()) { scope.launch { update(context) { status = it } } }
    BigButton("Export backup", Modifier.fillMaxWidth()) { save.launch("legend-journal-${LocalDate.now()}.json") }
    BigButton("Import backup", Modifier.fillMaxWidth()) { load.launch(arrayOf("*/*")) }
    Text(status)
}
