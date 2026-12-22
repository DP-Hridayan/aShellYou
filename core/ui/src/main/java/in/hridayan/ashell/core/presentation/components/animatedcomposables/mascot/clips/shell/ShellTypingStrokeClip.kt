package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotBone
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotLayer
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotTrack
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotFloats

internal val ShellTypingStrokeClip: MascotSceneData by lazy {
    MascotSceneData(
        frameCount = 24,
        fps = 30f,
        stageWidth = 400f,
        stageHeight = 400f,
        tracks = listOf(
            MascotTrack(
                times = mascotFloats("0 4 8 11 12 15 18 21 22 23"),
                px = mascotFloats("200"),
                py = mascotFloats("331"),
                sx = mascotFloats("1.02 1.026 1.039 1.045 1.045 1.041 1.031 1.022 1.021 1.02"),
                sy = mascotFloats("1.02 1.026 1.039 1.045 1.045 1.041 1.031 1.022 1.021 1.02"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 6 8 10 11 12 13 14 16 17 18 20 22 23"),
                px = mascotFloats(
                    "143.422 142.371 139.778 139.01 138.754 140.545 145.33 147.125 147.984 147.923 " +
                        "146.976 143.387 142.18 141.594 142.009 143.204 143.422"
                ),
                py = mascotFloats(
                    "137.385 138.707 142.051 143.066 143.405 141.274 135.957 134.211 133.487 " +
                        "133.745 134.966 139.386 140.82 141.407 140.134 137.79 137.385"
                ),
                sx = mascotFloats(
                    "1.004 1.005 1.005 1.005 1.005 1.005 1.002 1.001 1 1.001 1.003 1.009 1.011 " +
                        "1.011 1.008 1.005 1.004"
                ),
                sy = mascotFloats(
                    "0.995 0.995 0.994 0.995 0.995 0.995 0.998 0.999 1 0.999 0.997 0.99 0.989 0.989 " +
                        "0.992 0.995 0.995"
                ),
                rot = mascotFloats(
                    "-31.487 -33.182 -37.407 -38.672 -39.094 -36.874 -30.549 -27.365 -25.3 -24.347 " +
                        "-24.489 -26.904 -28.201 -29.329 -30.856 -31.431 -31.487"
                ),
                skew = mascotFloats(
                    "-1.03 -1.286 -1.951 -2.155 -2.224 -1.705 -0.458 -0.109 0 -0.101 -0.401 -1.431 " +
                        "-1.773 -1.921 -1.658 -1.125 -1.03"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 6 8 10 11 12 13 14 16 17 18 20 22 23"),
                px = mascotFloats(
                    "256.578 256.427 256.061 255.953 255.918 256.492 257.738 257.801 257.579 " +
                        "257.091 256.355 254.36 253.91 253.952 255.083 256.371 256.578"
                ),
                py = mascotFloats(
                    "137.385 137.734 138.578 138.823 138.904 138.8 138.355 137.99 137.697 137.515 " +
                        "137.47 137.621 137.743 137.876 137.808 137.451 137.385"
                ),
                sx = mascotFloats(
                    "1.004 1.005 1.005 1.005 1.005 1.005 1.002 1.001 1 1.001 1.003 1.009 1.011 " +
                        "1.011 1.008 1.005 1.004"
                ),
                sy = mascotFloats(
                    "0.995 0.995 0.994 0.995 0.995 0.995 0.998 0.999 1 0.999 0.997 0.99 0.989 0.989 " +
                        "0.992 0.995 0.995"
                ),
                rot = mascotFloats(
                    "31.487 32.205 33.985 34.517 34.694 34.429 32.994 31.276 29.7 28.302 27.111 " +
                        "25.082 25.045 25.729 28.499 31.088 31.487"
                ),
                skew = mascotFloats(
                    "1.03 1.286 1.951 2.155 2.224 1.705 0.458 0.109 0 0.101 0.401 1.431 1.773 1.921 " +
                        "1.658 1.125 1.03"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 6 8 10 11 12 14 16 17 18 20 22 23"),
                px = mascotFloats("200"),
                py = mascotFloats(
                    "268.765 269.246 270.447 270.808 270.928 270.223 268.46 267.931 267.755 268.46 " +
                        "270.223 270.752 270.928 270.181 268.972 268.765"
                ),
                sx = mascotFloats(
                    "1.015 1.018 1.025 1.027 1.028 1.023 1.01 1.006 1.005 1.01 1.023 1.027 1.028 " +
                        "1.024 1.016 1.015"
                ),
                sy = mascotFloats(
                    "0.985 0.982 0.975 0.973 0.972 0.977 0.99 0.994 0.995 0.99 0.977 0.973 0.972 " +
                        "0.976 0.984 0.985"
                ),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 23"),
                px = mascotFloats("164"),
                py = mascotFloats("236"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 6 8 10 11 12 14 16 17 18 20 22 23"),
                px = mascotFloats(
                    "200 199.666 198.83 198.579 198.495 199.171 200.86 201.367 201.536 200.921 " +
                        "199.384 198.922 198.769 199.194 199.882 200"
                ),
                py = mascotFloats(
                    "168.9 169.44 170.789 171.194 171.329 170.596 168.763 168.213 168.029 168.761 " +
                        "170.588 171.137 171.319 170.483 169.131 168.9"
                ),
                sx = mascotFloats(
                    "1.01 1.012 1.018 1.019 1.02 1.016 1.004 1.001 1 1.004 1.016 1.019 1.02 1.017 " +
                        "1.011 1.01"
                ),
                sy = mascotFloats(
                    "0.99 0.988 0.982 0.981 0.98 0.984 0.996 0.999 1 0.996 0.984 0.981 0.98 0.983 " +
                        "0.989 0.99"
                ),
                rot = mascotFloats(
                    "0 -0.489 -1.711 -2.078 -2.2 -1.222 1.222 1.956 2.2 1.311 -0.911 -1.578 -1.8 " +
                        "-1.178 -0.172 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 3 4 5 6 8 9 10 11 12 13 14 16 17 18 19 20 22 23"),
                px = mascotFloats(
                    "166.67 166.932 167.212 167.675 168.389 169.258 171.396 172.597 173.523 173.921 " +
                        "173.866 173.387 172.528 170.138 169.281 168.799 168.695 168.917 169.585 169.7"
                ),
                py = mascotFloats(
                    "179.295 180.091 181.074 182.038 182.592 182.75 181.527 180.074 178.635 177.77 " +
                        "177.474 177.74 178.567 181.391 182.259 182.556 182.251 181.435 179.607 179.295"
                ),
                sx = mascotFloats(
                    "1.01 1.012 1.015 1.018 1.019 1.02 1.016 1.01 1.004 1.001 1 1.001 1.004 1.016 " +
                        "1.019 1.02 1.019 1.017 1.011 1.01"
                ),
                sy = mascotFloats(
                    "0.99 0.988 0.985 0.982 0.981 0.98 0.984 0.99 0.996 0.999 1 0.999 0.996 0.984 " +
                        "0.981 0.98 0.981 0.983 0.989 0.99"
                ),
                rot = mascotFloats(
                    "0 -0.489 -1.1 -1.711 -2.078 -2.2 -1.222 0 1.222 1.956 2.2 1.978 1.311 -0.911 " +
                        "-1.578 -1.8 -1.628 -1.178 -0.172 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 23"),
                px = mascotFloats("164"),
                py = mascotFloats("136"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 3 4 5 6 8 9 10 11 12 13 14 16 17 18 19 20 22 23"),
                px = mascotFloats(
                    "227.27 227.663 228.101 228.714 229.515 230.413 232.315 233.197 233.776 233.953 " +
                        "233.822 233.418 232.779 231.063 230.391 229.969 229.813 229.896 230.242 230.3"
                ),
                py = mascotFloats(
                    "179.295 179.573 179.905 180.214 180.374 180.4 180.228 180.074 179.921 179.82 " +
                        "179.778 179.813 179.946 180.422 180.575 180.634 180.513 180.181 179.425 " +
                        "179.295"
                ),
                sx = mascotFloats(
                    "1.01 1.012 1.015 1.018 1.019 1.02 1.016 1.01 1.004 1.001 1 1.001 1.004 1.016 " +
                        "1.019 1.02 1.019 1.017 1.011 1.01"
                ),
                sy = mascotFloats(
                    "0.99 0.988 0.985 0.982 0.981 0.98 0.984 0.99 0.996 0.999 1 0.999 0.996 0.984 " +
                        "0.981 0.98 0.981 0.983 0.989 0.99"
                ),
                rot = mascotFloats(
                    "0 -0.489 -1.1 -1.711 -2.078 -2.2 -1.222 0 1.222 1.956 2.2 1.978 1.311 -0.911 " +
                        "-1.578 -1.8 -1.628 -1.178 -0.172 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 4 8 11 12 15 18 21 22 23"),
                px = mascotFloats("200"),
                py = mascotFloats("272 272.45 273.35 273.769 273.8 273.489 272.772 272.143 272.036 272"),
                sx = mascotFloats("1.032 1.036 1.045 1.05 1.05 1.047 1.04 1.033 1.032 1.032"),
                sy = mascotFloats("1.032 1.036 1.045 1.05 1.05 1.047 1.04 1.033 1.032 1.032"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 6 11 12 17 18 22 23"),
                px = mascotFloats("224"),
                py = mascotFloats("272"),
                sx = mascotFloats("1.032"),
                sy = mascotFloats("1.032"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1 1 0 0 1 1 0 0 1"),
            ),
            MascotTrack(
                times = mascotFloats("0 8 9 10 11 12 13 14 16 18 20 21 22 23"),
                px = mascotFloats(
                    "286 286 286 294.47 298.348 299.192 298.557 298 301.062 303.25 304.562 304.891 " +
                        "305 305"
                ),
                py = mascotFloats("244 244 244 229.884 223.419 222.013 223.071 224 217 212 209 208.25 208 208"),
                sx = mascotFloats(
                    "0.192 0.192 0.192 0.779 1.048 1.107 1.063 1.024 0.699 0.467 0.328 0.293 0.282 " +
                        "0.192"
                ),
                sy = mascotFloats(
                    "0.192 0.192 0.192 0.779 1.048 1.107 1.063 1.024 0.699 0.467 0.328 0.293 0.282 " +
                        "0.192"
                ),
                rot = mascotFloats("0 0 0 -14.116 -20.581 -21.987 -20.929 -20 -28.75 -35 -38.75 -39.688 -40 -40"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("0 0 0 0.706 1.029 1.099 1.046 1 0.562 0.25 0.062 0.016 0 0"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 3 4 5 6 7 8 10 12 14 15 16 22 23"),
                px = mascotFloats(
                    "114 114 114 105.53 101.652 100.808 101.443 102 98.938 96.75 95.438 95.109 95 " +
                        "95 95"
                ),
                py = mascotFloats("244 244 244 229.884 223.419 222.013 223.071 224 217 212 209 208.25 208 208 208"),
                sx = mascotFloats(
                    "0.192 0.192 0.192 0.779 1.048 1.107 1.063 1.024 0.699 0.467 0.328 0.293 0.282 " +
                        "0.282 0.192"
                ),
                sy = mascotFloats(
                    "0.192 0.192 0.192 0.779 1.048 1.107 1.063 1.024 0.699 0.467 0.328 0.293 0.282 " +
                        "0.282 0.192"
                ),
                rot = mascotFloats("0 0 0 14.116 20.581 21.987 20.929 20 29.625 36.5 40.625 41.656 42 42 42"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("0 0 0 0.706 1.029 1.099 1.046 1 0.562 0.25 0.062 0.016 0 0 0"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 11 13 15 16 17 19 21 22 23"),
                px = mascotFloats(
                    "133.728 134.742 136.644 136.898 135.767 132.94 132.092 131.809 132.818 135.339 " +
                        "136.096 136.348 135.693 134.383 133.904 133.728"
                ),
                py = mascotFloats(
                    "250.357 252.023 255.147 255.564 253.603 248.699 247.228 246.738 248.56 253.113 " +
                        "254.479 254.935 253.79 251.502 250.664 250.357"
                ),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats(
                    "-24 -27.52 -34.12 -35 -31.889 -24.111 -21.778 -21 -23.667 -30.333 -32.333 -33 " +
                        "-30.75 -26.25 -24.603 -24"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 11 13 15 16 17 19 21 22 23"),
                px = mascotFloats(
                    "266.272 266.886 268.037 268.191 267.06 264.233 263.385 263.102 264.233 267.06 " +
                        "267.908 268.191 267.711 266.752 266.401 266.272"
                ),
                py = mascotFloats(
                    "250.357 249.199 247.028 246.738 248.699 253.603 255.074 255.564 253.603 " +
                        "248.699 247.228 246.738 247.643 249.453 250.115 250.357"
                ),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats(
                    "24 23.04 21.24 21 24.111 31.889 34.222 35 31.889 24.111 21.778 21 21.75 23.25 " +
                        "23.799 24"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
        ),
        layers = listOf(
            MascotLayer(0, 0, MascotBone.Shadow, null, 0f, 24f),
            MascotLayer(1, 0, MascotBone.Shadow, null, 0f, 24f),
            MascotLayer(2, 1, MascotBone.AntennaL, null, 0f, 24f),
            MascotLayer(3, 1, MascotBone.AntennaL, null, 0f, 24f),
            MascotLayer(2, 2, MascotBone.AntennaR, null, 0f, 24f),
            MascotLayer(3, 2, MascotBone.AntennaR, null, 0f, 24f),
            MascotLayer(4, 3, MascotBone.Body, null, 0f, 24f),
            MascotLayer(5, 3, MascotBone.Body, null, 0f, 24f),
            MascotLayer(6, 3, MascotBone.Body, null, 0f, 24f),
            MascotLayer(7, 3, MascotBone.Body, null, 0f, 24f),
            MascotLayer(8, 4, MascotBone.BodyKeylight, MascotBone.Body, 0f, 24f),
            MascotLayer(9, 5, MascotBone.Head, null, 0f, 24f),
            MascotLayer(10, 5, MascotBone.Head, null, 0f, 24f),
            MascotLayer(11, 5, MascotBone.Head, null, 0f, 24f),
            MascotLayer(12, 6, MascotBone.EyeL, null, 0f, 24f),
            MascotLayer(13, 6, MascotBone.EyeL, null, 0f, 24f),
            MascotLayer(14, 6, MascotBone.EyeL, null, 0f, 24f),
            MascotLayer(15, 7, MascotBone.HeadKeylight, MascotBone.Head, 0f, 24f),
            MascotLayer(12, 8, MascotBone.EyeR, null, 0f, 24f),
            MascotLayer(13, 8, MascotBone.EyeR, null, 0f, 24f),
            MascotLayer(14, 8, MascotBone.EyeR, null, 0f, 24f),
            MascotLayer(16, 9, MascotBone.Terminal, null, 0f, 24f),
            MascotLayer(17, 9, MascotBone.Terminal, null, 0f, 24f),
            MascotLayer(18, 9, MascotBone.Terminal, null, 0f, 24f),
            MascotLayer(19, 9, MascotBone.Terminal, null, 0f, 24f),
            MascotLayer(20, 9, MascotBone.Terminal, null, 0f, 24f),
            MascotLayer(21, 9, MascotBone.Terminal, null, 0f, 24f),
            MascotLayer(22, 10, MascotBone.TerminalCursor, null, 0f, 24f),
            MascotLayer(25, 11, MascotBone.Fx, null, 0f, 24f),
            MascotLayer(26, 12, MascotBone.Fx, null, 0f, 24f),
            MascotLayer(23, 13, MascotBone.ArmL, null, 0f, 24f),
            MascotLayer(24, 13, MascotBone.ArmL, null, 0f, 24f),
            MascotLayer(23, 14, MascotBone.ArmR, null, 0f, 24f),
            MascotLayer(24, 14, MascotBone.ArmR, null, 0f, 24f),
        ),
    )
}
