package com.legendjournal.app

import android.app.TimePickerDialog
import android.os.Bundle
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import java.time.format.DateTimeFormatter
import android.os.SystemClock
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

// Counts how often the app left the screen. The focus timer watches this.
internal val timesLeft = mutableIntStateOf(0)

class MainActivity : ComponentActivity() {
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L

    override fun onStop() {
        super.onStop()
        timesLeft.intValue++
        stoppedAt = SystemClock.elapsedRealtime()
        val app = applicationContext
        writer.launch { JournalWidget.refresh(app); AutoBackup.run(app) }
    }

    override fun onStart() {
        super.onStart()
        // A 30 second grace period, so file pickers and the installer do not lock you out.
        if (stoppedAt > 0 && SystemClock.elapsedRealtime() - stoppedAt > 30_000 && Pin.isSet(this)) locked = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        locked = Pin.isSet(this)
        var opened = !locked
        enableEdgeToEdge()
        loadLook(this)
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        val app = applicationContext
        writer.launch { Reminders.schedule(app) }
        val startFlow = intent.getIntExtra("flow", 0)
        val startTab = intent.getIntExtra("tab", if (intent.getBooleanExtra("prayer", false)) 4 else 0)
        val dao = Db.get(this).dao()
        setContent {
            LegendTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    var unlocked by remember { mutableStateOf(opened) }
                    if (unlocked) App(dao, startTab, startFlow)
                    if (locked) LockScreen { locked = false; unlocked = true; opened = true }
                }
            }
        }
    }
}

@Composable fun BigButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Text(label) }

@Composable fun App(dao: JournalDao, startTab: Int, startFlow: Int) {
    var flow by rememberSaveable { mutableIntStateOf(startFlow) }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    val section = if (tab <= 2) 0 else tab - 2
    var lastToday by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    LaunchedEffect(timesLeft.intValue) {
        // Coming back after midnight should show the new day.
        val now = LocalDate.now().toString()
        if (day == lastToday) day = now
        lastToday = now
    }
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (flow != 0) {
        Guide(dao, flow) { flow = 0; day = LocalDate.now().toString() }
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tab <= 3) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ day = LocalDate.parse(day).minusDays(1).toString() }) { Text("◀") }
                Column(Modifier.weight(1f).clickable { day = LocalDate.now().toString() }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(LocalDate.parse(day).format(DateTimeFormatter.ofPattern("EEEE, MMMM d")), style = MaterialTheme.typography.titleLarge)
                    Text(if (day == LocalDate.now().toString()) "Today" else "Tap for today", style = MaterialTheme.typography.labelMedium)
                }
                TextButton({ day = LocalDate.parse(day).plusDays(1).toString() }) { Text("▶") }
            } else Text(listOf("Prayers", "My Past", "Settings")[tab - 4], Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall)
            if (tab <= 2 && !typing && day == LocalDate.now().toString()) {
                val morning = LocalTime.now().hour < 15
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    AssistChip({ flow = if (morning) 1 else 2 }, label = { Text(if (morning) "▶ Guide my morning" else "▶ Guide my evening") })
                    AssistChip({ flow = if (morning) 2 else 1 }, label = { Text(if (morning) "Evening" else "Morning") })
                }
            }
            if (tab <= 2) TabRow(tab, containerColor = MaterialTheme.colorScheme.background) {
                listOf("Timeline", "Journal", "Reflect").forEachIndexed { i, name -> Tab(tab == i, { tab = i }, text = { Text(name) }) }
            }
            Crossfade(day to tab, Modifier.weight(1f), label = "page") { (shownDay, shownTab) ->
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (shownTab) {
                        0 -> Timeline(dao, shownDay)
                        1 -> Journal(dao, shownDay)
                        2 -> Reflect(dao, shownDay)
                        3 -> {
                            var goals by rememberSaveable { mutableStateOf(false) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(!goals, { goals = false }, label = { Text("Quests") })
                                FilterChip(goals, { goals = true }, label = { Text("Goals") })
                            }
                            if (goals) Goals(dao) else Traits(dao, shownDay)
                        }
                        4 -> Prayers(dao, { day = LocalDate.now().toString(); tab = 2 }) { day = LocalDate.now().minusDays(1).toString(); tab = 0 }
                        5 -> Past(dao) { date, to -> day = date; tab = to }
                        else -> SettingsPage(dao)
                    }
                }
            }
        }
        if (!typing) NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0)) {
            listOf("Today" to R.drawable.nav_today, "Traits" to R.drawable.nav_traits, "Prayers" to R.drawable.nav_prayer,
                "Past" to R.drawable.nav_past, "Settings" to R.drawable.nav_settings).forEachIndexed { i, (name, picture) ->
                NavigationBarItem(section == i, { tab = if (i == 0) 0 else i + 2 },
                    icon = { Icon(painterResource(picture), null) }, label = { Text(name) })
            }
        }
    }
}

