package com.legendjournal.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.max

fun photoFolder(c: Context) = File(c.filesDir, "photos").apply { mkdirs() }

/** Keeps a smaller copy inside the app, so deleting it from the gallery does not lose it. */
private fun addPhoto(c: Context, dao: JournalDao, day: String, uri: Uri) {
    val bitmap = if (Build.VERSION.SDK_INT >= 28)
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { decoder, info, _ ->
            val big = max(info.size.width, info.size.height)
            if (big > 1600) decoder.setTargetSize(info.size.width * 1600 / big, info.size.height * 1600 / big)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    else c.contentResolver.openInputStream(uri)!!.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })!!
    }
    var stamp = System.currentTimeMillis()
    while (File(photoFolder(c), "photo_${day}_$stamp.jpg").exists()) stamp++
    val name = "photo_${day}_$stamp"
    File(photoFolder(c), "$name.jpg").outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 82, it) }
    dao.save(Setting(name, "$name.jpg"))
}

@Composable private fun Picture(file: File, small: Boolean, modifier: Modifier) {
    var image by remember(file, small) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file, small) {
        image = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = if (small) 6 else 1 })
        }
    }
    image?.let { Image(it.asImageBitmap(), "Journal photo", modifier, contentScale = if (small) ContentScale.Crop else ContentScale.Fit) }
        ?: Box(modifier) { Text("Photo") }
}

@Composable fun Photos(dao: JournalDao, day: String, editable: Boolean = true) {
    val app = LocalContext.current.applicationContext
    var version by remember { mutableIntStateOf(0) }
    var photos by remember { mutableStateOf(emptyList<Setting>()) }
    var open by remember { mutableStateOf<Setting?>(null) }
    var status by remember { mutableStateOf("") }
    LaunchedEffect(day, version) { photos = writer.async { dao.matching("photo_${day}_*") }.await() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { uris ->
        if (uris.isNotEmpty()) writer.launch {
            val failed = uris.count { runCatching { addPhoto(app, dao, day, it) }.isFailure }
            withContext(Dispatchers.Main) { status = if (failed > 0) "$failed photo(s) could not be added." else ""; version++ }
        }
    }
    if (photos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        photos.forEach { Picture(File(photoFolder(app), it.content), true, Modifier.size(88.dp).clickable { open = it }) }
    }
    if (editable) TextButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("+ Add photos") }
    if (status.isNotEmpty()) Text(status)
    open?.let { photo ->
        var confirm by remember(photo.name) { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { open = null },
            text = { Picture(File(photoFolder(app), photo.content), false, Modifier.fillMaxWidth().heightIn(max = 420.dp)) },
            confirmButton = { TextButton({ open = null }) { Text("Close") } },
            dismissButton = { if (editable) TextButton({
                if (!confirm) confirm = true else {
                    open = null
                    writer.launch {
                        dao.save(Setting(photo.name, "")); File(photoFolder(app), photo.content).delete()
                        withContext(Dispatchers.Main) { version++ }
                    }
                }
            }) { Text(if (confirm) "Yes, delete it" else "Delete") } })
    }
}

/** Plain picture copies, for a folder you choose. */
fun copyPhotos(c: Context, tree: Uri): String {
    val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val have = AutoBackup.list(c, tree)
    var count = 0
    photoFolder(c).listFiles().orEmpty().filter { it.name !in have }.forEach { file ->
        val target = DocumentsContract.createDocument(c.contentResolver, parent, "image/jpeg", file.name)!!
        c.contentResolver.openOutputStream(target)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        count++
    }
    return "Copied $count photo(s)."
}

/** Brings back missing photos from plain copies or from locked backup files. */
fun restorePhotos(c: Context, dao: JournalDao, tree: Uri, password: String): String {
    val keys = mutableMapOf<List<Byte>, ByteArray>()
    var count = 0
    var failed = 0
    AutoBackup.list(c, tree).forEach { (name, uri) ->
        val locked = name.startsWith("photo-") && name.endsWith(".ljp")
        val local = if (locked) name.removePrefix("photo-").removeSuffix(".ljp") else name
        if (!local.startsWith("photo_") || !local.endsWith(".jpg")) return@forEach
        val key = local.removeSuffix(".jpg")
        val file = File(photoFolder(c), local)
        if (file.exists() || dao.setting(key) == "") return@forEach
        runCatching {
            var data = c.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            if (locked) {
                val salt = data.copyOfRange(3, 19)
                data = Vault.openBytes(data, keys.getOrPut(salt.toList()) { Vault.key(password, salt) })
            }
            file.writeBytes(data)
            dao.save(Setting(key, local))
        }.fold({ count++ }, { failed++ })
    }
    return "Restored $count photo(s)." + if (failed > 0) " $failed could not be opened. Check the password." else ""
}

@Composable fun PhotoBackupSettings(dao: JournalDao) {
    val app = LocalContext.current.applicationContext
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    fun work(job: () -> String) = writer.launch {
        val result = runCatching(job).getOrElse { "Failed: ${it.message}" }
        withContext(Dispatchers.Main) { status = result }
    }
    val copy = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) work { copyPhotos(app, it) } }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) { val typed = password; status = "Restoring…"; work { restorePhotos(app, dao, it, typed) } }
    }
    Text("Photos", style = MaterialTheme.typography.titleLarge)
    BigButton("Copy photos to a folder", Modifier.fillMaxWidth()) { copy.launch(null) }
    PasswordField(password, "Backup password (for locked photos)") { password = it }
    BigButton("Restore photos from a folder", Modifier.fillMaxWidth()) { restore.launch(null) }
    Text(status)
}
