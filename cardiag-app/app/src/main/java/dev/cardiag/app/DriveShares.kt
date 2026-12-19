package dev.cardiag.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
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
    private val mutablePreparing = MutableStateFlow<String?>(null)

    /** The drive being packed; a long one takes a few seconds. */
    val preparing: StateFlow<String?> = mutablePreparing.asStateFlow()

    /** Null if another drive is being packed, or the phone has no room for the copy. */
    suspend fun prepare(drive: DriveInfo): Intent? {
        if (!mutablePreparing.compareAndSet(null, drive.id)) return null
        return try {
            val file = withContext(Dispatchers.IO) { pack(drive) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(file.name, uri) // lets the menu itself show the file
            Intent.createChooser(send, null)
        } catch (_: IOException) {
            null
        } finally {
            mutablePreparing.value = null
        }
    }

    private fun pack(drive: DriveInfo): File {
        val folder = File(context.cacheDir, "shared")
        folder.deleteRecursively() // the last copy has done its work
        folder.mkdirs()
        val started = Instant.ofEpochMilli(drive.startedAtMs).atZone(ZoneId.systemDefault())
        val file = File(folder, "Cardiag ${started.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm", Locale.ROOT))}.zip")
        file.outputStream().use { store.export(drive.id, mapOf("signals.json" to profile.text), it) }
        return file
    }
}