@Composable fun Timeline(dao: JournalDao, day: String) {
    val entries by remember { dao.entries(day) }.collectAsState(emptyList())
    var story by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var picked by rememberSaveable { mutableIntStateOf(-1) }
    val screen = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({
            val start = if (picked >= 0) picked else LocalTime.now().let { it.hour * 60 + it.minute }
            TimePickerDialog(screen, { _, h, m -> picked = h * 60 + m }, start / 60, start % 60, false).show()
        }, Modifier.heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(if (picked >= 0) clock(picked) else "Now ▾")
        }
        OutlinedTextField(story, { story = it }, Modifier.weight(1f), maxLines = 4, placeholder = { Text("What happened?") })
        FilledIconButton({
            if (story.isNotBlank()) {
                val now = LocalTime.now()
                val added = parseStory(story, day, if (picked >= 0) picked else now.hour * 60 + now.minute)
                writer.launch { added.forEach { dao.save(it) } }
                story = ""
                picked = -1
            }
        }, Modifier.size(52.dp)) { Text("+", style = MaterialTheme.typography.headlineSmall) }
    }
    if (entries.isEmpty()) Text("Your day starts here. Add the first moment above.",
        Modifier.padding(top = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    LazyColumn(Modifier.fillMaxSize()) {
        items(entries, key = { it.id }) { e ->
            // A gold thread joins the day's moments.
            Row(Modifier.animateItem().fillMaxWidth().height(IntrinsicSize.Min).clickable { editing = e }) {
                Box(Modifier.width(24.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
                    Box(Modifier.padding(top = 4.dp).size(10.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                }
                Box(Modifier.weight(1f).padding(start = 8.dp, bottom = 10.dp)) {
                    Panel {
                        Text(clock(e.minute), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        Text(e.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
    editing?.let { e ->
        val context = LocalContext.current
        var text by remember(e.id) { mutableStateOf(e.text) }
        var minute by remember(e.id) { mutableIntStateOf(e.minute) }
        var confirmDelete by remember(e.id) { mutableStateOf(false) }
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
            dismissButton = { TextButton({
                if (confirmDelete) { writer.launch { dao.delete(e) }; editing = null } else confirmDelete = true
            }) { Text(if (confirmDelete) "Yes, delete it" else "Delete") } }
        )
    }
}

@Composable fun Journal(dao: JournalDao, day: String) {
    var text by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { val old = writer.async { dao.page(day) ?: "" }.await(); saved = old; text = old }
    text?.let { value ->
        Column {
            if (value.isBlank() && saved.isNotBlank()) ConfirmErase { saved = ""; writer.launch { dao.save(Page(day, "")) } }
            NotebookPage(value, { new -> text = new; if (new.isNotBlank()) { saved = new; writer.launch { dao.save(Page(day, new)) } } },
                Modifier.weight(1f).fillMaxWidth())
            Photos(dao, day)
        }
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

@Composable fun ConfirmErase(erase: () -> Unit) =
    TextButton(erase) { Text("Erase the saved text? Tap to confirm. Otherwise it is kept.") }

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
    var locked by remember { mutableStateOf<ByteArray?>(null) }
    var password by remember { mutableStateOf("") }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) writer.launch {
            val message = runCatching {
                val data = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                if (Vault.isLocked(data)) { locked = data; "This backup is locked." }
                else { restore(dao, String(data)); "Backup imported." }
            }.getOrElse { "Failed: ${it.message}" }
            withContext(Dispatchers.Main) { status = message }
        }
    }
    locked?.let { data ->
        AlertDialog(onDismissRequest = { locked = null; password = "" }, title = { Text("Backup password") },
            text = { PasswordField(password, "Password") { password = it } },
            confirmButton = { TextButton({
                val typed = password
                locked = null; password = ""; status = "Opening…"
                file("Backup imported.") { restore(dao, runCatching { Vault.open(data, typed) }.getOrElse { error("Wrong password, or a damaged file") }) }
            }) { Text("Open") } },
            dismissButton = { TextButton({ locked = null; password = "" }) { Text("Cancel") } })
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (status.isNotEmpty()) Text(status)
    Section("App update", true) {
        Text("Version ${BuildConfig.VERSION_NAME}")
        BigButton("Check for update", Modifier.fillMaxWidth()) { scope.launch { update(context) { status = it } } }
    }
    Section("Colors") {
        LOOKS.forEachIndexed { i, look ->
            Row(Modifier.fillMaxWidth().clickable { saveLook(context, i) }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(chosenLook == i, { saveLook(context, i) })
                Box(Modifier.size(20.dp).background(look.back, CircleShape))
                Box(Modifier.size(20.dp).background(look.accent, CircleShape))
                Text("  " + look.name)
            }
        }
    }
    Section("Backup and photos") {
        BigButton("Export readable backup", Modifier.fillMaxWidth()) { save.launch("my-journal-${LocalDate.now()}.json") }
        BigButton("Import backup", Modifier.fillMaxWidth()) { load.launch(arrayOf("*/*")) }
        AutoBackupSettings()
        PhotoBackupSettings(dao)
    }
    Section("Privacy") { LockSettings() }
    }
}
