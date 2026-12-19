package dev.cardiag.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.ui.Sharing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Packs a drive into one file and hands it to Android's share menu, the only way anything leaves the phone. */
class DriveShares(private val context: Context, private val store: DriveStore, private val profile: CarProfile) {
    private val mutableState = MutableStateFlow(Sharing())
    val state: StateFlow<Sharing> = mutableState.asStateFlow()

    /** Null if another drive is being packed, or if this one could not be, which [state] then says. */
    suspend fun prepare(drive: DriveInfo): Intent? {
        if (mutableState.value.packing != null) return null
        mutableState.value = Sharing(packing = drive.id)
        val file = try {
            withContext(Dispatchers.IO) { pack(drive) }
        } catch (_: IOException) {
            null
        }
        mutableState.value = Sharing(failed = if (file == null) drive.id else null)
        return file?.let { share(it) }
    }

    private fun share(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri) // lets the menu itself show the file
        return Intent.createChooser(send, null)
    }

    private fun pack(drive: DriveInfo): File {
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        // an app it was shared with may still be reading yesterday's copy, but not an older one
        val old = System.currentTimeMillis() - KEPT_MS
        folder.listFiles { f -> f.lastModified() < old }?.forEach { it.delete() }
        val started = Instant.ofEpochMilli(drive.startedAtMs).atZone(ZoneId.systemDefault())
        val file = File(folder, "Cardiag ${started.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm", Locale.ROOT))}.zip")
        try {
            file.outputStream().use { store.export(drive.id, profile.ids.toSet(), mapOf("signals.json" to profile.text), it) }
        } catch (e: IOException) {
            file.delete()
            throw e
        }
        return file
    }

    private companion object { const val KEPT_MS = 24 * 60 * 60 * 1000L }
}
