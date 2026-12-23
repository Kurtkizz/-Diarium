package com.legendjournal.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URL

suspend fun update(context: Context, status: (String) -> Unit) {
    try {
        status("Checking…")
        val release = withContext(Dispatchers.IO) {
            JSONObject(URL("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest").readText())
        }
        val latest = release.getString("tag_name").removePrefix("v").toInt()
        if (latest <= BuildConfig.VERSION_CODE) return status("You have the newest version.")
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            return status("Allow installs, come back, then tap Check again.")
        }
        status("Downloading version $latest…")
        val file = File(context.cacheDir, "update.apk")
        withContext(Dispatchers.IO) {
            val url = release.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
            URL(url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        status("Tap Update in the installer.")
    } catch (e: Exception) {
        status("Update failed: ${e.message}")
    }
}
