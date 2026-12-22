package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotColorRole
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotPaint
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotPathData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotShape
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotArgbs
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotFloats

/**
 * Core rig shapes (shadows, antennas, arms, torso, head, keylights, and eye expressions)
 * keyed by clip shape index.
 */
internal val AdbMascotCoreShapes: List<Pair<Int, MascotShape>> = listOf(
    0 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "86 0 60.811 9.899 0 14 -60.811 9.899 -86 0 -60.811 -9.899 0 -14 60.811 " +
                    "-9.899"
            ),
            inTangents = mascotFloats(
                "0 -3.713 16.128 -2.626 22.809 0 16.128 2.626 0 3.713 -16.128 2.626 -22.809 0 " +
                    "-16.128 -2.626"
            ),
            outTangents = mascotFloats(
                "0 3.713 -16.128 2.626 -22.809 0 -16.128 -2.626 0 -3.713 16.128 -2.626 22.809 " +
                    "0 16.128 2.626"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Shadow,
                baseAlpha = 1f,
                centerX = 0f,
                centerY = 0f,
                radius = 86f,
                offsets = mascotFloats("0 0.32 0.62 0.92 1"),
                argbs = mascotArgbs("1C000000 10000000 05000000 00000000 00000000"),
                scaleY = 0.163f,
            ),
        ),
    ),
    1 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "48 0 33.941 4.95 0 7 -33.941 4.95 -48 0 -33.941 -4.95 0 -7 33.941 -4.95"
            ),
            inTangents = mascotFloats(
                "0 -1.857 9.002 -1.313 12.73 0 9.002 1.313 0 1.857 -9.002 1.313 -12.73 0 " +
                    "-9.002 -1.313"
            ),
            outTangents = mascotFloats(
                "0 1.857 -9.002 1.313 -12.73 0 -9.002 -1.313 0 -1.857 9.002 -1.313 12.73 0 " +
                    "9.002 1.313"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Shadow,
                baseAlpha = 1f,
                centerX = 0f,
                centerY = 0f,
                radius = 48f,
                offsets = mascotFloats("0 0.36 0.7 0.95 1"),
                argbs = mascotArgbs("24000000 12000000 04000000 00000000 00000000"),
                scaleY = 0.146f,
            ),
        ),
    ),
    2 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 -23 0 -23 6 -17 6 17 0 23 0 23 -6 17 -6 -17"),
            inTangents = mascotFloats("-3.314 0 0 0 0 -3.314 0 0 3.314 0 0 0 0 3.314 0 0"),
            outTangents = mascotFloats("0 0 3.314 0 0 0 0 3.314 0 0 -3.314 0 0 0 0 -3.314"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Limbs, 0xFF2F6378L, 1f),
        ),
    ),
    3 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 -23 0 -23 6 -17 6 17 0 23 0 23 -6 17 -6 -17"),
            inTangents = mascotFloats("-3.314 0 0 0 0 -3.314 0 0 3.314 0 0 0 0 3.314 0 0"),
            outTangents = mascotFloats("0 0 3.314 0 0 0 0 3.314 0 0 -3.314 0 0 0 0 -3.314"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.LinearGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                startX = -6f,
                startY = 0f,
                endX = 6f,
                endY = 0f,
                offsets = mascotFloats("0 0.44 1"),
                argbs = mascotArgbs("3AFFFFFF 0AFFFFFF 44000000"),
            ),
        ),
    ),
    4 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 -31 0 -31 12 -19 12 19 0 31 0 31 -12 19 -12 -19"),
            inTangents = mascotFloats("-6.627 0 0 0 0 -6.627 0 0 6.627 0 0 0 0 6.627 0 0"),
            outTangents = mascotFloats("0 0 6.627 0 0 0 0 6.627 0 0 -6.627 0 0 0 0 -6.627"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Limbs, 0xFF2F6378L, 1f),
        ),
    ),
    5 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("0 -31 0 -31 12 -19 12 19 0 31 0 31 -12 19 -12 -19"),
            inTangents = mascotFloats("-6.627 0 0 0 0 -6.627 0 0 6.627 0 0 0 0 6.627 0 0"),
            outTangents = mascotFloats("0 0 6.627 0 0 0 0 6.627 0 0 -6.627 0 0 0 0 -6.627"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                centerX = -6f,
                centerY = -18f,
                radius = 38.75f,
                offsets = mascotFloats("0 0.4 0.76 1"),
                argbs = mascotArgbs("38FFFFFF 0EFFFFFF 18000000 4A000000"),
            ),
        ),
    ),
    6 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-64 -51 64 -51 70 -45 70 -15 0 51 -70 -15 -70 -45"),
            inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
            outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.HeadBody, 0xFF2E6F54L, 1f),
        ),
    ),
    7 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-64 -51 64 -51 70 -45 70 -15 0 51 -70 -15 -70 -45"),
            inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
            outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                centerX = -26f,
                centerY = -32f,
                radius = 89.6f,
                offsets = mascotFloats("0 0.38 0.72 1"),
                argbs = mascotArgbs("2EFFFFFF 0CFFFFFF 0E000000 48000000"),
            ),
        ),
    ),
    8 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-64 -51 64 -51 70 -45 70 -15 0 51 -70 -15 -70 -45"),
            inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
            outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.LinearGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                startX = 0f,
                startY = -70f,
                endX = 0f,
                endY = 70f,
                offsets = mascotFloats("0 0.18 0.42"),
                argbs = mascotArgbs("38000000 0E000000 00000000"),
            ),
        ),
    ),
    9 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-64 -51 64 -51 70 -45 70 -15 0 51 -70 -15 -70 -45"),
            inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
            outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                centerX = 0f,
                centerY = 50f,
                radius = 43.037f,
                offsets = mascotFloats("0 1"),
                argbs = mascotArgbs("1AFFFFFF 00FFFFFF"),
            ),
        ),
    ),
    10 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "216 236 200.77 272.77 164 288 127.23 272.77 112 236 127.23 199.23 164 184 " +
                    "200.77 199.23"
            ),
            inTangents = mascotFloats(
                "0 -13.791 9.752 -9.752 13.791 0 9.752 9.752 0 13.791 -9.752 9.752 -13.791 0 " +
                    "-9.752 -9.752"
            ),
            outTangents = mascotFloats(
                "0 13.791 -9.752 9.752 -13.791 0 -9.752 -9.752 0 -13.791 9.752 -9.752 13.791 " +
                    "0 9.752 9.752"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Keylight,
                baseAlpha = 1f,
                centerX = 164f,
                centerY = 236f,
                radius = 52f,
                offsets = mascotFloats("0 0.42 1"),
                argbs = mascotArgbs("2AFFFFFF 0EFFFFFF 00FFFFFF"),
            ),
        ),
    ),
    11 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-70 34 0 -40 70 34 64 40 -64 40"),
            inTangents = mascotFloats("0 4 -42 0 0 -44 4 0 0 0"),
            outTangents = mascotFloats("0 -44 42 0 0 4 0 0 -4 0"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.HeadBody, 0xFF2E6F54L, 1f),
        ),
    ),
    12 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-70 34 0 -40 70 34 64 40 -64 40"),
            inTangents = mascotFloats("0 4 -42 0 0 -44 4 0 0 0"),
            outTangents = mascotFloats("0 -44 42 0 0 4 0 0 -4 0"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                centerX = -26f,
                centerY = -26f,
                radius = 87.5f,
                offsets = mascotFloats("0 0.35 0.7 1"),
                argbs = mascotArgbs("34FFFFFF 12FFFFFF 08000000 44000000"),
            ),
        ),
    ),
    13 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-70 34 0 -40 70 34 64 40 -64 40"),
            inTangents = mascotFloats("0 4 -42 0 0 -44 4 0 0 0"),
            outTangents = mascotFloats("0 -44 42 0 0 4 0 0 -4 0"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                centerX = 0f,
                centerY = 44f,
                radius = 46.957f,
                offsets = mascotFloats("0 0.45 1"),
                argbs = mascotArgbs("1EFFFFFF 06FFFFFF 00FFFFFF"),
            ),
        ),
    ),
    14 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "10 0 7.071 7.425 0 10.5 -7.071 7.425 -10 0 -7.071 -7.425 0 -10.5 7.071 " +
                    "-7.425"
            ),
            inTangents = mascotFloats(
                "0 -2.785 1.875 -1.969 2.652 0 1.875 1.969 0 2.785 -1.875 1.969 -2.652 0 " +
                    "-1.875 -1.969"
            ),
            outTangents = mascotFloats(
                "0 2.785 -1.875 1.969 -2.652 0 -1.875 -1.969 0 -2.785 1.875 -1.969 2.652 0 " +
                    "1.875 1.969"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Eyes, 0xFFECFBF3L, 1f),
        ),
    ),
    15 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-8 -4 8 -4"),
            inTangents = mascotFloats("2 8 -2 6"),
            outTangents = mascotFloats("2 6 -2 8"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF000000L, 0.102f),
        ),
    ),
    16 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "3.1 0 2.192 1.485 0 2.1 -2.192 1.485 -3.1 0 -2.192 -1.485 0 -2.1 2.192 " +
                    "-1.485"
            ),
            inTangents = mascotFloats(
                "0 -0.557 0.581 -0.394 0.822 0 0.581 0.394 0 0.557 -0.581 0.394 -0.822 0 " +
                    "-0.581 -0.394"
            ),
            outTangents = mascotFloats(
                "0 0.557 -0.581 0.394 -0.822 0 -0.581 -0.394 0 -0.557 0.581 -0.394 0.822 0 " +
                    "0.581 0.394"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFFFFFL, 0.584f),
        ),
    ),
    17 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "228 136 209.255 175.598 164 192 118.745 175.598 100 136 118.745 96.402 164 " +
                    "80 209.255 96.402"
            ),
            inTangents = mascotFloats(
                "0 -14.852 12.002 -10.502 16.974 0 12.002 10.502 0 14.852 -12.002 10.502 " +
                    "-16.974 0 -12.002 -10.502"
            ),
            outTangents = mascotFloats(
                "0 14.852 -12.002 10.502 -16.974 0 -12.002 -10.502 0 -14.852 12.002 -10.502 " +
                    "16.974 0 12.002 10.502"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Keylight,
                baseAlpha = 1f,
                centerX = 164f,
                centerY = 136f,
                radius = 64f,
                offsets = mascotFloats("0 0.4 1"),
                argbs = mascotArgbs("34FFFFFF 12FFFFFF 00FFFFFF"),
            ),
        ),
    ),
    18 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "286 331 260.811 340.9 200 345 139.189 340.9 114 331 139.189 321.1 200 317 " +
                    "260.811 321.1"
            ),
            inTangents = mascotFloats(
                "0 -3.713 16.128 -2.626 22.809 0 16.128 2.626 0 3.713 -16.128 2.626 -22.809 0 " +
                    "-16.128 -2.626"
            ),
            outTangents = mascotFloats(
                "0 3.713 -16.128 2.626 -22.809 0 -16.128 -2.626 0 -3.713 16.128 -2.626 22.809 " +
                    "0 16.128 2.626"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Shadow,
                baseAlpha = 1f,
                centerX = 200f,
                centerY = 331f,
                radius = 86f,
                offsets = mascotFloats("0 0.32 0.62 0.92 1"),
                argbs = mascotArgbs("1C000000 10000000 05000000 00000000 00000000"),
                scaleY = 0.163f,
            ),
        ),
    ),
    19 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "248 331 233.941 335.95 200 338 166.059 335.95 152 331 166.059 326.05 200 324 " +
                    "233.941 326.05"
            ),
            inTangents = mascotFloats(
                "0 -1.857 9.002 -1.313 12.73 0 9.002 1.313 0 1.857 -9.002 1.313 -12.73 0 " +
                    "-9.002 -1.313"
            ),
            outTangents = mascotFloats(
                "0 1.857 -9.002 1.313 -12.73 0 -9.002 -1.313 0 -1.857 9.002 -1.313 12.73 0 " +
                    "9.002 1.313"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Shadow,
                baseAlpha = 1f,
                centerX = 200f,
                centerY = 331f,
                radius = 48f,
                offsets = mascotFloats("0 0.36 0.7 0.95 1"),
                argbs = mascotArgbs("24000000 12000000 04000000 00000000 00000000"),
                scaleY = 0.146f,
            ),
        ),
    ),
    20 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("114 218 114 218 126 230 126 268 114 280 114 280 102 268 102 230"),
            inTangents = mascotFloats("-6.627 0 0 0 0 -6.627 0 0 6.627 0 0 0 0 6.627 0 0"),
            outTangents = mascotFloats("0 0 6.627 0 0 0 0 6.627 0 0 -6.627 0 0 0 0 -6.627"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Limbs, 0xFF2F6378L, 1f),
        ),
    ),
    21 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("114 218 114 218 126 230 126 268 114 280 114 280 102 268 102 230"),
            inTangents = mascotFloats("-6.627 0 0 0 0 -6.627 0 0 6.627 0 0 0 0 6.627 0 0"),
            outTangents = mascotFloats("0 0 6.627 0 0 0 0 6.627 0 0 -6.627 0 0 0 0 -6.627"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                centerX = 108f,
                centerY = 231f,
                radius = 38.75f,
                offsets = mascotFloats("0 0.4 0.76 1"),
                argbs = mascotArgbs("38FFFFFF 0EFFFFFF 18000000 4A000000"),
            ),
        ),
    ),
    22 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("286 218 286 218 298 230 298 268 286 280 286 280 274 268 274 230"),
            inTangents = mascotFloats("-6.627 0 0 0 0 -6.627 0 0 6.627 0 0 0 0 6.627 0 0"),
            outTangents = mascotFloats("0 0 6.627 0 0 0 0 6.627 0 0 -6.627 0 0 0 0 -6.627"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Limbs, 0xFF2F6378L, 1f),
        ),
    ),
    23 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("286 218 286 218 298 230 298 268 286 280 286 280 274 268 274 230"),
            inTangents = mascotFloats("-6.627 0 0 0 0 -6.627 0 0 6.627 0 0 0 0 6.627 0 0"),
            outTangents = mascotFloats("0 0 6.627 0 0 0 0 6.627 0 0 -6.627 0 0 0 0 -6.627"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                centerX = 280f,
                centerY = 231f,
                radius = 38.75f,
                offsets = mascotFloats("0 0.4 0.76 1"),
                argbs = mascotArgbs("38FFFFFF 0EFFFFFF 18000000 4A000000"),
            ),
        ),
    ),
    26 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-11 0 11 0"),
            inTangents = mascotFloats("0 0 -7.333 -10.667"),
            outTangents = mascotFloats("7.333 -10.667 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.Eyes, 0xFFEAFBF2L, 6.002f, 1f),
        ),
    ),
    29 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("136 216 264 216 270 222 270 252 200 318 130 252 130 222"),
            inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
            outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.HeadBody, 0xFF2E6F54L, 1f),
        ),
    ),
    30 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("136 216 264 216 270 222 270 252 200 318 130 252 130 222"),
            inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
            outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                centerX = 174f,
                centerY = 235f,
                radius = 89.6f,
                offsets = mascotFloats("0 0.38 0.72 1"),
                argbs = mascotArgbs("2EFFFFFF 0CFFFFFF 0E000000 48000000"),
            ),
        ),
    ),
    31 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("136 216 264 216 270 222 270 252 200 318 130 252 130 222"),
            inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
            outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.LinearGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                startX = 200f,
                startY = 197f,
                endX = 200f,
                endY = 337f,
                offsets = mascotFloats("0 0.18 0.42"),
                argbs = mascotArgbs("38000000 0E000000 00000000"),
            ),
        ),
    ),
    32 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("136 216 264 216 270 222 270 252 200 318 130 252 130 222"),
            inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
            outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.RadialGradientFill(
                role = MascotColorRole.Fixed,
                baseAlpha = 1f,
                centerX = 200f,
                centerY = 317f,
                radius = 43.037f,
                offsets = mascotFloats("0 1"),
                argbs = mascotArgbs("1AFFFFFF 00FFFFFF"),
            ),
        ),
    ),
    34 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "180 174.5 177.071 181.925 170 185 162.929 181.925 160 174.5 162.929 167.075 " +
                    "170 164 177.071 167.075"
            ),
            inTangents = mascotFloats(
                "0 -2.785 1.875 -1.969 2.652 0 1.875 1.969 0 2.785 -1.875 1.969 -2.652 0 " +
                    "-1.875 -1.969"
            ),
            outTangents = mascotFloats(
                "0 2.785 -1.875 1.969 -2.652 0 -1.875 -1.969 0 -2.785 1.875 -1.969 2.652 0 " +
                    "1.875 1.969"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Eyes, 0xFFECFBF3L, 1f),
        ),
    ),
    35 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("162 176.5 178 176.5"),
            inTangents = mascotFloats("2 8 -2 6"),
            outTangents = mascotFloats("2 6 -2 8"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF000000L, 0.102f),
        ),
    ),
    36 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "170.6 169.4 169.692 170.885 167.5 171.5 165.308 170.885 164.4 169.4 165.308 " +
                    "167.915 167.5 167.3 169.692 167.915"
            ),
            inTangents = mascotFloats(
                "0 -0.557 0.581 -0.394 0.822 0 0.581 0.394 0 0.557 -0.581 0.394 -0.822 0 " +
                    "-0.581 -0.394"
            ),
            outTangents = mascotFloats(
                "0 0.557 -0.581 0.394 -0.822 0 -0.581 -0.394 0 -0.557 0.581 -0.394 0.822 0 " +
                    "0.581 0.394"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFFFFFL, 0.584f),
        ),
    ),
    37 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "240 174.5 237.071 181.925 230 185 222.929 181.925 220 174.5 222.929 167.075 " +
                    "230 164 237.071 167.075"
            ),
            inTangents = mascotFloats(
                "0 -2.785 1.875 -1.969 2.652 0 1.875 1.969 0 2.785 -1.875 1.969 -2.652 0 " +
                    "-1.875 -1.969"
            ),
            outTangents = mascotFloats(
                "0 2.785 -1.875 1.969 -2.652 0 -1.875 -1.969 0 -2.785 1.875 -1.969 2.652 0 " +
                    "1.875 1.969"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Eyes, 0xFFECFBF3L, 1f),
        ),
    ),
    38 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("222 176.5 238 176.5"),
            inTangents = mascotFloats("2 8 -2 6"),
            outTangents = mascotFloats("2 6 -2 8"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF000000L, 0.102f),
        ),
    ),
    39 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "230.6 169.4 229.692 170.885 227.5 171.5 225.308 170.885 224.4 169.4 225.308 " +
                    "167.915 227.5 167.3 229.692 167.915"
            ),
            inTangents = mascotFloats(
                "0 -0.557 0.581 -0.394 0.822 0 0.581 0.394 0 0.557 -0.581 0.394 -0.822 0 " +
                    "-0.581 -0.394"
            ),
            outTangents = mascotFloats(
                "0 0.557 -0.581 0.394 -0.822 0 -0.581 -0.394 0 -0.557 0.581 -0.394 0.822 0 " +
                    "0.581 0.394"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFFFFFL, 0.584f),
        ),
    ),
    48 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-11 0 11 0"),
            inTangents = mascotFloats("0 0 -7.333 -10.667"),
            outTangents = mascotFloats("7.333 -10.667 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.Eyes, 0xFFEAFBF2L, 5.99f, 1f),
        ),
    ),
    50 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-11 0 11 0"),
            inTangents = mascotFloats("0 0 -7.333 8"),
            outTangents = mascotFloats("7.333 8 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.Eyes, 0xFFEAFBF2L, 5.5f, 1f),
        ),
    ),
    51 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats(
                "13 0 9.192 9.899 0 14 -9.192 9.899 -13 0 -9.192 -9.899 0 -14 9.192 -9.899"
            ),
            inTangents = mascotFloats(
                "0 -3.713 2.438 -2.626 3.448 0 2.438 2.626 0 3.713 -2.438 2.626 -3.448 0 " +
                    "-2.438 -2.626"
            ),
            outTangents = mascotFloats(
                "0 3.713 -2.438 2.626 -3.448 0 -2.438 -2.626 0 -3.713 2.438 -2.626 3.448 0 " +
                    "2.438 2.626"
            ),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Eyes, 0xFFEAFBF2L, 1f),
        ),
    ),
    55 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-11 0 11 0"),
            inTangents = mascotFloats("0 0 -7.333 -10.667"),
            outTangents = mascotFloats("7.333 -10.667 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.Eyes, 0xFFEAFBF2L, 5.975f, 1f),
        ),
    ),
    57 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-11 -9.5 12 0.5 -4 6.5"),
            inTangents = mascotFloats("-0.667 8 0 0 7.333 2"),
            outTangents = mascotFloats("0 0 -3.333 6 -5.333 -2.667"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Eyes, 0xFFEAFBF2L, 1f),
        ),
    ),
    58 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-9 -9 9 9"),
            inTangents = mascotFloats("0 0 0 0"),
            outTangents = mascotFloats("0 0 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.Eyes, 0xFFEAFBF2L, 5.499f, 1f),
        ),
    ),
    59 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("9 -9 -9 9"),
            inTangents = mascotFloats("0 0 0 0"),
            outTangents = mascotFloats("0 0 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.Eyes, 0xFFEAFBF2L, 5.499f, 1f),
        ),
    ),
    60 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("11 -9.5 -12 0.5 4 6.5"),
            inTangents = mascotFloats("0.667 8 0 0 -7.333 2"),
            outTangents = mascotFloats("0 0 3.333 6 5.333 -2.667"),
            closed = true,
        ),
        paints = listOf(
            MascotPaint.SolidFill(MascotColorRole.Eyes, 0xFFEAFBF2L, 1f),
        ),
    ),
    64 to MascotShape(
        path = MascotPathData(
            vertices = mascotFloats("-11 0 11 0"),
            inTangents = mascotFloats("0 0 -7.334 8"),
            outTangents = mascotFloats("7.334 8 0 0"),
            closed = false,
        ),
        paints = listOf(
            MascotPaint.SolidStroke(MascotColorRole.Eyes, 0xFFEAFBF2L, 5.492f, 1f),
        ),
    ),
)
