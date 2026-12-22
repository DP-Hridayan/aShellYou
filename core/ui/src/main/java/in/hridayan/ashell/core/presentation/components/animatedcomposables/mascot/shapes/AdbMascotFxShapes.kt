package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotColorRole
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotPaint
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotPathData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotShape
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotFloats

/**
 * Effect and prop shapes (sparkles, blush, terminal card, Wi-Fi wave, badges, sweat,
 * dizzy star, and lightning bolt) keyed by clip shape index.
 */
internal val AdbMascotFxShapes: List<Pair<Int, MascotShape>> = listOf(
    24 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-11 -3 11 -3 0 15"),
            inTangents = mascotFloats("0 0 0 -12 0 -8"),
            outTangents = mascotFloats("0 -12 0 8 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.AccentFx, 0xFF3C9D74L, 8f, 1f),
        ),
    ),
    25 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("5 0 3.536 3.536 0 5 -3.536 3.536 -5 0 -3.536 -3.536 0 -5 3.536 -3.536"),
            inTangents = mascotFloats(
                "0 -1.326 0.938 -0.938 1.326 0 0.938 0.938 0 1.326 -0.938 0.938 -1.326 0 " +
                    "-0.938 -0.938"
            ),
            outTangents = mascotFloats(
                "0 1.326 -0.938 0.938 -1.326 0 -0.938 -0.938 0 -1.326 0.938 -0.938 1.326 0 " +
                    "0.938 0.938"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.AccentFx, 0xFF3C9D74L, 1f),
        ),
    ),
    27 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 -20 20 0 0 20 -20 0"),
            inTangents = mascotFloats("-2.5 13 -13 -2.5 2.5 -13 13 2.5"),
            outTangents = mascotFloats("2.5 13 -13 2.5 -2.5 -13 13 -2.5"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFD166L, 1f),
        ),
    ),
    28 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "10 0 7.071 3.889 0 5.5 -7.071 3.889 -10 0 -7.071 -3.889 0 -5.5 7.071 -3.889"
            ),
            inTangents = mascotFloats(
                "0 -1.459 1.875 -1.031 2.652 0 1.875 1.031 0 1.459 -1.875 1.031 -2.652 0 " +
                    "-1.875 -1.031"
            ),
            outTangents = mascotFloats(
                "0 1.459 -1.875 1.031 -2.652 0 -1.875 -1.031 0 -1.459 1.875 -1.031 2.652 0 " +
                    "1.875 1.031"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF8F85L, 0.549f),
        ),
    ),
    33 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 -14.5 14 -0.5 0 14.5 -14 -0.5"),
            inTangents = mascotFloats("-2 10 -9 -2 2 -10 9 2"),
            outTangents = mascotFloats("2 10 -9 2 -2 -10 9 -2"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFF3B0L, 1f),
        ),
    ),
    40 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 -18 18 0 0 18 -18 0"),
            inTangents = mascotFloats("-2.5 12 -12 -2.5 2.5 -12 12 2.5"),
            outTangents = mascotFloats("2.5 12 -12 2.5 -2.5 -12 12 -2.5"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF5CF2A7L, 1f),
        ),
    ),
    41 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-47 -36 47 -36 59 -24 59 24 47 36 -47 36 -59 24 -59 -24"),
            inTangents = mascotFloats("-6.627 0 0 0 0 -6.627 0 0 6.627 0 0 0 0 6.627 0 0"),
            outTangents = mascotFloats("0 0 6.627 0 0 0 0 6.627 0 0 -6.627 0 0 0 0 -6.627"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.TerminalAccent, 0xFF4CE29BL, 4f, 1f),
            MascotPaint.SolidFill(MascotColorRole.TerminalSurface, 0xFF132920L, 1f),
        ),
    ),
    42 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("3 0 2.121 2.121 0 3 -2.121 2.121 -3 0 -2.121 -2.121 0 -3 2.121 -2.121"),
            inTangents = mascotFloats(
                "0 -0.796 0.563 -0.563 0.796 0 0.563 0.563 0 0.796 -0.563 0.563 -0.796 0 " +
                    "-0.563 -0.563"
            ),
            outTangents = mascotFloats(
                "0 0.796 -0.563 0.563 -0.796 0 -0.563 -0.563 0 -0.796 0.563 -0.563 0.796 0 " +
                    "0.563 0.563"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF7A6BL, 1f),
        ),
    ),
    43 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("3 0 2.121 2.121 0 3 -2.121 2.121 -3 0 -2.121 -2.121 0 -3 2.121 -2.121"),
            inTangents = mascotFloats(
                "0 -0.796 0.563 -0.563 0.796 0 0.563 0.563 0 0.796 -0.563 0.563 -0.796 0 " +
                    "-0.563 -0.563"
            ),
            outTangents = mascotFloats(
                "0 0.796 -0.563 0.563 -0.796 0 -0.563 -0.563 0 -0.796 0.563 -0.563 0.796 0 " +
                    "0.563 0.563"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFD166L, 1f),
        ),
    ),
    44 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("3 0 2.121 2.121 0 3 -2.121 2.121 -3 0 -2.121 -2.121 0 -3 2.121 -2.121"),
            inTangents = mascotFloats(
                "0 -0.796 0.563 -0.563 0.796 0 0.563 0.563 0 0.796 -0.563 0.563 -0.796 0 " +
                    "-0.563 -0.563"
            ),
            outTangents = mascotFloats(
                "0 0.796 -0.563 0.563 -0.796 0 -0.563 -0.563 0 -0.796 0.563 -0.563 0.796 0 " +
                    "0.563 0.563"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.TerminalAccent, 0xFF5CF2A7L, 1f),
        ),
    ),
    45 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-8 -10 8 0 -8 10"),
            inTangents = mascotFloats("0 0 0 0 0 0"),
            outTangents = mascotFloats("0 0 0 0 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.TerminalAccent, 0xFF5CF2A7L, 5.5f, 1f),
        ),
    ),
    46 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-12.5 0 12.5 0"),
            inTangents = mascotFloats("0 0 0 0"),
            outTangents = mascotFloats("0 0 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.TerminalContent, 0xFFB6F5D6L, 5f, 1f),
        ),
    ),
    47 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "222.5 269 225.5 269 227.5 271 227.5 285 225.5 287 222.5 287 220.5 285 220.5 " +
                    "271"
            ),
            inTangents = mascotFloats("-1.105 0 0 0 0 -1.105 0 0 1.105 0 0 0 0 1.105 0 0"),
            outTangents = mascotFloats("0 0 1.105 0 0 0 0 1.105 0 0 -1.105 0 0 0 0 -1.105"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.TerminalAccent, 0xFF5CF2A7L, 1f),
        ),
    ),
    49 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-28 15 28 15"),
            inTangents = mascotFloats("0 0 -18.667 -20"),
            outTangents = mascotFloats("18.667 -20 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF3DDC84L, 7f, 1f),
        ),
    ),
    52 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-12 -12 12 -12 -12 12 12 12"),
            inTangents = mascotFloats("0 0 0 0 0 0 0 0"),
            outTangents = mascotFloats("0 0 0 0 0 0 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.AccentFx, 0xFF468B6EL, 6.5f, 1f),
        ),
    ),
    53 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 -17 0 -17 5.5 -11.5 5.5 11.5 0 17 0 17 -5.5 11.5 -5.5 -11.5"),
            inTangents = mascotFloats("-3.038 0 0 0 0 -3.038 0 0 3.038 0 0 0 0 3.038 0 0"),
            outTangents = mascotFloats("0 0 3.038 0 0 0 0 3.038 0 0 -3.038 0 0 0 0 -3.038"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF6B6BL, 1f),
        ),
    ),
    54 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("6 0 4.243 4.243 0 6 -4.243 4.243 -6 0 -4.243 -4.243 0 -6 4.243 -4.243"),
            inTangents = mascotFloats(
                "0 -1.591 1.125 -1.125 1.591 0 1.125 1.125 0 1.591 -1.125 1.125 -1.591 0 " +
                    "-1.125 -1.125"
            ),
            outTangents = mascotFloats(
                "0 1.591 -1.125 1.125 -1.591 0 -1.125 -1.125 0 -1.591 1.125 -1.125 1.591 0 " +
                    "1.125 1.125"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF6B6BL, 1f),
        ),
    ),
    56 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 20 -20 -7 -7 -20 0 -15 7 -20 20 -7"),
            inTangents = mascotFloats("2 -2 0 13 -7 0 -1 -3 -4 0 0 -8"),
            outTangents = mascotFloats("-2 -2 0 -8 4 0 1 -3 7 0 0 13"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF7E97L, 1f),
        ),
    ),
    61 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 -21 14 6 0 21 -14 6"),
            inTangents = mascotFloats("0 0 0 -9 7.7 0 0 8.5"),
            outTangents = mascotFloats("0 0 0 8.5 -7.7 0 0 -9"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF5FC3F7L, 1f),
        ),
    ),
    62 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("3 0 2.121 3.536 0 5 -2.121 3.536 -3 0 -2.121 -3.536 0 -5 2.121 -3.536"),
            inTangents = mascotFloats(
                "0 -1.326 0.563 -0.938 0.796 0 0.563 0.938 0 1.326 -0.563 0.938 -0.796 0 " +
                    "-0.563 -0.938"
            ),
            outTangents = mascotFloats(
                "0 1.326 -0.563 0.938 -0.796 0 -0.563 -0.938 0 -1.326 0.563 -0.938 0.796 0 " +
                    "0.563 0.938"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFFFFFL, 0.6f),
        ),
    ),
    63 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "0 -16 4.114 -5.663 15.217 -4.944 6.657 2.163 9.405 12.944 0 7 -9.405 12.944 " +
                    "-6.657 2.163 -15.217 -4.944 -4.114 -5.663"
            ),
            inTangents = mascotFloats("0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0"),
            outTangents = mascotFloats("0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFD166L, 1f),
        ),
    ),
    65 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("4 -27 -15 2 0 2 -6 27 15 -5 0 -5"),
            inTangents = mascotFloats("0 0 0 0 0 0 0 0 0 0 0 0"),
            outTangents = mascotFloats("0 0 0 0 0 0 0 0 0 0 0 0"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF1D543DL, 2.5f, 1f),
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF5CF2A7L, 1f),
        ),
    ),
)
