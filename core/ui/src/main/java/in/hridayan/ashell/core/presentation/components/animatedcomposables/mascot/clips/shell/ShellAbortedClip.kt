package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotBone
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotLayer
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotTrack
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotFloats

internal val ShellAbortedClip: MascotSceneData by lazy {
    MascotSceneData(
        frameCount = 54,
        fps = 30f,
        stageWidth = 400f,
        stageHeight = 400f,
        tracks = listOf(
            MascotTrack(
                times = mascotFloats("0 2 4 5 6 21 36 51 52 53"),
                px = mascotFloats("200 199.556 198.222 197.222 196 196.924 198.842 199.982 199.996 200"),
                py = mascotFloats("331"),
                sx = mascotFloats("1 1.009 1.036 1.056 1.08 1.062 1.023 1 1 1"),
                sy = mascotFloats("1 1.009 1.036 1.056 1.08 1.062 1.023 1 1 1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats(
                    "0 2 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25 26 27 28 29 30 " +
                        "31 32 33 34 35 36 37 38 39 40 41 42 43 44 45 46 47 48 49 50 51 52 53"
                ),
                px = mascotFloats(
                    "143.982 141.323 133.708 128.367 135.281 144.172 150.613 154.7 156.787 157.368 " +
                        "157.009 156.293 155.808 155.45 154.791 153.939 153.012 150.94 148.415 146.072 " +
                        "144.278 143.119 142.484 142.184 142.043 141.962 141.923 141.859 141.73 141.613 " +
                        "141.562 141.597 141.71 141.873 142.057 142.239 142.406 142.555 142.693 142.827 " +
                        "142.963 143.104 143.247 143.389 143.523 143.644 143.748 143.834 143.9 143.946 " +
                        "143.973 143.982"
                ),
                py = mascotFloats(
                    "134.166 134.569 135.948 137.12 136.793 133.018 130.611 129.141 128.297 127.869 " +
                        "127.72 127.746 127.849 128.061 128.447 128.947 129.489 130.505 131.773 133.03 " +
                        "134.086 134.855 135.352 135.644 135.811 135.907 135.945 135.977 136.037 " +
                        "136.085 136.092 136.049 135.961 135.842 135.708 135.573 135.444 135.323 " +
                        "135.207 135.092 134.977 134.861 134.745 134.633 134.529 134.434 134.353 " +
                        "134.285 134.233 134.196 134.174 134.166"
                ),
                sx = mascotFloats(
                    "1 0.997 0.998 1.009 1.008 1 1.01 1.022 1.029 1.031 1.029 1.027 1.025 1.024 " +
                        "1.023 1.021 1.019 1.015 1.01 1.006 1.004 1.003 1.002 1.001 1.001 1 1 1 1 1 1 1 " +
                        "1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1"
                ),
                sy = mascotFloats(
                    "1 1.003 1.001 0.987 0.992 0.999 0.989 0.977 0.971 0.969 0.97 0.973 0.975 0.975 " +
                        "0.977 0.979 0.981 0.985 0.99 0.994 0.996 0.997 0.998 0.999 0.999 1 1 1 1 1 1 1 " +
                        "1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1"
                ),
                rot = mascotFloats(
                    "-32 -36.623 -50.625 -61.046 -59.783 -41.353 -27.999 -19.11 -13.723 -10.945 " +
                        "-10.004 -10.204 -10.868 -11.819 -13.123 -14.445 -15.437 -19.949 -25.888 " +
                        "-31.188 -34.629 -35.963 -35.672 -34.564 -33.393 -32.635 -32.417 -32.694 " +
                        "-33.274 -33.861 -34.251 -34.363 -34.228 -33.941 -33.611 -33.324 -33.12 -33 " +
                        "-32.936 -32.891 -32.836 -32.753 -32.643 -32.516 -32.386 -32.268 -32.171 " +
                        "-32.099 -32.05 -32.021 -32.007 -32"
                ),
                skew = mascotFloats(
                    "0 1.029 4.384 6.812 2.1 -0.943 -2.754 -3.263 -3.053 -2.619 -2.219 -1.96 -1.903 " +
                        "-1.967 -1.99 -1.939 -1.794 -1.824 -1.784 -1.582 -1.271 -0.93 -0.61 -0.345 " +
                        "-0.153 -0.038 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats(
                    "0 2 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25 26 27 28 29 30 " +
                        "31 32 33 34 35 36 37 38 39 40 41 42 43 44 45 46 47 48 49 50 51 52 53"
                ),
                px = mascotFloats(
                    "256.018 253.367 245.222 238.941 254.934 261.513 265.159 266.646 266.618 " +
                        "265.649 264.294 263.117 262.698 262.737 262.501 261.939 261.008 260.809 " +
                        "260.816 260.545 259.756 258.472 256.908 255.36 254.1 253.307 253.048 253.135 " +
                        "253.329 253.548 253.737 253.872 253.96 254.024 254.093 254.186 254.311 254.467 " +
                        "254.642 254.823 254.999 255.164 255.313 255.448 255.568 255.676 255.773 " +
                        "255.856 255.924 255.975 256.007 256.018"
                ),
                py = mascotFloats(
                    "134.166 131.753 124.699 119.607 131.064 136.327 139.386 140.645 140.587 139.72 " +
                        "138.544 137.547 137.2 137.282 137.214 136.947 136.439 136.298 136.246 136.028 " +
                        "135.539 134.818 133.989 133.201 132.576 132.19 132.064 132.106 132.201 132.313 " +
                        "132.417 132.503 132.572 132.636 132.704 132.787 132.887 133.003 133.13 133.26 " +
                        "133.388 133.509 133.622 133.726 133.82 133.904 133.979 134.044 134.096 134.134 " +
                        "134.158 134.166"
                ),
                sx = mascotFloats(
                    "1 0.997 0.998 1.009 1.008 1 1.01 1.022 1.029 1.031 1.029 1.027 1.025 1.024 " +
                        "1.023 1.021 1.019 1.015 1.01 1.006 1.004 1.003 1.002 1.001 1.001 1 1 1 1 1 1 1 " +
                        "1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1"
                ),
                sy = mascotFloats(
                    "1 1.003 1.001 0.987 0.992 0.999 0.989 0.977 0.971 0.969 0.97 0.973 0.975 0.975 " +
                        "0.977 0.979 0.981 0.985 0.99 0.994 0.996 0.997 0.998 0.999 0.999 1 1 1 1 1 1 1 " +
                        "1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1"
                ),
                rot = mascotFloats(
                    "32 33.743 39.105 43.046 54.301 44.584 36.761 30.844 26.494 23.437 21.527 " +
                        "20.689 20.868 21.644 22.43 22.918 22.802 25.986 30.445 34.188 36.072 35.926 " +
                        "34.308 32.091 30.086 28.81 28.417 28.71 29.337 30.002 30.499 30.745 30.77 " +
                        "30.666 30.54 30.472 30.502 30.625 30.81 31.017 31.21 31.371 31.495 31.587 " +
                        "31.661 31.726 31.789 31.852 31.909 31.958 31.991 32"
                ),
                skew = mascotFloats(
                    "0 -1.029 -4.384 -6.812 -2.1 0.943 2.754 3.263 3.053 2.619 2.219 1.96 1.903 " +
                        "1.967 1.99 1.939 1.794 1.824 1.784 1.582 1.271 0.93 0.61 0.345 0.153 0.038 0 0 " +
                        "0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 28 34 39 40 52 53"),
                px = mascotFloats(
                    "114 110.916 101.666 94.728 86.248 88.28 89.964 91.331 92.411 93.232 93.826 " +
                        "94.221 94.448 94.537 94.517 94.418 94.271 94.104 93.948 93.832 93.787 98.84 " +
                        "108.947 113.846 114 114 114"
                ),
                py = mascotFloats(
                    "249 246.181 237.722 231.378 223.625 226.301 228.519 230.32 231.742 232.824 " +
                        "233.606 234.126 234.426 234.543 234.516 234.386 234.192 233.972 233.766 " +
                        "233.614 233.555 237.416 245.139 248.883 249 249 249"
                ),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats(
                    "0 6.222 24.889 38.889 56 51.688 48.113 45.212 42.921 41.178 39.918 39.079 " +
                        "38.597 38.409 38.451 38.66 38.974 39.328 39.659 39.904 40 30 10 0.304 0 0 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 28 34 39 40 52 53"),
                px = mascotFloats(
                    "286 289.084 298.334 305.272 313.752 311.72 310.036 308.669 307.589 306.768 " +
                        "306.174 305.779 305.552 305.463 305.483 305.582 305.729 305.896 306.052 " +
                        "306.168 306.213 301.16 291.053 286.154 286 286 286"
                ),
                py = mascotFloats(
                    "249 246.181 237.722 231.378 223.625 226.301 228.519 230.32 231.742 232.824 " +
                        "233.606 234.126 234.426 234.543 234.516 234.386 234.192 233.972 233.766 " +
                        "233.614 233.555 237.416 245.139 248.883 249 249 249"
                ),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats(
                    "0 -6.222 -24.889 -38.889 -56 -51.688 -48.113 -45.212 -42.921 -41.178 -39.918 " +
                        "-39.079 -38.597 -38.409 -38.451 -38.66 -38.974 -39.328 -39.659 -39.904 -40 -30 " +
                        "-10 -0.304 0 0 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 6 7 8 9 10 11 12 13 14 15 27 39 51 52 53"),
                px = mascotFloats(
                    "200 199.36 197.44 196 198.044 199.529 200.536 201.145 201.438 201.497 201.401 " +
                        "201.232 201.072 201 200.773 200.299 200.007 200.002 200"
                ),
                py = mascotFloats(
                    "267 267.81 270.238 272.06 269.783 268.129 267.007 266.328 266.002 265.937 " +
                        "266.043 266.231 266.41 266.49 266.606 266.847 266.997 266.999 267"
                ),
                sx = mascotFloats(
                    "1 1.01 1.038 1.06 1.031 1.011 0.997 0.988 0.984 0.983 0.984 0.987 0.989 0.99 " +
                        "0.992 0.997 1 1 1"
                ),
                sy = mascotFloats(
                    "1 0.99 0.962 0.94 0.969 0.989 1.003 1.012 1.016 1.017 1.016 1.013 1.011 1.01 " +
                        "1.008 1.003 1 1 1"
                ),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 53"),
                px = mascotFloats("164"),
                py = mascotFloats("236"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 6 7 8 9 10 11 12 13 14 18 22 26 27 28 36 44 52 53"),
                px = mascotFloats(
                    "200 198.139 192.555 188.367 196.421 202.026 205.585 207.498 208.164 207.985 " +
                        "207.361 206.693 206.382 204.917 201.627 198.989 198.702 198.604 198.928 " +
                        "199.599 199.994 200"
                ),
                py = mascotFloats(
                    "166 164.74 160.958 158.122 161.352 163.601 165.028 165.795 166.063 165.991 " +
                        "165.741 165.473 165.348 165.475 165.761 165.991 166.016 166.024 166.019 " +
                        "166.007 166 166"
                ),
                sx = mascotFloats(
                    "1 0.99 0.962 0.94 0.98 1.008 1.026 1.036 1.039 1.038 1.035 1.032 1.03 1.024 " +
                        "1.012 1.001 1 1 1 1 1 1"
                ),
                sy = mascotFloats(
                    "1 1.01 1.038 1.06 1.02 0.992 0.974 0.964 0.961 0.962 0.965 0.968 0.97 0.976 " +
                        "0.988 0.999 1 1 1 1 1 1"
                ),
                rot = mascotFloats(
                    "0 -1.44 -5.76 -9 -2.741 1.615 4.381 5.867 6.385 6.246 5.761 5.242 5 3.682 " +
                        "0.721 -1.653 -1.912 -2 -1.536 -0.574 -0.008 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 3"),
                px = mascotFloats("170 168.652 166.998"),
                py = mascotFloats("174.5 174.065 173.493"),
                sx = mascotFloats("1 0.99 0.978"),
                sy = mascotFloats("1 1.01 1.022"),
                rot = mascotFloats("0 -1.44 -3.24"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("4 5 6 7 8 9 10 11 12 13 14 18 22 26 27 28 33"),
                px = mascotFloats(
                    "164.738 161.924 167.462 171.554 174.262 175.755 176.282 176.14 175.648 175.124 " +
                        "174.881 173.718 171.174 169.202 168.99 168.919 169.021"
                ),
                py = mascotFloats(
                    "172.635 171.433 171.417 171.175 170.932 170.774 170.715 170.731 170.786 " +
                        "170.843 170.868 171.777 173.78 175.342 175.509 175.566 175.465"
                ),
                sx = mascotFloats(
                    "1.077 1.053 1.098 1.129 1.149 1.16 1.164 1.163 1.159 1.155 1.154 1.147 1.133 " +
                        "1.122 1.12 1.12 1.12"
                ),
                sy = mascotFloats(
                    "1.163 1.187 1.142 1.111 1.091 1.08 1.076 1.077 1.081 1.085 1.086 1.093 1.107 " +
                        "1.118 1.12 1.12 1.12"
                ),
                rot = mascotFloats(
                    "-5.76 -9 -2.741 1.615 4.381 5.867 6.385 6.246 5.761 5.242 5 3.682 0.721 -1.653 " +
                        "-1.912 -2 -1.809"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("34 36 44 52 53"),
                px = mascotFloats("169.063 169.167 169.686 169.996 170"),
                py = mascotFloats("175.422 175.32 174.807 174.504 174.5"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("-1.729 -1.536 -0.574 -0.008 0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 53"),
                px = mascotFloats("164"),
                py = mascotFloats("136"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 3"),
                px = mascotFloats("230 228.057 225.608"),
                py = mascotFloats("174.5 172.572 170.175"),
                sx = mascotFloats("1 0.99 0.978"),
                sy = mascotFloats("1 1.01 1.022"),
                rot = mascotFloats("0 -1.44 -3.24"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("4 5 6 7 8 9 10 11 12 13 14 18 22 26 27 28 33"),
                px = mascotFloats(
                    "222.143 217.629 226.209 232.024 235.643 237.564 238.229 238.051 237.428 " +
                        "236.758 236.445 235.052 231.869 229.266 228.98 228.882 228.991"
                ),
                py = mascotFloats(
                    "166.845 162.61 168.604 172.88 175.634 177.126 177.647 177.507 177.019 176.497 " +
                        "176.254 175.725 174.544 173.608 173.507 173.472 173.571"
                ),
                sx = mascotFloats(
                    "1.077 1.053 1.098 1.129 1.149 1.16 1.164 1.163 1.159 1.155 1.154 1.147 1.133 " +
                        "1.122 1.12 1.12 1.12"
                ),
                sy = mascotFloats(
                    "1.163 1.187 1.142 1.111 1.091 1.08 1.076 1.077 1.081 1.085 1.086 1.093 1.107 " +
                        "1.118 1.12 1.12 1.12"
                ),
                rot = mascotFloats(
                    "-5.76 -9 -2.741 1.615 4.381 5.867 6.385 6.246 5.761 5.242 5 3.682 0.721 -1.653 " +
                        "-1.912 -2 -1.809"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("34 36 44 52 53"),
                px = mascotFloats("229.036 229.145 229.683 229.996 230"),
                py = mascotFloats("173.612 173.712 174.206 174.496 174.5"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("-1.729 -1.536 -0.574 -0.008 0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 3 4 5 6 7 8 9 10 11 12 18 24 30 31 32 36 40 43 44 52 53"),
                px = mascotFloats(
                    "306 306 306 307.972 309.27 310.02 310.351 310.387 310.257 310.085 310 310 310 " +
                        "310 310 310 310 310 310 310 310 310"
                ),
                py = mascotFloats(
                    "126 126 126 117.127 111.287 107.908 106.421 106.257 106.846 107.616 108 " +
                        "107.588 106.691 106.049 106.012 106 105.556 104.222 102.639 102 102 102"
                ),
                sx = mascotFloats(
                    "0.126 0.126 0.126 0.735 1.135 1.367 1.469 1.48 1.44 1.387 1.361 1.34 1.295 " +
                        "1.262 1.261 1.26 1.162 0.868 0.519 0.378 0.378 0.126"
                ),
                sy = mascotFloats(
                    "0.126 0.126 0.126 0.735 1.135 1.367 1.469 1.48 1.44 1.387 1.361 1.34 1.295 " +
                        "1.262 1.261 1.26 1.162 0.868 0.519 0.378 0.378 0.126"
                ),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats(
                    "0 0 0 0.493 0.817 1.005 1.088 1.097 1.064 1.021 1 1 1 1 1 1 0.889 0.556 0.16 0 " +
                        "0 0"
                ),
            ),
        ),
        layers = listOf(
            MascotLayer(0, 0, MascotBone.Shadow, null, 0f, 54f),
            MascotLayer(1, 0, MascotBone.Shadow, null, 0f, 54f),
            MascotLayer(2, 1, MascotBone.AntennaL, null, 0f, 54f),
            MascotLayer(3, 1, MascotBone.AntennaL, null, 0f, 54f),
            MascotLayer(2, 2, MascotBone.AntennaR, null, 0f, 54f),
            MascotLayer(3, 2, MascotBone.AntennaR, null, 0f, 54f),
            MascotLayer(23, 3, MascotBone.ArmL, null, 0f, 54f),
            MascotLayer(24, 3, MascotBone.ArmL, null, 0f, 54f),
            MascotLayer(23, 4, MascotBone.ArmR, null, 0f, 54f),
            MascotLayer(24, 4, MascotBone.ArmR, null, 0f, 54f),
            MascotLayer(4, 5, MascotBone.Body, null, 0f, 54f),
            MascotLayer(5, 5, MascotBone.Body, null, 0f, 54f),
            MascotLayer(6, 5, MascotBone.Body, null, 0f, 54f),
            MascotLayer(7, 5, MascotBone.Body, null, 0f, 54f),
            MascotLayer(8, 6, MascotBone.BodyKeylight, MascotBone.Body, 0f, 54f),
            MascotLayer(9, 7, MascotBone.Head, null, 0f, 54f),
            MascotLayer(10, 7, MascotBone.Head, null, 0f, 54f),
            MascotLayer(11, 7, MascotBone.Head, null, 0f, 54f),
            MascotLayer(12, 8, MascotBone.EyeL, null, 0f, 4f),
            MascotLayer(13, 8, MascotBone.EyeL, null, 0f, 4f),
            MascotLayer(14, 8, MascotBone.EyeL, null, 0f, 4f),
            MascotLayer(27, 9, MascotBone.EyeL, null, 4f, 34f),
            MascotLayer(12, 10, MascotBone.EyeL, null, 34f, 54f),
            MascotLayer(13, 10, MascotBone.EyeL, null, 34f, 54f),
            MascotLayer(14, 10, MascotBone.EyeL, null, 34f, 54f),
            MascotLayer(15, 11, MascotBone.HeadKeylight, MascotBone.Head, 0f, 54f),
            MascotLayer(12, 12, MascotBone.EyeR, null, 0f, 4f),
            MascotLayer(13, 12, MascotBone.EyeR, null, 0f, 4f),
            MascotLayer(14, 12, MascotBone.EyeR, null, 0f, 4f),
            MascotLayer(27, 13, MascotBone.EyeR, null, 4f, 34f),
            MascotLayer(12, 14, MascotBone.EyeR, null, 34f, 54f),
            MascotLayer(13, 14, MascotBone.EyeR, null, 34f, 54f),
            MascotLayer(14, 14, MascotBone.EyeR, null, 34f, 54f),
            MascotLayer(49, 15, MascotBone.Fx, null, 0f, 54f),
            MascotLayer(50, 15, MascotBone.Fx, null, 0f, 54f),
        ),
    )
}
