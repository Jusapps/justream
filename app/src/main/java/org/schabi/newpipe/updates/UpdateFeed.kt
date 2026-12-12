package org.schabi.newpipe.updates

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.AppConfig
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.DownloaderImpl
import org.schabi.newpipe.R
import org.schabi.newpipe.util.ReleaseVersionUtil
import org.schabi.newpipe.util.external_communication.ShareUtils
import java.io.IOException

/**
 * The app's own update check: a small JSON file, written by release.sh next to the APKs and
 * attached to the release, read from the first of [AppConfig.UPDATE_FEED_URLS] that answers. No server pushes anything: the app reads
 * the file when the user asks, or now and then when automatic checks are on.
 *
 * ```
 * {"version": "5.6.2", "build": 1234, "date": "2026-12-12", "notes": "…",
 *  "page": "https://…/releases/tag/v5.6.2",
 *  "apks": {"arm64-v8a": "https://…apk", "universal": "https://…apk", …}}
 * ```
 * `build` is the commit count of the build ([BuildConfig.BUILD_NUMBER]), so a re-release under
 * the same version is still an update.
 */
object UpdateFeed {
    data class Update(
        val version: String,
        val build: Int,
        val notes: String?,
        val page: String?,
        val apks: Map<String, String>
    ) {
        val label: String get() = "$version (build $build)"

        /** The APK for this phone, else the universal one, else the release page. */
        val downloadUrl: String?
            get() = Build.SUPPORTED_ABIS.firstNotNullOfOrNull { apks[it] } ?: apks["universal"] ?: page

        val isNewer: Boolean
            get() {
                val byVersion = compareVersions(version, BuildConfig.VERSION_NAME)
                return byVersion > 0 || (byVersion == 0 && build > BuildConfig.BUILD_NUMBER)
            }
    }

    val installedLabel: String get() = "${BuildConfig.VERSION_NAME} (build ${BuildConfig.BUILD_NUMBER})"

    /** Reads the first update file that answers; also sets when the next automatic check may run. */
    @Throws(IOException::class)
    fun fetch(context: Context): Update {
        var failure: IOException? = null
        for (url in AppConfig.UPDATE_FEED_URLS) {
            try {
                return fetch(context, url)
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure ?: IOException("No update file to read")
    }

    @Throws(IOException::class)
    private fun fetch(context: Context, url: String): Update {
        val response = try {
            DownloaderImpl.getInstance().get(url)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException(e)
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putLong(context.getString(R.string.update_expiry_key),
                runCatching { ReleaseVersionUtil.coerceUpdateCheckExpiry(response.getHeader("expires")) }
                    .getOrElse { ReleaseVersionUtil.coerceUpdateCheckExpiry(null) })
        }
        if (response.responseCode() !in 200..299) throw IOException("Update feed answered ${response.responseCode()}")
        val json: JsonObject = try {
            JsonParser.`object`().from(response.responseBody())
        } catch (e: Exception) {
            throw IOException("Update feed isn't valid", e)
        }
        val version = json.getString("version")?.removePrefix("v") ?: throw IOException("Update feed has no version")
        val apks = json.getObject("apks")?.let { o -> o.keys.associateWith { o.getString(it) }.filterValues { !it.isNullOrBlank() } }
            .orEmpty().mapValues { it.value!! }
        return Update(version, json.getInt("build", 0), json.getString("notes"), json.getString("page"), apks)
    }

    /** True the first time this build is offered: the daily check notifies once per update. */
    fun firstNotice(context: Context, update: Update): Boolean {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val key = "update_feed_notified"
        if (prefs.getString(key, null) == update.label) return false
        prefs.edit { putString(key, update.label) }
        return true
    }

    /** The settings button: checks now and says what it found. */
    @JvmStatic
    fun checkNow(fragment: Fragment) {
        val context = fragment.requireContext()
        Toast.makeText(context, R.string.checking_updates_toast, Toast.LENGTH_SHORT).show()
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { fetch(context.applicationContext) } }
            if (!fragment.isAdded) return@launch
            val update = result.getOrNull()
            when {
                update == null -> Toast.makeText(context, "Couldn't check for updates right now", Toast.LENGTH_LONG).show()
                !update.isNewer -> Toast.makeText(context,
                    "You have the latest version: $installedLabel", Toast.LENGTH_LONG).show()
                else -> AlertDialog.Builder(context)
                    .setTitle("Update available")
                    .setMessage(buildString {
                        append(context.getString(R.string.app_name)).append(' ').append(update.label)
                        append(" is available.\nInstalled: ").append(installedLabel)
                        update.notes?.takeIf { it.isNotBlank() }?.let { append("\n\n").append(it.trim()) }
                    })
                    .setPositiveButton("Download") { _, _ ->
                        update.downloadUrl?.let { ShareUtils.openUrlInBrowser(context, it) }
                    }
                    .setNegativeButton("Later", null)
                    .show()
            }
        }
    }

    /** Compares "5.6.2"-style versions part by part (non-numbers count as 0). */
    fun compareVersions(a: String, b: String): Int {
        val pa = a.removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val pb = b.removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val c = (pa.getOrElse(i) { 0 }).compareTo(pb.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }
}
