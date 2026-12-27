package dev.cardiag.recording

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Dot
import dev.cardiag.coach.Reason
import dev.cardiag.coach.Remark
import dev.cardiag.coach.Trees
import dev.cardiag.coach.Verdict
import dev.cardiag.coach.Watcher
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.live.CarState
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * What the coach has to say about a past drive, and how each thing done in it went (D76), both in the drive's order. While
 * it polishes it says less, and so has time for what [said] has no room for: [polish] is that.
 */
data class DriveNotes(val said: List<Remark>, val dots: List<Dot>, val polish: List<Remark>)

/**
 * What the coach says about a past drive (D66), whatever its mode was when the drive was made: the whole drive read
 * once through the same [Watcher] that hears the car, and kept beside the drive. Slow: not for the main thread.
 */
class DriveRemarks(private val store: DriveStore, private val profile: CarProfile) {
    private val trees by lazy { Trees.load() }

    /** Null when it was given up half way, because it is no longer [wanted]. */
    internal fun of(drive: DriveInfo, wanted: () -> Boolean = { true }): DriveNotes? =
        kept(drive) ?: workOut(drive, wanted).takeIf { wanted() }?.also { if (drive.ended) keep(drive, it) }

    private fun workOut(drive: DriveInfo, wanted: () -> Boolean): DriveNotes {
        val check = store.check(drive.id, profile)
        if (check.known != true) return DriveNotes(emptyList(), emptyList(), emptyList())
        val said = ArrayList<Remark>()
        val dots = sortedMapOf<Long, Dot>()
        val polish = ArrayList<Remark>()
        val polishing = CoachState(CoachMode.POLISH, Reason.entries.map { it.lesson }.toSet())
        // one after the other, not each its own reading of the drive: that is the slow part
        val watchers = listOf(Watcher(trees, mark = { dots[it.tMs] = it }) { said.add(it) }, Watcher(trees) { polishing.tells(it) && polish.add(it) })
        val car = CarState(profile, check = check)
        val motion = store.motion(drive.id)
        var next = 0
        var now = 0L
        val listener = object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                val moment = car.heard(id, data, length, now)
                for (w in watchers) w.heard(now, car.known, moment)
            }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        }
        store.replay(drive.id, listener, wanted = wanted) { t ->
            // the phone's motion up to this message comes before it, as it did in the car
            while (next < motion.size && motion[next].tMs <= t) motion[next++].let { m -> for (w in watchers) w.motion(m.tMs, m.v[0], m.v[1], m.v[2], m.v[3], m.v[4], m.v[5]) }
            now = t
        }
        return DriveNotes(said, dots.values.toList(), polish)
    }

    /** Null if there are none, the file was cut short, another version's coach made it, or the drive has been continued since. */
    private fun kept(drive: DriveInfo): DriveNotes? = try {
        DataInputStream(store.cacheFile(drive.id, FILE).inputStream().buffered()).use { file ->
            if (file.readInt() != VERSION || file.readLong() != drive.frames || file.readLong() != drive.lengthMs) null
            else DriveNotes(
                remarks(file),
                List(file.readInt()) { Dot(file.readLong(), Verdict.valueOf(file.readUTF()), file.readBoolean()) },
                remarks(file),
            )
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun keep(drive: DriveInfo, notes: DriveNotes) = try {
        DataOutputStream(store.cacheFile(drive.id, FILE).outputStream().buffered()).use { file ->
            file.writeInt(VERSION)
            file.writeLong(drive.frames)
            file.writeLong(drive.lengthMs)
            write(file, notes.said)
            file.writeInt(notes.dots.size)
            for (d in notes.dots) { file.writeLong(d.tMs); file.writeUTF(d.verdict.name); file.writeBoolean(d.news) }
            write(file, notes.polish)
        }
    } catch (_: IOException) {
        // only a shortcut for next time
    }

    private fun remarks(file: DataInputStream) =
        List(file.readInt()) { Remark(file.readLong(), file.readLong(), Reason.valueOf(file.readUTF()), file.readUTF(), file.readUTF(), file.readUTF(), file.readBoolean(), file.readBoolean()) }

    private fun write(file: DataOutputStream, remarks: List<Remark>) {
        file.writeInt(remarks.size)
        for (r in remarks) { file.writeLong(r.tMs); file.writeLong(r.momentMs); file.writeUTF(r.reason.name); file.writeUTF(r.text); file.writeUTF(r.act); file.writeUTF(r.why); file.writeBoolean(r.again); file.writeBoolean(r.fixed) }
    }

    private companion object {
        const val FILE = "said.bin"

        /** Raise it whenever the coach would say something else: new trees, other words, another [Watcher]. */
        const val VERSION = 8
    }
}
