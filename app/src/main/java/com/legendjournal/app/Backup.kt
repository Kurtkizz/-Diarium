package com.legendjournal.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import java.security.SecureRandom
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** A locked file is: "LJ1", 16 bytes of salt, 12 bytes of IV, then AES-GCM data. */
object Vault {
    private val MAGIC = "LJ1".toByteArray()
    fun random(size: Int) = ByteArray(size).also { SecureRandom().nextBytes(it) }
    fun key(password: String, salt: ByteArray): ByteArray = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(password.toCharArray(), salt, 120_000, 256)).encoded
    fun openBytes(data: ByteArray, key: ByteArray): ByteArray =
        cipher(Cipher.DECRYPT_MODE, key, data.copyOfRange(19, 31)).doFinal(data.copyOfRange(31, data.size))
    fun lockBytes(plain: ByteArray, key: ByteArray, salt: ByteArray): ByteArray {
        val iv = random(12)
        return MAGIC + salt + iv + cipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(plain)
    }
    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding")
        .apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }

    fun isLocked(data: ByteArray) = data.size > 31 && data.copyOfRange(0, 3).contentEquals(MAGIC)
    fun lock(text: String, key: ByteArray, salt: ByteArray): ByteArray {
        val iv = random(12)
        return MAGIC + salt + iv + cipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(text.toByteArray())
    }
    fun open(data: ByteArray, password: String) = String(
        cipher(Cipher.DECRYPT_MODE, key(password, data.copyOfRange(3, 19)), data.copyOfRange(19, 31))
            .doFinal(data.copyOfRange(31, data.size)))
}

object AutoBackup {
    fun prefs(c: Context) = c.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private fun decode(s: String) = Base64.decode(s, Base64.NO_WRAP)
    private fun encode(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    fun turnOn(c: Context, folder: Uri, password: String) {
        c.contentResolver.takePersistableUriPermission(folder,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val salt = Vault.random(16)
        prefs(c).edit().putString("folder", folder.toString()).putString("salt", encode(salt))
            .putString("key", encode(Vault.key(password, salt))).apply()
    }

    fun turnOff(c: Context) = prefs(c).edit().clear().apply()

    /** One file per day, newest 14 kept. Call it off the main thread. */
    @Synchronized fun run(c: Context) {
        val folder = prefs(c).getString("folder", null) ?: return
        val status = try {
            val tree = Uri.parse(folder)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val data = Vault.lock(export(Db.get(c).dao()), decode(prefs(c).getString("key", "")!!), decode(prefs(c).getString("salt", "")!!))
            val name = "legend-auto-${LocalDate.now()}.ljb"
            val file = list(c, tree)[name]
                ?: DocumentsContract.createDocument(c.contentResolver, parent, "application/octet-stream", name)!!
            c.contentResolver.openOutputStream(file, "wt")!!.use { it.write(data) }
            list(c, tree).filterKeys { it.startsWith("legend-auto-") }.toSortedMap().values.toList()
                .dropLast(14).forEach { DocumentsContract.deleteDocument(c.contentResolver, it) }
            // Each photo is locked and saved once, not again every day.
            val have = list(c, tree)
            photoFolder(c).listFiles().orEmpty().forEach { photo ->
                val target = "photo-${photo.name}.ljp"
                if (target !in have) {
                    val doc = DocumentsContract.createDocument(c.contentResolver, parent, "application/octet-stream", target)!!
                    c.contentResolver.openOutputStream(doc)!!.use {
                        it.write(Vault.lockBytes(photo.readBytes(), decode(prefs(c).getString("key", "")!!), decode(prefs(c).getString("salt", "")!!)))
                    }
                }
            }
            "Last automatic backup: ${LocalDate.now()}"
        } catch (e: Exception) {
            "Backup failed. Turn it off and choose the folder again. (${e.message})"
        }
        prefs(c).edit().putString("status", status).apply()
    }

    fun list(c: Context, tree: Uri): Map<String, Uri> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val found = mutableMapOf<String, Uri>()
        c.contentResolver.query(children, columns, null, null, null)?.use {
            while (it.moveToNext()) found[it.getString(1)] = DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0))
        }
        return found
    }
}

@Composable fun PasswordField(value: String, label: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation())

@Composable fun AutoBackupSettings() {
    val context = LocalContext.current
    val app = context.applicationContext
    var on by remember { mutableStateOf(AutoBackup.prefs(context).contains("folder")) }
    var status by remember { mutableStateOf(AutoBackup.prefs(context).getString("status", "") ?: "") }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    fun backUp() = writer.launch {
        AutoBackup.run(app)
        withContext(Dispatchers.Main) { status = AutoBackup.prefs(app).getString("status", "") ?: "" }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null && password.length >= 6 && password == again) writer.launch {
            val result = runCatching { AutoBackup.turnOn(app, folder, password) }
            withContext(Dispatchers.Main) {
                if (result.isSuccess) { on = true; password = ""; again = ""; status = "Backing up…"; backUp() }
                else { status = "Could not use that folder." }
                Unit
            }
        }
    }
    Text("Automatic locked backup", style = MaterialTheme.typography.titleLarge)
    if (on) {
        Text(status)
        BigButton("Back up now", Modifier.fillMaxWidth()) { backUp() }
        TextButton({ AutoBackup.turnOff(app); on = false; status = "" }) { Text("Turn off automatic backup") }
    } else {
        Text("If you forget this password, the backups cannot be opened.")
        PasswordField(password, "Password (6 or more)") { password = it }
        PasswordField(again, "Type it again") { again = it }
        BigButton("Choose folder and turn on", Modifier.fillMaxWidth()) {
            if (password.length >= 6 && password == again) pick.launch(null)
            else { status = "The passwords must match and have 6 or more characters." }
        }
        Text(status)
    }
}
