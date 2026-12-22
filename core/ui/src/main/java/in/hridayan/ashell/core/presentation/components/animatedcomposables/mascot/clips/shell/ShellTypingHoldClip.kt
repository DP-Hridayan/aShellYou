package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotBone
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotLayer
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotTrack
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotFloats

internal val ShellTypingHoldClip: MascotSceneData by lazy {
    MascotSceneData(
        frameCount = 48,
        fps = 30f,
        stageWidth = 400f,
        stageHeight = 400f,
        tracks = listOf(
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 31 38 45 46 47"),
                px = mascotFloats("200"),
                py = mascotFloats("331"),
                sx = mascotFloats("1.02 1.025 1.035 1.04 1.04 1.036 1.027 1.02 1.02 1.02"),
                sy = mascotFloats("1.02 1.025 1.035 1.04 1.04 1.036 1.027 1.02 1.02 1.02"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 31 38 45 46 47"),
                px = mascotFloats(
                    "143.422 144.007 145.189 145.777 145.787 145.281 144.201 143.465 143.433 " +
                        "143.422"
                ),
                py = mascotFloats(
                    "137.385 137.552 137.899 138.074 138.077 137.926 137.608 137.397 137.388 " +
                        "137.385"
                ),
                sx = mascotFloats("1.004 1.006 1.009 1.011 1.011 1.01 1.006 1.005 1.004 1.004"),
                sy = mascotFloats("0.995 0.994 0.99 0.988 0.988 0.99 0.993 0.995 0.995 0.995"),
                rot = mascotFloats(
                    "-31.487 -29.996 -27.033 -25.586 -25.561 -26.806 -29.505 -31.377 -31.459 " +
                        "-31.487"
                ),
                skew = mascotFloats("-1.03 -1.265 -1.701 -1.897 -1.9 -1.732 -1.34 -1.048 -1.034 -1.03"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 31 38 45 46 47"),
                px = mascotFloats("256.578 256.92 257.595 257.923 257.929 257.646 257.032 256.603 256.584 256.578"),
                py = mascotFloats(
                    "137.385 138.291 140.106 140.998 141.014 140.245 138.591 137.452 137.401 " +
                        "137.385"
                ),
                sx = mascotFloats("1.004 1.006 1.009 1.011 1.011 1.01 1.006 1.005 1.004 1.004"),
                sy = mascotFloats("0.995 0.994 0.99 0.988 0.988 0.99 0.993 0.995 0.995 0.995"),
                rot = mascotFloats("31.487 30.746 29.283 28.573 28.561 29.171 30.503 31.432 31.473 31.487"),
                skew = mascotFloats("1.03 1.265 1.701 1.897 1.9 1.732 1.34 1.048 1.034 1.03"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 31 38 45 46 47"),
                px = mascotFloats("200"),
                py = mascotFloats("268.765 269.267 270.272 270.766 270.775 270.35 269.433 268.802 268.774 268.765"),
                sx = mascotFloats("1.015 1.017 1.022 1.025 1.025 1.023 1.018 1.015 1.015 1.015"),
                sy = mascotFloats("0.985 0.983 0.978 0.975 0.975 0.977 0.982 0.985 0.985 0.985"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 47"),
                px = mascotFloats("164"),
                py = mascotFloats("236"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 31 38 45 46 47"),
                px = mascotFloats("200 200.257 200.77 201.022 201.026 200.809 200.341 200.019 200.005 200"),
                py = mascotFloats("168.9 169.503 170.71 171.303 171.313 170.803 169.703 168.945 168.911 168.9"),
                sx = mascotFloats("1.01 1.012 1.018 1.02 1.02 1.018 1.013 1.01 1.01 1.01"),
                sy = mascotFloats("0.99 0.988 0.982 0.98 0.98 0.982 0.987 0.99 0.99 0.99"),
                rot = mascotFloats("0 0.375 1.125 1.494 1.5 1.183 0.499 0.028 0.007 0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 27 28 29 30 31 32 33 38 45 46 47"),
                px = mascotFloats(
                    "169.7 169.814 170.048 170.165 170.167 170.147 170.132 170.114 170.091 170.066 " +
                        "170.038 170.009 169.852 169.708 169.702 169.7"
                ),
                py = mascotFloats(
                    "179.295 179.673 180.425 180.793 180.799 180.737 180.69 180.631 180.562 180.482 " +
                        "180.395 180.301 179.798 179.323 179.302 179.295"
                ),
                sx = mascotFloats(
                    "1.01 1.012 1.018 1.02 1.02 1.02 1.07 1.057 1.018 1.018 1.017 1.017 1.013 1.01 " +
                        "1.01 1.01"
                ),
                sy = mascotFloats(
                    "0.99 0.988 0.982 0.98 0.98 0.98 0.137 0.348 0.982 0.982 0.983 0.983 0.987 0.99 " +
                        "0.99 0.99"
                ),
                rot = mascotFloats(
                    "0 0.375 1.125 1.494 1.5 1.438 1.391 1.332 1.262 1.183 1.095 1.001 0.499 0.028 " +
                        "0.007 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 47"),
                px = mascotFloats("164"),
                py = mascotFloats("136"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 27 28 29 30 31 32 33 38 45 46 47"),
                px = mascotFloats(
                    "230.3 230.563 231.086 231.342 231.346 231.303 231.271 231.23 231.181 231.126 " +
                        "231.065 231 230.65 230.32 230.305 230.3"
                ),
                py = mascotFloats(
                    "179.295 180.071 181.624 182.388 182.401 182.272 182.175 182.052 181.907 " +
                        "181.743 181.562 181.367 180.327 179.353 179.309 179.295"
                ),
                sx = mascotFloats(
                    "1.01 1.012 1.018 1.02 1.02 1.02 1.07 1.057 1.018 1.018 1.017 1.017 1.013 1.01 " +
                        "1.01 1.01"
                ),
                sy = mascotFloats(
                    "0.99 0.988 0.982 0.98 0.98 0.98 0.137 0.348 0.982 0.982 0.983 0.983 0.987 0.99 " +
                        "0.99 0.99"
                ),
                rot = mascotFloats(
                    "0 0.375 1.125 1.494 1.5 1.438 1.391 1.332 1.262 1.183 1.095 1.001 0.499 0.028 " +
                        "0.007 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 31 38 45 46 47"),
                px = mascotFloats("200"),
                py = mascotFloats("272 272.45 273.35 273.792 273.8 273.419 272.599 272.033 272.008 272"),
                sx = mascotFloats("1.032"),
                sy = mascotFloats("1.032"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 17 18 31 32 46 47"),
                px = mascotFloats("224"),
                py = mascotFloats("272"),
                sx = mascotFloats("1.032"),
                sy = mascotFloats("1.032"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1 1 0 0 1 1 1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 31 38 45 46 47"),
                px = mascotFloats("133.728 133.575 133.27 133.12 133.118 133.247 133.525 133.717 133.725 133.728"),
                py = mascotFloats("250.357 250.797 251.677 252.109 252.116 251.744 250.942 250.39 250.366 250.357"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("-24 -23.5 -22.5 -22.009 -22 -22.423 -23.335 -23.963 -23.991 -24"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 16 23 24 31 38 45 46 47"),
                px = mascotFloats("266.272 266.425 266.73 266.88 266.882 266.753 266.475 266.283 266.275 266.272"),
                py = mascotFloats("250.357 250.797 251.677 252.109 252.116 251.744 250.942 250.39 250.366 250.357"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("24 23.5 22.5 22.009 22 22.423 23.335 23.963 23.991 24"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
        ),
        layers = listOf(
            MascotLayer(0, 0, MascotBone.Shadow, null, 0f, 48f),
            MascotLayer(1, 0, MascotBone.Shadow, null, 0f, 48f),
            MascotLayer(2, 1, MascotBone.AntennaL, null, 0f, 48f),
            MascotLayer(3, 1, MascotBone.AntennaL, null, 0f, 48f),
            MascotLayer(2, 2, MascotBone.AntennaR, null, 0f, 48f),
            MascotLayer(3, 2, MascotBone.AntennaR, null, 0f, 48f),
            MascotLayer(4, 3, MascotBone.Body, null, 0f, 48f),
            MascotLayer(5, 3, MascotBone.Body, null, 0f, 48f),
            MascotLayer(6, 3, MascotBone.Body, null, 0f, 48f),
            MascotLayer(7, 3, MascotBone.Body, null, 0f, 48f),
            MascotLayer(8, 4, MascotBone.BodyKeylight, MascotBone.Body, 0f, 48f),
            MascotLayer(9, 5, MascotBone.Head, null, 0f, 48f),
            MascotLayer(10, 5, MascotBone.Head, null, 0f, 48f),
            MascotLayer(11, 5, MascotBone.Head, null, 0f, 48f),
            MascotLayer(12, 6, MascotBone.EyeL, null, 0f, 48f),
            MascotLayer(13, 6, MascotBone.EyeL, null, 0f, 48f),
            MascotLayer(14, 6, MascotBone.EyeL, null, 0f, 48f),
            MascotLayer(15, 7, MascotBone.HeadKeylight, MascotBone.Head, 0f, 48f),
            MascotLayer(12, 8, MascotBone.EyeR, null, 0f, 48f),
            MascotLayer(13, 8, MascotBone.EyeR, null, 0f, 48f),
            MascotLayer(14, 8, MascotBone.EyeR, null, 0f, 48f),
            MascotLayer(16, 9, MascotBone.Terminal, null, 0f, 48f),
            MascotLayer(17, 9, MascotBone.Terminal, null, 0f, 48f),
            MascotLayer(18, 9, MascotBone.Terminal, null, 0f, 48f),
            MascotLayer(19, 9, MascotBone.Terminal, null, 0f, 48f),
            MascotLayer(20, 9, MascotBone.Terminal, null, 0f, 48f),
            MascotLayer(21, 9, MascotBone.Terminal, null, 0f, 48f),
            MascotLayer(22, 10, MascotBone.TerminalCursor, null, 0f, 48f),
            MascotLayer(23, 11, MascotBone.ArmL, null, 0f, 48f),
            MascotLayer(24, 11, MascotBone.ArmL, null, 0f, 48f),
            MascotLayer(23, 12, MascotBone.ArmR, null, 0f, 48f),
            MascotLayer(24, 12, MascotBone.ArmR, null, 0f, 48f),
        ),
    )
}
