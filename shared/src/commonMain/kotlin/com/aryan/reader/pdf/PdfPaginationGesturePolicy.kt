package com.aryan.reader.pdf

import androidx.compose.ui.input.pointer.PointerType

/**
 * A deliberate two-touch swipe is still a page turn in pagination, including
 * while annotation editing is active.
 *
 * Stylus contacts must not count towards it. A Samsung Pen drawing plus a
 * registered palm/finger used to look like a two-finger swipe: the ink stroke
 * was cancelled by the extra pointer and the pen/palm movement then turned the
 * page. [pointerTypes] must contain only currently pressed pointers, and
 * [gestureHadStylus] must stay true for the rest of a gesture once a stylus or
 * eraser has been down.
 */
fun sharedPdfPaginationTwoFingerPageTurnEligible(
    pointerTypes: List<PointerType>,
    gestureHadStylus: Boolean,
): Boolean = !gestureHadStylus &&
    pointerTypes.size == 2 &&
    pointerTypes.all { it == PointerType.Touch }
