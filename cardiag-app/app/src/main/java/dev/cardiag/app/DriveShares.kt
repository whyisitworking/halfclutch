package dev.cardiag.app

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import androidx.core.content.FileProvider
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.share.ShareName
import dev.cardiag.share.share
import dev.cardiag.scan.ScanInUseException
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStore
import dev.cardiag.ui.Sharing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * Packs [id] with [pack] while [state] says so, or that it is [saving] it, one at a time, and leaves in [state] how it went. A scan being written is
 * in use. Any other failure is kept as failed ([noRoom] says whether it was the phone's space) and [log]ged, never thrown
 * at the screen; cancelling is no failure, so the packing is let go and the cancellation goes on.
 */
internal suspend fun <T : Any> packing(
    id: String, state: MutableStateFlow<Sharing>, noRoom: (Exception) -> Boolean, log: (Exception) -> Unit, saving: Boolean = false, pack: suspend () -> T,
): T? {
    if (state.value.packing != null) return null
    state.value = Sharing(packing = id, saving = saving)
    return try {
        pack().also { state.value = Sharing() }
    } catch (_: ScanInUseException) {
        state.value = Sharing(inUse = id)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log(e)
        state.value = Sharing(failed = id, noRoom = noRoom(e))
        null
    } finally {
        // however it ended (an Error too), this packing no longer blocks the next
        if (state.value.packing == id) state.value = Sharing()
    }
}

/** The phone ran out of space: [enospc] somewhere in the causes, by default Android's ENOSPC. */
internal fun noRoom(e: Throwable, enospc: (Throwable) -> Boolean = ::isEnospc): Boolean = generateSequence(e) { it.cause }.any(enospc)

private fun isEnospc(t: Throwable) = t is ErrnoException && t.errno == OsConstants.ENOSPC

/**
 * Packs a drive into one file, and hands it to Android's share menu, the only way anything leaves the phone, or puts it
 * in the phone's own Downloads folder.
 */
class DriveShares(private val context: Context, private val store: DriveStore, private val profile: CarProfile, private val scans: ScanStore? = null) {
    private val mutableState = MutableStateFlow(Sharing())
    val state: StateFlow<Sharing> = mutableState.asStateFlow()

    /** Null if another drive is being packed, or if this one could not be, which [state] then says. */
    suspend fun prepare(drive: DriveInfo): Intent? =
        // a drive still being recorded may be packed: DriveStore.export reads a snapshot of the raw parts, so every pass sees the same bytes
        prepareFile(drive.id, ShareName.of(drive)) { store.share(drive.id, profile, it, scans?.knownVins().orEmpty()) }

    /** Puts the same file in the phone's Downloads folder, and says so for a moment, or that it could not. */
    suspend fun download(drive: DriveInfo) {
        val id = drive.id
        packing(id, mutableState, { noRoom(it) }, { Log.w(TAG, "could not save $id", it) }, saving = true) {
            withContext(Dispatchers.IO) { save(ShareName.of(drive)) { store.share(id, profile, it, scans?.knownVins().orEmpty()) } }
        } ?: return
        mutableState.value = Sharing(saved = id)
    }

    /** How the last one went is told for a moment only. */
    suspend fun forgetting() {
        mutableState.collectLatest {
            if (it.saved == null && it.failed == null && it.inUse == null) return@collectLatest
            delay(SAID_MS)
            mutableState.compareAndSet(it, Sharing())
        }
    }

    private fun save(name: String, write: (OutputStream) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) {
            val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
            // one saved before stays until this one is whole
            val part = File(folder, "$name.part")
            try {
                part.outputStream().use(write)
                if (!part.renameTo(File(folder, name))) throw IOException("cannot name $name")
            } finally {
                part.delete()
            }
            return
        }
        val files = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, ZIP)
            put(MediaStore.MediaColumns.IS_PENDING, 1) // no other app sees it before it is whole
        }
        val uri = files.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("no Downloads folder")
        try {
            (files.openOutputStream(uri) ?: throw IOException("cannot write to $uri")).use(write)
            files.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            files.delete(uri, null, null)
            throw e
        }
    }

    /**
     * Like [prepare] for a scan. Its VIN is blanked in everything packed. Null without a scan store, or if it could not be
     * packed; a scan being written is refused ([ScanInUseException]), and [state] says it is in use.
     */
    suspend fun prepareScan(scan: ScanInfo): Intent? {
        val store = scans ?: return null
        return prepareFile(scan.id, ShareName.of(scan)) { store.export(scan.id, it) }
    }

    private suspend fun prepareFile(id: String, name: String, write: (OutputStream) -> Unit): Intent? =
        packing(id, mutableState, { noRoom(it) }, { Log.w(TAG, "could not pack $id", it) }) {
            withContext(Dispatchers.IO) { pack(name, write) }
        }?.let { share(it) }

    private fun share(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType(ZIP).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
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

    private fun pack(name: String, write: (OutputStream) -> Unit): File {
        val file = File(sharedFolder(), name)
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
        const val ZIP = "application/zip"
        /** How long the page says that it is saved, or was not. */
        const val SAID_MS = 6_000L
        const val KEPT_MS = 24 * 60 * 60 * 1000L
    }
}
