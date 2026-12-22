package dev.cardiag.coach

/** Where the chosen lesson is kept between starts of the app. */
interface KeptLesson {
    fun read(): String?
    fun keep(id: String)
    fun forget()
}

/**
 * The chosen lesson is kept for the next start, until the coach lets go of it at the end of a drive. Nothing is
 * forgotten before a lesson is first chosen or restored, which is why null alone does not forget it.
 */
class LessonChoice(private val kept: KeptLesson) {
    private var held = false

    /** The lesson kept at the last start, for the coach to take up again. */
    fun restored(): String? = kept.read()

    /** The coach's lesson is now [id]. */
    fun chosen(id: String?) {
        if (id != null) kept.keep(id) else if (held) kept.forget()
        held = id != null
    }
}
