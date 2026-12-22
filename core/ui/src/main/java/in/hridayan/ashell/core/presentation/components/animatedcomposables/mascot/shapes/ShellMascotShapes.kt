package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotColorRole
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotPaint
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotPathData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotShape
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotArgbs
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotFloats

internal object ShellMascotShapes {
    val all: List<MascotShape> by lazy { ShellMascotShapesData }
}

private val ShellMascotShapesData: List<MascotShape> by lazy {
    listOf(
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats(
                    "86 0 60.811 9.899 0 14 -60.811 9.899 -86 0 -60.811 -9.899 0 -14 60.811 -9.899"
                ),
                inTangents = mascotFloats(
                    "0 -3.713 16.128 -2.626 22.809 0 16.128 2.626 0 3.713 -16.128 2.626 -22.809 0 -16.128 " +
                        "-2.626"
                ),
                outTangents = mascotFloats(
                    "0 3.713 -16.128 2.626 -22.809 0 -16.128 -2.626 0 -3.713 16.128 -2.626 22.809 0 " +
                        "16.128 2.626"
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
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("48 0 33.941 4.95 0 7 -33.941 4.95 -48 0 -33.941 -4.95 0 -7 33.941 -4.95"),
                inTangents = mascotFloats(
                    "0 -1.857 9.002 -1.313 12.73 0 9.002 1.313 0 1.857 -9.002 1.313 -12.73 0 -9.002 " +
                        "-1.313"
                ),
                outTangents = mascotFloats(
                    "0 1.857 -9.002 1.313 -12.73 0 -9.002 -1.313 0 -1.857 9.002 -1.313 12.73 0 9.002 " +
                        "1.313"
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
        MascotShape(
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
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("0 -23 0 -23 6 -17 6 17 0 23 0 23 -6 17 -6 -17"),
                inTangents = mascotFloats("-3.314 0 0 0 0 -3.314 0 0 3.314 0 0 0 0 3.314 0 0"),
                outTangents = mascotFloats("0 0 3.314 0 0 0 0 3.314 0 0 -3.314 0 0 0 0 -3.314"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.LinearGradientFill(
                    role = MascotColorRole.Limbs,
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
        MascotShape(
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
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-64 -51 64 -51 70 -45 70 -15 0 51 -70 -15 -70 -45"),
                inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
                outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.RadialGradientFill(
                    role = MascotColorRole.HeadBody,
                    baseAlpha = 1f,
                    centerX = -26f,
                    centerY = -32f,
                    radius = 89.6f,
                    offsets = mascotFloats("0 0.38 0.72 1"),
                    argbs = mascotArgbs("2EFFFFFF 0CFFFFFF 0E000000 48000000"),
                    scaleY = 1f,
                ),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-64 -51 64 -51 70 -45 70 -15 0 51 -70 -15 -70 -45"),
                inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
                outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.LinearGradientFill(
                    role = MascotColorRole.HeadBody,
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
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-64 -51 64 -51 70 -45 70 -15 0 51 -70 -15 -70 -45"),
                inTangents = mascotFloats("-4 0 0 0 0 -4 0 0 42 0 0 41 0 0"),
                outTangents = mascotFloats("0 0 4 0 0 0 0 41 -42 0 0 0 0 -4"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.RadialGradientFill(
                    role = MascotColorRole.HeadBody,
                    baseAlpha = 1f,
                    centerX = 0f,
                    centerY = 50f,
                    radius = 63f,
                    offsets = mascotFloats("0 1"),
                    argbs = mascotArgbs("1AFFFFFF 00FFFFFF"),
                    scaleY = 1f,
                ),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("52 0 36.77 36.77 0 52 -36.77 36.77 -52 0 -36.77 -36.77 0 -52 36.77 -36.77"),
                inTangents = mascotFloats(
                    "0 -13.791 9.752 -9.752 13.791 0 9.752 9.752 0 13.791 -9.752 9.752 -13.791 0 -9.752 " +
                        "-9.752"
                ),
                outTangents = mascotFloats(
                    "0 13.791 -9.752 9.752 -13.791 0 -9.752 -9.752 0 -13.791 9.752 -9.752 13.791 0 9.752 " +
                        "9.752"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.RadialGradientFill(
                    role = MascotColorRole.Keylight,
                    baseAlpha = 1f,
                    centerX = 0f,
                    centerY = 0f,
                    radius = 52f,
                    offsets = mascotFloats("0 0.42 1"),
                    argbs = mascotArgbs("2AFFFFFF 0EFFFFFF 00FFFFFF"),
                    scaleY = 1f,
                ),
            ),
        ),
        MascotShape(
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
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-70 34 0 -40 70 34 64 40 -64 40"),
                inTangents = mascotFloats("0 4 -42 0 0 -44 4 0 0 0"),
                outTangents = mascotFloats("0 -44 42 0 0 4 0 0 -4 0"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.RadialGradientFill(
                    role = MascotColorRole.HeadBody,
                    baseAlpha = 1f,
                    centerX = -26f,
                    centerY = -26f,
                    radius = 87.5f,
                    offsets = mascotFloats("0 0.35 0.7 1"),
                    argbs = mascotArgbs("34FFFFFF 12FFFFFF 08000000 44000000"),
                    scaleY = 1f,
                ),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-70 34 0 -40 70 34 64 40 -64 40"),
                inTangents = mascotFloats("0 4 -42 0 0 -44 4 0 0 0"),
                outTangents = mascotFloats("0 -44 42 0 0 4 0 0 -4 0"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.RadialGradientFill(
                    role = MascotColorRole.HeadBody,
                    baseAlpha = 1f,
                    centerX = 0f,
                    centerY = 44f,
                    radius = 70f,
                    offsets = mascotFloats("0 0.45 1"),
                    argbs = mascotArgbs("1EFFFFFF 06FFFFFF 00FFFFFF"),
                    scaleY = 1f,
                ),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats(
                    "10 0 7.071 7.425 0 10.5 -7.071 7.425 -10 0 -7.071 -7.425 0 -10.5 7.071 -7.425"
                ),
                inTangents = mascotFloats(
                    "0 -2.785 1.875 -1.969 2.652 0 1.875 1.969 0 2.785 -1.875 1.969 -2.652 0 -1.875 " +
                        "-1.969"
                ),
                outTangents = mascotFloats(
                    "0 2.785 -1.875 1.969 -2.652 0 -1.875 -1.969 0 -2.785 1.875 -1.969 2.652 0 1.875 " +
                        "1.969"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Eyes, 0xFFECFBF3L, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-8 2 8 2"),
                inTangents = mascotFloats("2 8 -2 6"),
                outTangents = mascotFloats("2 6 -2 8"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF000000L, 0.102f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats(
                    "0.6 -5.1 -0.308 -3.615 -2.5 -3 -4.692 -3.615 -5.6 -5.1 -4.692 -6.585 -2.5 -7.2 " +
                        "-0.308 -6.585"
                ),
                inTangents = mascotFloats(
                    "0 -0.557 0.581 -0.394 0.822 0 0.581 0.394 0 0.557 -0.581 0.394 -0.822 0 -0.581 " +
                        "-0.394"
                ),
                outTangents = mascotFloats(
                    "0 0.557 -0.581 0.394 -0.822 0 -0.581 -0.394 0 -0.557 0.581 -0.394 0.822 0 0.581 " +
                        "0.394"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFFFFFL, 0.584f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats(
                    "64 0 45.255 39.598 0 56 -45.255 39.598 -64 0 -45.255 -39.598 0 -56 45.255 -39.598"
                ),
                inTangents = mascotFloats(
                    "0 -14.852 12.002 -10.502 16.974 0 12.002 10.502 0 14.852 -12.002 10.502 -16.974 0 " +
                        "-12.002 -10.502"
                ),
                outTangents = mascotFloats(
                    "0 14.852 -12.002 10.502 -16.974 0 -12.002 -10.502 0 -14.852 12.002 -10.502 16.974 0 " +
                        "12.002 10.502"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.RadialGradientFill(
                    role = MascotColorRole.Keylight,
                    baseAlpha = 1f,
                    centerX = 0f,
                    centerY = 0f,
                    radius = 64f,
                    offsets = mascotFloats("0 0.4 1"),
                    argbs = mascotArgbs("34FFFFFF 12FFFFFF 00FFFFFF"),
                    scaleY = 1f,
                ),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-47 -36 47 -36 59 -24 59 24 47 36 -47 36 -59 24 -59 -24"),
                inTangents = mascotFloats("-6.627 0 0 0 0 -6.627 0 0 6.627 0 0 0 0 6.627 0 0"),
                outTangents = mascotFloats("0 0 6.627 0 0 0 0 6.627 0 0 -6.627 0 0 0 0 -6.627"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.TerminalSurface, 0xFF132920L, 1f),
                MascotPaint.SolidStroke(MascotColorRole.TerminalAccent, 0xFF4CE29BL, 4.72f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats(
                    "-42 -23 -42.879 -20.879 -45 -20 -47.121 -20.879 -48 -23 -47.121 -25.121 -45 -26 " +
                        "-42.879 -25.121"
                ),
                inTangents = mascotFloats(
                    "0 -0.796 0.563 -0.563 0.796 0 0.563 0.563 0 0.796 -0.563 0.563 -0.796 0 -0.563 " +
                        "-0.563"
                ),
                outTangents = mascotFloats(
                    "0 0.796 -0.563 0.563 -0.796 0 -0.563 -0.563 0 -0.796 0.563 -0.563 0.796 0 0.563 " +
                        "0.563"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF7A6BL, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats(
                    "-31 -23 -31.879 -20.879 -34 -20 -36.121 -20.879 -37 -23 -36.121 -25.121 -34 -26 " +
                        "-31.879 -25.121"
                ),
                inTangents = mascotFloats(
                    "0 -0.796 0.563 -0.563 0.796 0 0.563 0.563 0 0.796 -0.563 0.563 -0.796 0 -0.563 " +
                        "-0.563"
                ),
                outTangents = mascotFloats(
                    "0 0.796 -0.563 0.563 -0.796 0 -0.563 -0.563 0 -0.796 0.563 -0.563 0.796 0 0.563 " +
                        "0.563"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFD166L, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats(
                    "-20 -23 -20.879 -20.879 -23 -20 -25.121 -20.879 -26 -23 -25.121 -25.121 -23 -26 " +
                        "-20.879 -25.121"
                ),
                inTangents = mascotFloats(
                    "0 -0.796 0.563 -0.563 0.796 0 0.563 0.563 0 0.796 -0.563 0.563 -0.796 0 -0.563 " +
                        "-0.563"
                ),
                outTangents = mascotFloats(
                    "0 0.796 -0.563 0.563 -0.796 0 -0.563 -0.563 0 -0.796 0.563 -0.563 0.796 0 0.563 " +
                        "0.563"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.TerminalAccent, 0xFF5CF2A7L, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-40 -2 -24 8 -40 18"),
                inTangents = mascotFloats("0 0 0 0 0 0"),
                outTangents = mascotFloats("0 0 0 0 0 0"),
                closed = false,
            ),
            paints = listOf(
                MascotPaint.SolidStroke(MascotColorRole.TerminalAccent, 0xFF5CF2A7L, 6.49f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-15 18 10 18"),
                inTangents = mascotFloats("0 0 0 0"),
                outTangents = mascotFloats("0 0 0 0"),
                closed = false,
            ),
            paints = listOf(
                MascotPaint.SolidStroke(MascotColorRole.TerminalContent, 0xFFB6F5D6L, 5.9f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-1.5 -9 1.5 -9 3.5 -7 3.5 7 1.5 9 -1.5 9 -3.5 7 -3.5 -7"),
                inTangents = mascotFloats("-1.105 0 0 0 0 -1.105 0 0 1.105 0 0 0 0 1.105 0 0"),
                outTangents = mascotFloats("0 0 1.105 0 0 0 0 1.105 0 0 -1.105 0 0 0 0 -1.105"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.TerminalAccent, 0xFF5CF2A7L, 1f),
            ),
        ),
        MascotShape(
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
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("0 -31 0 -31 12 -19 12 19 0 31 0 31 -12 19 -12 -19"),
                inTangents = mascotFloats("-6.627 0 0 0 0 -6.627 0 0 6.627 0 0 0 0 6.627 0 0"),
                outTangents = mascotFloats("0 0 6.627 0 0 0 0 6.627 0 0 -6.627 0 0 0 0 -6.627"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.RadialGradientFill(
                    role = MascotColorRole.Limbs,
                    baseAlpha = 1f,
                    centerX = -6f,
                    centerY = -18f,
                    radius = 38.75f,
                    offsets = mascotFloats("0 0.4 0.76 1"),
                    argbs = mascotArgbs("38FFFFFF 0EFFFFFF 18000000 4A000000"),
                    scaleY = 1f,
                ),
            ),
        ),
        MascotShape(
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
        MascotShape(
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
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("13 0 9.192 9.899 0 14 -9.192 9.899 -13 0 -9.192 -9.899 0 -14 9.192 -9.899"),
                inTangents = mascotFloats(
                    "0 -3.713 2.438 -2.626 3.448 0 2.438 2.626 0 3.713 -2.438 2.626 -3.448 0 -2.438 " +
                        "-2.626"
                ),
                outTangents = mascotFloats(
                    "0 3.713 -2.438 2.626 -3.448 0 -2.438 -2.626 0 -3.713 2.438 -2.626 3.448 0 2.438 " +
                        "2.626"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Eyes, 0xFFEAFBF2L, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("0 -26 0 -26 5.5 -20.5 5.5 2.5 0 8 0 8 -5.5 2.5 -5.5 -20.5"),
                inTangents = mascotFloats("-3.038 0 0 0 0 -3.038 0 0 3.038 0 0 0 0 3.038 0 0"),
                outTangents = mascotFloats("0 0 3.038 0 0 0 0 3.038 0 0 -3.038 0 0 0 0 -3.038"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF6B6BL, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("6 20 4.243 24.243 0 26 -4.243 24.243 -6 20 -4.243 15.757 0 14 4.243 15.757"),
                inTangents = mascotFloats(
                    "0 -1.591 1.125 -1.125 1.591 0 1.125 1.125 0 1.591 -1.125 1.125 -1.591 0 -1.125 " +
                        "-1.125"
                ),
                outTangents = mascotFloats(
                    "0 1.591 -1.125 1.125 -1.591 0 -1.125 -1.125 0 -1.591 1.125 -1.125 1.591 0 1.125 " +
                        "1.125"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF6B6BL, 1f),
            ),
        ),
        MascotShape(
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
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-2 6 -2.879 9.536 -5 11 -7.121 9.536 -8 6 -7.121 2.464 -5 1 -2.879 2.464"),
                inTangents = mascotFloats(
                    "0 -1.326 0.563 -0.938 0.796 0 0.563 0.938 0 1.326 -0.563 0.938 -0.796 0 -0.563 " +
                        "-0.938"
                ),
                outTangents = mascotFloats(
                    "0 1.326 -0.563 0.938 -0.796 0 -0.563 -0.938 0 -1.326 0.563 -0.938 0.796 0 0.563 " +
                        "0.938"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFFFFFL, 0.6f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("0 -21 5 -17.5 21 13.5 17 20 -17 20 -21 13.5 -5 -17.5"),
                inTangents = mascotFloats("-2 0 -1 -2 0 0 3.5 0 0 0 -1.5 3 0 0"),
                outTangents = mascotFloats("2 0 0 0 1.5 3 0 0 -3.5 0 0 0 1 -2"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFC845L, 1f),
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF8C5800L, 2.5f, 0.45f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("0 -9.5 0 -9.5 2.6 -6.9 2.6 3.9 0 6.5 0 6.5 -2.6 3.9 -2.6 -6.9"),
                inTangents = mascotFloats("-1.436 0 0 0 0 -1.436 0 0 1.436 0 0 0 0 1.436 0 0"),
                outTangents = mascotFloats("0 0 1.436 0 0 0 0 1.436 0 0 -1.436 0 0 0 0 -1.436"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF4D2E00L, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("3 12.2 0 15.2 -3 12.2 0 9.2"),
                inTangents = mascotFloats("0 -1.657 1.657 0 0 1.657 -1.657 0"),
                outTangents = mascotFloats("0 1.657 -1.657 0 0 -1.657 1.657 0"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF4D2E00L, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-31 -15 31 -15 46 0 46 0 31 15 -31 15 -46 0 -46 0"),
                inTangents = mascotFloats("-8.284 0 0 0 0 -8.284 0 0 8.284 0 0 0 0 8.284 0 0"),
                outTangents = mascotFloats("0 0 8.284 0 0 0 0 8.284 0 0 -8.284 0 0 0 0 -8.284"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF132920L, 1f),
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF4CE29BL, 3.5f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-28.5 -5.5 28.5 -5.5 34 0 34 0 28.5 5.5 -28.5 5.5 -34 0 -34 0"),
                inTangents = mascotFloats("-3.038 0 0 0 0 -3.038 0 0 3.038 0 0 0 0 3.038 0 0"),
                outTangents = mascotFloats("0 0 3.038 0 0 0 0 3.038 0 0 -3.038 0 0 0 0 -3.038"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF234B39L, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-10.5 -5.5 10.5 -5.5 16 0 16 0 10.5 5.5 -10.5 5.5 -16 0 -16 0"),
                inTangents = mascotFloats("-3.038 0 0 0 0 -3.038 0 0 3.038 0 0 0 0 3.038 0 0"),
                outTangents = mascotFloats("0 0 3.038 0 0 0 0 3.038 0 0 -3.038 0 0 0 0 -3.038"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF5CF2A7L, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats(
                    "21.872 -2.371 21.872 2.371 15.399 3.537 13.39 8.387 17.142 13.789 13.789 17.142 " +
                        "8.387 13.39 3.537 15.399 2.371 21.872 -2.371 21.872 -3.537 15.399 -8.387 13.39 " +
                        "-13.789 17.142 -17.142 13.789 -13.39 8.387 -15.399 3.537 -21.872 2.371 -21.872 " +
                        "-2.371 -15.399 -3.537 -13.39 -8.387 -17.142 -13.789 -13.789 -17.142 -8.387 -13.39 " +
                        "-3.537 -15.399 -2.371 -21.872 2.371 -21.872 3.537 -15.399 8.387 -13.39 13.789 " +
                        "-17.142 17.142 -13.789 13.39 -8.387 15.399 -3.537"
                ),
                inTangents = mascotFloats(
                    "0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 " +
                        "0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0"
                ),
                outTangents = mascotFloats(
                    "0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 " +
                        "0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF34D380L, 1f),
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF155A37L, 2f, 0.35f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("8 0 0 8 -8 0 0 -8"),
                inTangents = mascotFloats("0 -4.418 4.418 0 0 4.418 -4.418 0"),
                outTangents = mascotFloats("0 4.418 -4.418 0 0 -4.418 4.418 0"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF132920L, 1f),
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF5CF2A7L, 2f, 0.75f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats(
                    "15.34 -2.224 15.34 2.224 10.123 3.143 7.784 7.195 9.596 12.172 5.744 14.397 2.339 " +
                        "10.339 -2.339 10.339 -5.744 14.397 -9.596 12.172 -7.784 7.195 -10.123 3.143 -15.34 " +
                        "2.224 -15.34 -2.224 -10.123 -3.143 -7.784 -7.195 -9.596 -12.172 -5.744 -14.397 " +
                        "-2.339 -10.339 2.339 -10.339 5.744 -14.397 9.596 -12.172 7.784 -7.195 10.123 -3.143"
                ),
                inTangents = mascotFloats(
                    "0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 " +
                        "0 0 0 0 0 0"
                ),
                outTangents = mascotFloats(
                    "0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 " +
                        "0 0 0 0 0 0"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFD166L, 1f),
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF8C5800L, 1.8f, 0.35f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("5.2 0 0 5.2 -5.2 0 0 -5.2"),
                inTangents = mascotFloats("0 -2.872 2.872 0 0 2.872 -2.872 0"),
                outTangents = mascotFloats("0 2.872 -2.872 0 0 -2.872 2.872 0"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF132920L, 1f),
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFFFFF3B0L, 1.6f, 0.85f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-11 8 11 8"),
                inTangents = mascotFloats("0 0 -7.333 -10.667"),
                outTangents = mascotFloats("7.333 -10.667 0 0"),
                closed = false,
            ),
            paints = listOf(
                MascotPaint.SolidStroke(MascotColorRole.Eyes, 0xFFEAFBF2L, 6f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("22 0 0 22 -22 0 0 -22"),
                inTangents = mascotFloats("0 -12.15 12.15 0 0 12.15 -12.15 0"),
                outTangents = mascotFloats("0 12.15 -12.15 0 0 -12.15 12.15 0"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFF34D380L, 1f),
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF155A37L, 2.5f, 0.35f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-9.5 0.5 -2.8 7.5 10.2 -6.5"),
                inTangents = mascotFloats("0 0 0 0 0 0"),
                outTangents = mascotFloats("0 0 0 0 0 0"),
                closed = false,
            ),
            paints = listOf(
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFFFFFFFFL, 5.5f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-11 -6 11 -6"),
                inTangents = mascotFloats("0 0 -7.333 8"),
                outTangents = mascotFloats("7.333 8 0 0"),
                closed = false,
            ),
            paints = listOf(
                MascotPaint.SolidStroke(MascotColorRole.Eyes, 0xFFEAFBF2L, 5.5f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("21 0 0 21 -21 0 0 -21"),
                inTangents = mascotFloats("0 -11.598 11.598 0 0 11.598 -11.598 0"),
                outTangents = mascotFloats("0 11.598 -11.598 0 0 -11.598 11.598 0"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF6B6BL, 1f),
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF8A2020L, 2.5f, 0.35f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-8 -8 8 8"),
                inTangents = mascotFloats("0 0 0 0"),
                outTangents = mascotFloats("0 0 0 0"),
                closed = false,
            ),
            paints = listOf(
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFFFFFFFFL, 5.5f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("8 -8 -8 8"),
                inTangents = mascotFloats("0 0 0 0"),
                outTangents = mascotFloats("0 0 0 0"),
                closed = false,
            ),
            paints = listOf(
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFFFFFFFFL, 5.5f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-9 -20 9 -20 20 -9 20 9 9 20 -9 20 -20 9 -20 -9"),
                inTangents = mascotFloats("-6.075 0 0 0 0 -6.075 0 0 6.075 0 0 0 0 6.075 0 0"),
                outTangents = mascotFloats("0 0 6.075 0 0 0 0 6.075 0 0 -6.075 0 0 0 0 -6.075"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFF6B6BL, 1f),
                MascotPaint.SolidStroke(MascotColorRole.Fixed, 0xFF8A2020L, 2.5f, 0.35f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-5 -8.5 5 -8.5 8.5 -5 8.5 5 5 8.5 -5 8.5 -8.5 5 -8.5 -5"),
                inTangents = mascotFloats("-1.933 0 0 0 0 -1.933 0 0 1.933 0 0 0 0 1.933 0 0"),
                outTangents = mascotFloats("0 0 1.933 0 0 0 0 1.933 0 0 -1.933 0 0 0 0 -1.933"),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.Fixed, 0xFFFFFFFFL, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("-11 -10 11 -10 0 8"),
                inTangents = mascotFloats("0 0 0 -12 0 -8"),
                outTangents = mascotFloats("0 -12 0 8 0 0"),
                closed = false,
            ),
            paints = listOf(
                MascotPaint.SolidStroke(MascotColorRole.AccentFx, 0xFF3C9D74L, 8f, 1f),
            ),
        ),
        MascotShape(
            path = MascotPathData(
                vertices = mascotFloats("5 21 3.536 24.536 0 26 -3.536 24.536 -5 21 -3.536 17.464 0 16 3.536 17.464"),
                inTangents = mascotFloats(
                    "0 -1.326 0.938 -0.938 1.326 0 0.938 0.938 0 1.326 -0.938 0.938 -1.326 0 -0.938 " +
                        "-0.938"
                ),
                outTangents = mascotFloats(
                    "0 1.326 -0.938 0.938 -1.326 0 -0.938 -0.938 0 -1.326 0.938 -0.938 1.326 0 0.938 " +
                        "0.938"
                ),
                closed = true,
            ),
            paints = listOf(
                MascotPaint.SolidFill(MascotColorRole.AccentFx, 0xFF3C9D74L, 1f),
            ),
        ),
        MascotShape(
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
    )
}
