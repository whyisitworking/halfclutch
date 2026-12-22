package dev.cardiag.coach

import kotlinx.serialization.Serializable

/** What the coach said about a recorded drive once it was over, kept in the drive's folder as coach.json. Only words and numbers: never the car's identity. */
@Serializable
data class DriveCoach(val summary: CoachSummary?, val review: LessonReview?)

/**
 * Files what the coach said with the recorded drive its drive belongs to: the first one being recorded at any moment while the coach was
 * driving, so a recording begun mid-drive, or stopped before the engine, still gets it. Looked at again on every change
 * of either; [save] is the drive and what to keep in it, once, when the coach's drive has just ended with something said.
 */
data class CoachFiling(val drive: String? = null, val save: Pair<String, DriveCoach>? = null) {
    fun next(coach: CoachState, recording: String?): CoachFiling = when {
        coach.driving -> CoachFiling(drive ?: recording)
        drive != null && (coach.summary != null || coach.review != null) -> CoachFiling(save = drive to DriveCoach(coach.summary, coach.review))
        else -> CoachFiling()
    }
}
