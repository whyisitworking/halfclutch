package dev.cardiag.recording

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import dev.cardiag.coach.Reason
import dev.cardiag.coach.Remark
import dev.cardiag.coach.Trees
import dev.cardiag.coach.Watcher
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.live.CarState
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * What the coach says about a past drive (D66), whether it was on or off when the drive was made: the whole drive read
 * once through the same [Watcher] that hears the car, and kept beside the drive. Slow: not for the main thread.
 */
class DriveRemarks(private val store: DriveStore, private val profile: CarProfile) {
    private val trees by lazy { Trees.load() }

    /** Null when it was given up half way, because it is no longer [wanted]. */
    internal fun of(drive: DriveInfo, wanted: () -> Boolean = { true }): List<Remark>? =
        kept(drive) ?: workOut(drive, wanted).takeIf { wanted() }?.also { if (drive.ended) keep(drive, it) }

    private fun workOut(drive: DriveInfo, wanted: () -> Boolean): List<Remark> {
        val check = store.check(drive.id, profile)
        if (check.known != true) return emptyList()
        val said = ArrayList<Remark>()
        val watcher = Watcher(trees) { said += it }
        val car = CarState(profile, check = check)
        val motion = store.motion(drive.id)
        var next = 0
        var now = 0L
        val listener = object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                val moment = car.heard(id, data, length, now)
                watcher.heard(now, car.known, moment)
            }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        }
        store.replay(drive.id, listener, wanted = wanted) { t ->
            // the phone's motion up to this message comes before it, as it did in the car
            while (next < motion.size && motion[next].tMs <= t) motion[next++].let { m -> watcher.motion(m.tMs, m.v[0], m.v[1], m.v[2], m.v[3], m.v[4], m.v[5]) }
            now = t
        }
        return said
    }

    /** Null if there are none, the file was cut short, another version's coach made it, or the drive has been continued since. */
    private fun kept(drive: DriveInfo): List<Remark>? = try {
        DataInputStream(store.cacheFile(drive.id, FILE).inputStream().buffered()).use { file ->
            if (file.readInt() != VERSION || file.readLong() != drive.frames || file.readLong() != drive.lengthMs) null
            else List(file.readInt()) { Remark(file.readLong(), file.readLong(), Reason.valueOf(file.readUTF()), file.readUTF(), file.readUTF(), file.readUTF()) }
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun keep(drive: DriveInfo, said: List<Remark>) = try {
        DataOutputStream(store.cacheFile(drive.id, FILE).outputStream().buffered()).use { file ->
            file.writeInt(VERSION)
            file.writeLong(drive.frames)
            file.writeLong(drive.lengthMs)
            file.writeInt(said.size)
            for (r in said) { file.writeLong(r.tMs); file.writeLong(r.momentMs); file.writeUTF(r.reason.name); file.writeUTF(r.text); file.writeUTF(r.act); file.writeUTF(r.why) }
        }
    } catch (_: IOException) {
        // only a shortcut for next time
    }

    private companion object {
        const val FILE = "said.bin"

        /** Raise it whenever the coach would say something else: new trees, other words, another [Watcher]. */
        const val VERSION = 2
    }
}
