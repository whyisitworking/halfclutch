package dev.cardiag.ui

import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Practice
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the lessons list shows of the coach's file: each lesson's [last] practice, read on [io], never on the caller's
 * thread. A lesson chosen or let go of is what changes a last practice, so the file is read again when the [chosen]
 * lesson changes, and each time the list is [shown], however it was reached (the file may be written just after the
 * change). The newest read wins.
 */
class LessonsModel(
    private val book: LessonBook,
    private val last: (String) -> Practice?,
    chosen: Flow<String?>,
    shown: Flow<Boolean>,
    scope: CoroutineScope,
    io: CoroutineDispatcher,
) {
    private val mutablePractices = MutableStateFlow<Map<String, Practice?>>(emptyMap())
    val practices: StateFlow<Map<String, Practice?>> = mutablePractices.asStateFlow()

    init {
        scope.launch {
            merge(chosen.distinctUntilChanged().map { }, shown.distinctUntilChanged().filter { it }.map { }).collectLatest {
                mutablePractices.value = withContext(io) { book.lessons.associate { it.id to last(it.id) } }
            }
        }
    }
}
