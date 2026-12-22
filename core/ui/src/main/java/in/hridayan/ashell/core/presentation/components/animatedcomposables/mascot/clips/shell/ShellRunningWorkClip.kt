package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotBone
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotLayer
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotTrack
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotFloats

internal val ShellRunningWorkClip: MascotSceneData by lazy {
    MascotSceneData(
        frameCount = 60,
        fps = 30f,
        stageWidth = 400f,
        stageHeight = 400f,
        tracks = listOf(
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats("200"),
                py = mascotFloats("331"),
                sx = mascotFloats(
                    "1 1.012 1.038 1.049 1.05 1.028 0.983 0.961 0.96 0.982 1.028 1.049 1.05 1.041 " +
                        "1.019 1.002 1.001 1"
                ),
                sy = mascotFloats(
                    "1 1.012 1.038 1.049 1.05 1.028 0.983 0.961 0.96 0.982 1.028 1.049 1.05 1.041 " +
                        "1.019 1.002 1.001 1"
                ),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats(
                    "143.982 145.076 147.311 148.401 148.451 146.326 142.228 140.344 140.259 " +
                        "142.077 145.852 147.721 147.808 147.073 145.446 144.167 144.029 143.982"
                ),
                py = mascotFloats(
                    "134.166 134.373 134.828 135.066 135.077 135.2 135.581 135.824 135.836 135.702 " +
                        "135.547 135.529 135.529 135.259 134.675 134.229 134.182 134.166"
                ),
                sx = mascotFloats(
                    "1 1.003 1.01 1.014 1.014 1.008 0.999 0.997 0.997 0.999 1.008 1.014 1.014 1.011 " +
                        "1.004 1 1 1"
                ),
                sy = mascotFloats(
                    "1 0.997 0.99 0.986 0.986 0.992 1.001 1.003 1.003 1.001 0.992 0.986 0.986 0.989 " +
                        "0.996 1 1 1"
                ),
                rot = mascotFloats(
                    "-32 -28.879 -22.718 -19.819 -19.687 -24.682 -34.882 -39.826 -40.052 -35.007 " +
                        "-25.057 -20.398 -20.187 -22.372 -27.352 -31.405 -31.849 -32"
                ),
                skew = mascotFloats(
                    "0 -0.494 -1.326 -1.636 -1.649 -1.144 0.264 1.064 1.101 0.264 -1.144 -1.63 " +
                        "-1.649 -1.412 -0.747 -0.101 -0.026 0"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats(
                    "256.018 256.476 257.365 257.777 257.796 256.76 254.605 253.535 253.486 254.448 " +
                        "256.3 257.152 257.19 256.979 256.488 256.079 256.033 256.018"
                ),
                py = mascotFloats(
                    "134.166 135.588 138.43 139.789 139.851 137.609 133.129 130.99 130.893 133.005 " +
                        "137.234 139.257 139.349 138.374 136.181 134.423 134.231 134.166"
                ),
                sx = mascotFloats(
                    "1 1.003 1.01 1.014 1.014 1.008 0.999 0.997 0.997 0.999 1.008 1.014 1.014 1.011 " +
                        "1.004 1 1 1"
                ),
                sy = mascotFloats(
                    "1 0.997 0.99 0.986 0.986 0.992 1.001 1.003 1.003 1.001 0.992 0.986 0.986 0.989 " +
                        "0.996 1 1 1"
                ),
                rot = mascotFloats(
                    "32 30.129 26.468 24.764 24.687 27.182 32.382 34.935 35.052 32.257 26.807 24.3 " +
                        "24.187 25.619 28.907 31.603 31.899 32"
                ),
                skew = mascotFloats(
                    "0 0.494 1.326 1.636 1.649 1.144 -0.264 -1.064 -1.101 -0.264 1.144 1.63 1.649 " +
                        "1.412 0.747 0.101 0.026 0"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats(
                    "114 111.471 106.412 103.993 103.882 104.924 107.008 108.004 108.05 107.008 " +
                        "104.924 103.928 103.882 105.787 110.067 113.499 113.873 114"
                ),
                py = mascotFloats(
                    "249 247.904 245.712 244.664 244.616 245.859 248.343 249.531 249.585 248.343 " +
                        "245.859 244.671 244.616 245.442 247.296 248.783 248.945 249"
                ),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats(
                    "0 5.5 16.5 21.76 22 19.5 14.5 12.109 12 14.5 19.5 21.891 22 17.858 8.552 1.089 " +
                        "0.276 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats(
                    "286 288.529 293.588 296.007 296.118 295.076 292.992 291.996 291.95 292.992 " +
                        "295.076 296.072 296.118 294.213 289.933 286.501 286.127 286"
                ),
                py = mascotFloats(
                    "249 247.904 245.712 244.664 244.616 245.859 248.343 249.531 249.585 248.343 " +
                        "245.859 244.671 244.616 245.442 247.296 248.783 248.945 249"
                ),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats(
                    "0 -5.5 -16.5 -21.76 -22 -19.5 -14.5 -12.109 -12 -14.5 -19.5 -21.891 -22 " +
                        "-17.858 -8.552 -1.089 -0.276 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats("200"),
                py = mascotFloats(
                    "267 268.007 270.022 270.986 271.03 269.331 265.934 264.309 264.235 265.934 " +
                        "269.331 270.956 271.03 270.271 268.567 267.2 267.051 267"
                ),
                sx = mascotFloats(
                    "1 1.008 1.022 1.03 1.03 1.019 0.996 0.985 0.985 0.996 1.019 1.03 1.03 1.024 " +
                        "1.012 1.001 1 1"
                ),
                sy = mascotFloats(
                    "1 0.993 0.978 0.97 0.97 0.981 1.004 1.015 1.015 1.004 0.981 0.97 0.97 0.976 " +
                        "0.988 0.999 1 1"
                ),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 59"),
                px = mascotFloats("164"),
                py = mascotFloats("236"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats(
                    "200 200.427 201.282 201.691 201.71 200.842 199.106 198.276 198.238 199.02 " +
                        "200.585 201.334 201.368 201.111 200.532 200.068 200.017 200"
                ),
                py = mascotFloats(
                    "166 166.959 168.878 169.795 169.837 168.538 165.938 164.695 164.638 165.935 " +
                        "168.528 169.767 169.824 169.104 167.486 166.189 166.048 166"
                ),
                sx = mascotFloats(
                    "1 1.005 1.015 1.02 1.02 1.012 0.998 0.99 0.99 0.998 1.012 1.02 1.02 1.016 " +
                        "1.008 1.001 1 1"
                ),
                sy = mascotFloats(
                    "1 0.995 0.985 0.98 0.98 0.988 1.003 1.01 1.01 1.003 0.988 0.98 0.98 0.984 " +
                        "0.992 0.999 1 1"
                ),
                rot = mascotFloats(
                    "0 0.625 1.875 2.473 2.5 1.25 -1.25 -2.445 -2.5 -1.375 0.875 1.951 2 1.623 " +
                        "0.777 0.099 0.025 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats(
                    "170 170.945 172.894 173.853 173.897 171.842 167.845 165.991 165.907 167.038 " +
                        "169.332 170.445 170.496 170.399 170.187 170.023 170.006 170"
                ),
                py = mascotFloats(
                    "174.5 174.723 175.217 175.477 175.49 174.819 173.639 173.148 173.127 174.098 " +
                        "176.075 177.037 177.081 176.599 175.509 174.629 174.533 174.5"
                ),
                sx = mascotFloats(
                    "1 1.005 1.015 1.02 1.02 1.012 0.998 0.99 0.99 0.998 1.012 1.02 1.02 1.016 " +
                        "1.008 1.001 1 1"
                ),
                sy = mascotFloats(
                    "1 0.995 0.985 0.98 0.98 0.988 1.003 1.01 1.01 1.003 0.988 0.98 0.98 0.984 " +
                        "0.992 0.999 1 1"
                ),
                rot = mascotFloats(
                    "0 0.625 1.875 2.473 2.5 1.25 -1.25 -2.445 -2.5 -1.375 0.875 1.951 2 1.623 " +
                        "0.777 0.099 0.025 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 59"),
                px = mascotFloats("164"),
                py = mascotFloats("136"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats(
                    "230 231.241 233.761 234.983 235.039 232.577 227.681 225.357 225.251 226.87 " +
                        "230.075 231.59 231.659 231.348 230.648 230.083 230.021 230"
                ),
                py = mascotFloats(
                    "174.5 175.38 177.209 178.117 178.159 176.144 172.334 170.613 170.536 172.662 " +
                        "177.002 179.119 179.217 178.326 176.33 174.733 174.559 174.5"
                ),
                sx = mascotFloats(
                    "1 1.005 1.015 1.02 1.02 1.012 0.998 0.99 0.99 0.998 1.012 1.02 1.02 1.016 " +
                        "1.008 1.001 1 1"
                ),
                sy = mascotFloats(
                    "1 0.995 0.985 0.98 0.98 0.988 1.003 1.01 1.01 1.003 0.988 0.98 0.98 0.984 " +
                        "0.992 0.999 1 1"
                ),
                rot = mascotFloats(
                    "0 0.625 1.875 2.473 2.5 1.25 -1.25 -2.445 -2.5 -1.375 0.875 1.951 2 1.623 " +
                        "0.777 0.099 0.025 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 10 20 29 30 39 48 57 58 59"),
                px = mascotFloats("200"),
                py = mascotFloats("267 266.7 266.1 265.803 265.8 266.063 266.622 266.986 266.996 267"),
                sx = mascotFloats("1.14 1.146 1.158 1.164 1.164 1.159 1.148 1.14 1.14 1.14"),
                sy = mascotFloats("1.14 1.146 1.158 1.164 1.164 1.159 1.148 1.14 1.14 1.14"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 10 20 29 30 39 48 57 58 59"),
                px = mascotFloats("178.4 189.2 210.8 221.482 221.6 212.122 192.005 178.905 178.527 178.4"),
                py = mascotFloats("267"),
                sx = mascotFloats("1.08"),
                sy = mascotFloats("1.2"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats("185.92"),
                py = mascotFloats(
                    "85.28 84.66 83.42 82.827 82.8 83.42 84.66 85.253 85.28 84.66 83.42 82.827 82.8 " +
                        "83.267 84.316 85.157 85.249 85.28"
                ),
                sx = mascotFloats(
                    "1.19 1.203 1.228 1.239 1.24 1.228 1.203 1.191 1.19 1.203 1.228 1.239 1.24 " +
                        "1.231 1.21 1.193 1.191 1.19"
                ),
                sy = mascotFloats(
                    "1.19 1.203 1.228 1.239 1.24 1.228 1.203 1.191 1.19 1.203 1.228 1.239 1.24 " +
                        "1.231 1.21 1.193 1.191 1.19"
                ),
                rot = mascotFloats(
                    "0 16.875 50.625 66.762 67.5 84.375 118.125 134.262 135 61.875 -84.375 -154.304 " +
                        "-157.5 -144.793 -116.24 -93.342 -90.846 -90"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 5 10 14 15 20 25 29 30 35 40 44 45 49 53 57 58 59"),
                px = mascotFloats("228.08"),
                py = mascotFloats(
                    "92.72 92.1 90.86 90.267 90.24 90.86 92.1 92.693 92.72 92.1 90.86 90.267 90.24 " +
                        "90.707 91.756 92.597 92.689 92.72"
                ),
                sx = mascotFloats(
                    "1.141 1.15 1.169 1.178 1.178 1.169 1.15 1.141 1.141 1.15 1.169 1.178 1.178 " +
                        "1.171 1.155 1.143 1.141 1.141"
                ),
                sy = mascotFloats(
                    "1.141 1.15 1.169 1.178 1.178 1.169 1.15 1.141 1.141 1.15 1.169 1.178 1.178 " +
                        "1.171 1.155 1.143 1.141 1.141"
                ),
                rot = mascotFloats(
                    "0 -22.5 -67.5 -89.017 -90 -112.5 -157.5 -179.017 -180 -112.5 22.5 87.05 90 " +
                        "73.057 34.987 4.456 1.128 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
        ),
        layers = listOf(
            MascotLayer(0, 0, MascotBone.Shadow, null, 0f, 60f),
            MascotLayer(1, 0, MascotBone.Shadow, null, 0f, 60f),
            MascotLayer(2, 1, MascotBone.AntennaL, null, 0f, 60f),
            MascotLayer(3, 1, MascotBone.AntennaL, null, 0f, 60f),
            MascotLayer(2, 2, MascotBone.AntennaR, null, 0f, 60f),
            MascotLayer(3, 2, MascotBone.AntennaR, null, 0f, 60f),
            MascotLayer(23, 3, MascotBone.ArmL, null, 0f, 60f),
            MascotLayer(24, 3, MascotBone.ArmL, null, 0f, 60f),
            MascotLayer(23, 4, MascotBone.ArmR, null, 0f, 60f),
            MascotLayer(24, 4, MascotBone.ArmR, null, 0f, 60f),
            MascotLayer(4, 5, MascotBone.Body, null, 0f, 60f),
            MascotLayer(5, 5, MascotBone.Body, null, 0f, 60f),
            MascotLayer(6, 5, MascotBone.Body, null, 0f, 60f),
            MascotLayer(7, 5, MascotBone.Body, null, 0f, 60f),
            MascotLayer(8, 6, MascotBone.BodyKeylight, MascotBone.Body, 0f, 60f),
            MascotLayer(9, 7, MascotBone.Head, null, 0f, 60f),
            MascotLayer(10, 7, MascotBone.Head, null, 0f, 60f),
            MascotLayer(11, 7, MascotBone.Head, null, 0f, 60f),
            MascotLayer(12, 8, MascotBone.EyeL, null, 0f, 60f),
            MascotLayer(13, 8, MascotBone.EyeL, null, 0f, 60f),
            MascotLayer(14, 8, MascotBone.EyeL, null, 0f, 60f),
            MascotLayer(15, 9, MascotBone.HeadKeylight, MascotBone.Head, 0f, 60f),
            MascotLayer(12, 10, MascotBone.EyeR, null, 0f, 60f),
            MascotLayer(13, 10, MascotBone.EyeR, null, 0f, 60f),
            MascotLayer(14, 10, MascotBone.EyeR, null, 0f, 60f),
            MascotLayer(35, 11, MascotBone.Fx, null, 0f, 60f),
            MascotLayer(36, 11, MascotBone.Fx, null, 0f, 60f),
            MascotLayer(37, 12, MascotBone.Fx, null, 0f, 60f),
            MascotLayer(38, 13, MascotBone.Fx, null, 0f, 60f),
            MascotLayer(39, 13, MascotBone.Fx, null, 0f, 60f),
            MascotLayer(40, 14, MascotBone.Fx, null, 0f, 60f),
            MascotLayer(41, 14, MascotBone.Fx, null, 0f, 60f),
        ),
    )
}
