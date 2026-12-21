package dev.cardiag.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.recording.share
import dev.cardiag.scan.ScanInUseException
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStore
import dev.cardiag.ui.Sharing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Packs a drive into one file and hands it to Android's share menu, the only way anything leaves the phone. */
class DriveShares(private val context: Context, private val store: DriveStore, private val profile: CarProfile, private val scans: ScanStore? = null) {
    private val mutableState = MutableStateFlow(Sharing())
    val state: StateFlow<Sharing> = mutableState.asStateFlow()

    /** Null if another drive is being packed, or if this one could not be, which [state] then says. */
    suspend fun prepare(drive: DriveInfo): Intent? =
        // a drive still being recorded may be packed: DriveStore.export reads a snapshot of the raw parts, so every pass sees the same bytes
        prepareFile(drive.id, "Cardiag", drive.startedAtMs) { store.share(drive.id, profile, it, scans?.knownVins().orEmpty()) }

    /**
     * Like [prepare] for a scan. Its VIN is blanked in everything packed. Null without a scan store, or if it could not be
     * packed; a scan being written is refused ([ScanInUseException]), and [state] says it is in use.
     */
    suspend fun prepareScan(scan: ScanInfo): Intent? {
        val store = scans ?: return null
        return prepareFile(scan.id, "Cardiag scan", scan.startedAtMs) { store.export(scan.id, it) }
    }

    private suspend fun prepareFile(id: String, prefix: String, startedAtMs: Long, write: (OutputStream) -> Unit): Intent? {
        if (mutableState.value.packing != null) return null
        mutableState.value = Sharing(packing = id)
        val file = try {
            withContext(Dispatchers.IO) { pack(prefix, startedAtMs, write) }
        } catch (_: ScanInUseException) {
            mutableState.value = Sharing(inUse = id)
            return null
        } catch (e: IOException) {
            Log.w(TAG, "could not pack $id", e)
            null
        } catch (e: Throwable) {
            mutableState.value = Sharing(failed = id)
            throw e
        }
        mutableState.value = Sharing(failed = if (file == null) id else null)
        return file?.let { share(it) }
    }

    private fun share(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri) // lets the menu itself show the file
        return Intent.createChooser(send, null)
    }

    private fun sharedFolder(): File {
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        // an app it was shared with may still be reading yesterday's copy, but not an older one
        val old = System.currentTimeMillis() - KEPT_MS
        folder.listFiles { f -> f.lastModified() < old }?.forEach { it.delete() }
        return folder
    }

    private fun pack(prefix: String, startedAtMs: Long, write: (OutputStream) -> Unit): File {
        val started = Instant.ofEpochMilli(startedAtMs).atZone(ZoneId.systemDefault())
        val file = File(sharedFolder(), "$prefix ${started.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss", Locale.ROOT))}.zip")
        try {
            file.outputStream().use(write)
        } catch (e: Throwable) {
            file.delete() // a cut-short zip is never offered
            throw e
        }
        return file
    }

    private companion object {
        const val TAG = "DriveShares"
        const val KEPT_MS = 24 * 60 * 60 * 1000L
    }
}
