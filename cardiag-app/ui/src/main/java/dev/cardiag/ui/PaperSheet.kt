package dev.cardiag.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp

/** A sheet on the awake paper, raised all the way, so that its foot shows without dragging. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaperSheet(close: () -> Unit, content: @Composable ColumnScope.(PaperColors) -> Unit) {
    val c = paperRange().awake
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        containerColor = c.paper,
        contentColor = c.ink,
        tonalElevation = 0.dp,
        scrimColor = c.scrim,
        // the words stand clear of the status and navigation bars
        contentWindowInsets = { BottomSheetDefaults.windowInsets },
        dragHandle = { Spacer(Modifier.padding(top = 10.dp, bottom = 14.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).drawBehind { drawRect(c.rule) }) },
    ) { content(c) }
}
