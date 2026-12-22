package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotBone
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotLayer
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotTrack
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotFloats

internal val ShellErrorOopsClip: MascotSceneData by lazy {
    MascotSceneData(
        frameCount = 66,
        fps = 30f,
        stageWidth = 400f,
        stageHeight = 400f,
        tracks = listOf(
            MascotTrack(
                times = mascotFloats("0 4 8 11 12 29 46 63 64 65"),
                px = mascotFloats("200"),
                py = mascotFloats("331"),
                sx = mascotFloats("1 1.033 1.053 1.06 1.06 1.046 1.017 1 1 1"),
                sy = mascotFloats("1 1.033 1.053 1.06 1.06 1.046 1.017 1 1 1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats(
                    "0 2 3 4 5 6 8 9 10 12 13 14 16 18 20 21 22 24 26 28 29 30 32 34 38 42 43 44 51 " +
                        "58 64 65"
                ),
                px = mascotFloats(
                    "143.982 139.347 135.347 130.326 124.388 117.664 121.601 127.287 135.799 " +
                        "151.539 155.683 157.096 152.183 138.038 124.972 121.894 120.904 124.081 " +
                        "133.937 144.459 147.215 148.177 147.645 145.978 140.844 136.786 136.348 136.2 " +
                        "138.19 142.081 143.94 143.982"
                ),
                py = mascotFloats(
                    "134.166 138.491 142.187 146.975 152.913 160.059 157.636 153.837 148.425 139.46 " +
                        "137.311 136.591 139.21 147.508 156.219 158.414 159.106 156.661 149.749 143.126 " +
                        "141.493 140.914 141.308 142.635 146.902 150.438 150.829 150.961 146.804 " +
                        "138.406 134.261 134.166"
                ),
                sx = mascotFloats(
                    "1 1 1 0.997 0.993 0.986 0.982 0.981 0.981 0.981 0.981 0.981 0.981 0.982 0.982 " +
                        "0.982 0.983 0.984 0.986 0.988 0.989 0.989 0.989 0.989 0.987 0.986 0.986 0.986 " +
                        "0.996 1.003 1 1"
                ),
                sy = mascotFloats(
                    "1 1 1 1.003 1.007 1.012 1.017 1.018 1.018 1.018 1.018 1.018 1.018 1.017 1.017 " +
                        "1.016 1.016 1.015 1.013 1.011 1.011 1.01 1.01 1.01 1.011 1.012 1.012 1.012 " +
                        "1.002 0.997 1 1"
                ),
                rot = mascotFloats(
                    "-32 -43.049 -48.457 -53.802 -59.098 -64.351 -65.064 -62.497 -57.976 -49.673 " +
                        "-47.544 -46.765 -49.009 -56.163 -63.24 -64.878 -65.253 -62.911 -56.927 -50.935 " +
                        "-49.299 -48.571 -48.287 -48.487 -49.798 -51.046 -51.187 -51.235 -46.359 -36.81 " +
                        "-32.108 -32"
                ),
                skew = mascotFloats(
                    "0 -0.507 -1.145 -2.007 -3.059 -4.277 -4.056 -3.992 -3.97 -3.974 -3.979 -3.986 " +
                        "-4.005 -4.031 -4.061 -4.078 -4.095 -4.003 -3.648 -3.285 -3.199 -3.179 -3.308 " +
                        "-3.626 -4.576 -5.335 -5.418 -5.446 -4.263 -1.384 -0.029 0"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats(
                    "0 2 3 4 5 6 8 9 10 12 13 14 16 18 20 21 22 24 26 28 29 30 32 34 38 42 43 44 51 " +
                        "58 64 65"
                ),
                px = mascotFloats(
                    "256.018 255.986 254.252 251.355 247.244 241.84 248.203 255.117 264.201 278.595 " +
                        "281.973 283.071 279.025 266.157 252.15 248.454 247.173 250.612 260.768 270.362 " +
                        "272.652 273.383 272.867 271.549 267.547 264.282 263.922 263.8 261.81 257.919 " +
                        "256.06 256.018"
                ),
                py = mascotFloats(
                    "134.166 136.002 136.475 136.623 136.436 135.922 139.28 143.075 148.425 157.882 " +
                        "160.29 161.078 158.167 149.744 141.729 139.782 139.107 140.845 146.427 152.206 " +
                        "153.64 154.074 153.813 153.335 152.063 151.099 150.996 150.961 146.804 138.406 " +
                        "134.261 134.166"
                ),
                sx = mascotFloats(
                    "1 1 1 0.997 0.993 0.986 0.982 0.981 0.981 0.981 0.981 0.981 0.981 0.982 0.982 " +
                        "0.982 0.983 0.984 0.986 0.988 0.989 0.989 0.989 0.989 0.987 0.986 0.986 0.986 " +
                        "0.996 1.003 1 1"
                ),
                sy = mascotFloats(
                    "1 1 1 1.003 1.007 1.012 1.017 1.018 1.018 1.018 1.018 1.018 1.018 1.017 1.017 " +
                        "1.016 1.016 1.015 1.013 1.011 1.011 1.01 1.01 1.01 1.011 1.012 1.012 1.012 " +
                        "1.002 0.997 1 1"
                ),
                rot = mascotFloats(
                    "32 40.605 42.957 44.025 43.82 42.351 48.564 52.872 57.976 66.173 68.169 68.765 " +
                        "66.009 58.163 50.24 48.128 47.253 48.661 53.927 59.185 60.361 60.571 59.693 " +
                        "58.228 54.462 51.64 51.337 51.235 46.359 36.81 32.108 32"
                ),
                skew = mascotFloats(
                    "0 0.507 1.145 2.007 3.059 4.277 4.056 3.992 3.97 3.974 3.979 3.986 4.005 4.031 " +
                        "4.061 4.078 4.095 4.003 3.648 3.285 3.199 3.179 3.308 3.626 4.576 5.335 5.418 " +
                        "5.446 4.263 1.384 0.029 0"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 3 6 9 10 21 32 43 44 51 58 64 65"),
                px = mascotFloats(
                    "114 109.289 106.241 104.855 104.763 104.464 103.851 103.504 103.502 106.126 " +
                        "111.375 113.941 114"
                ),
                py = mascotFloats(
                    "249 251.175 252.582 253.221 253.264 253.641 254.413 254.851 254.854 253.391 " +
                        "250.464 249.033 249"
                ),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0 8.16 13.44 15.84 16 16.947 18.891 19.991 20 15 5 0.112 0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 3 6 9 10 21 32 43 44 51 58 64 65"),
                px = mascotFloats(
                    "286 290.711 293.759 295.145 295.237 295.536 296.149 296.496 296.498 293.874 " +
                        "288.625 286.059 286"
                ),
                py = mascotFloats(
                    "249 251.175 252.582 253.221 253.264 253.641 254.413 254.851 254.854 253.391 " +
                        "250.464 249.033 249"
                ),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0 -8.16 -13.44 -15.84 -16 -16.947 -18.891 -19.991 -20 -15 -5 -0.112 0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 6 7 8 19 30 41 42 49 56 63 64 65"),
                px = mascotFloats("200"),
                py = mascotFloats(
                    "267 267.347 268.387 270.122 271.249 272.55 273.144 274.364 275.055 275.06 " +
                        "273.354 269.68 267.149 267.038 267"
                ),
                sx = mascotFloats("1 1.003 1.012 1.028 1.038 1.05 1.052 1.057 1.06 1.06 1.047 1.02 1.001 1 1"),
                sy = mascotFloats("1 0.997 0.988 0.972 0.962 0.95 0.948 0.943 0.94 0.94 0.953 0.98 0.999 1 1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 65"),
                px = mascotFloats("164"),
                py = mascotFloats("236"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats(
                    "0 2 4 5 6 8 10 12 13 14 16 18 20 21 22 24 26 28 29 30 34 38 42 43 44 51 58 64 " +
                        "65"
                ),
                px = mascotFloats(
                    "200 198.297 193.188 189.356 184.673 188.505 200 211.495 214.369 215.327 211.91 " +
                        "201.66 191.41 188.847 187.993 190.501 198.024 205.548 207.429 208.056 206.539 " +
                        "203.132 200.399 200.101 200 200 200 200 200"
                ),
                py = mascotFloats(
                    "166 166.812 169.247 171.073 173.306 173.306 173.306 173.306 173.306 173.306 " +
                        "173.401 173.689 173.977 174.049 174.073 173.99 173.743 173.495 173.433 173.413 " +
                        "174.088 175.605 176.822 176.955 177 174.25 168.75 166.061 166"
                ),
                sx = mascotFloats(
                    "1 1.004 1.018 1.028 1.04 1.04 1.04 1.04 1.04 1.04 1.04 1.04 1.04 1.04 1.04 " +
                        "1.039 1.035 1.031 1.03 1.03 1.034 1.042 1.049 1.05 1.05 1.038 1.012 1 1"
                ),
                sy = mascotFloats(
                    "1 0.996 0.982 0.972 0.96 0.96 0.96 0.96 0.96 0.96 0.96 0.96 0.96 0.96 0.96 " +
                        "0.961 0.965 0.969 0.97 0.97 0.966 0.958 0.951 0.95 0.95 0.962 0.987 1 1"
                ),
                rot = mascotFloats(
                    "0 -1.222 -4.889 -7.639 -11 -8.25 0 8.25 10.312 11 8.5 1 -6.5 -8.375 -9 -7.125 " +
                        "-1.5 4.125 5.531 6 4.87 2.332 0.297 0.075 0 0 0 0 0"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5"),
                px = mascotFloats("170 168.351 163.477 159.895"),
                py = mascotFloats("174.5 175.915 180.168 183.362"),
                sx = mascotFloats("1 1.004 1.018 1.028"),
                sy = mascotFloats("1 0.996 0.982 0.972"),
                rot = mascotFloats("0 -1.222 -4.889 -7.639"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("6 8 10 12 13 14 16 18 20 21 22 24 26 28 29 30 34 38 42 43 44 51"),
                px = mascotFloats(
                    "155.97 159.074 168.8 179.172 181.869 182.777 179.563 170.289 161.551 159.448 " +
                        "158.754 160.831 167.25 173.959 175.682 176.26 174.777 171.481 168.877 168.595 " +
                        "168.5 168.875"
                ),
                py = mascotFloats(
                    "189.154 187.758 183.386 178.804 177.637 177.247 178.759 183.223 187.524 " +
                        "188.566 188.909 187.871 184.684 181.415 180.588 180.312 181.564 184.381 " +
                        "186.644 186.891 186.975 184.356"
                ),
                sx = mascotFloats(
                    "1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.038 1.034 " +
                        "1.031 1.03 1.029 1.033 1.041 1.048 1.049 1.049 1.037"
                ),
                sy = mascotFloats(
                    "0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.962 0.966 " +
                        "0.969 0.97 0.971 0.967 0.959 0.952 0.951 0.951 0.963"
                ),
                rot = mascotFloats(
                    "-16.541 -13.791 -5.541 2.709 4.771 5.459 2.959 -4.541 -12.041 -13.916 -14.541 " +
                        "-12.68 -7.097 -1.514 -0.118 0.347 -0.74 -3.185 -5.146 -5.36 -5.432 -5.569"
                ),
                skew = mascotFloats(
                    "-0.954 -0.954 -0.954 -0.954 -0.954 -0.954 -0.954 -0.954 -0.954 -0.954 -0.954 " +
                        "-0.925 -0.835 -0.745 -0.723 -0.715 -0.805 -1.008 -1.17 -1.188 -1.194 -0.895"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("52 58 64 65"),
                px = mascotFloats("168.976 169.625 169.992 170"),
                py = mascotFloats("181.719 177.144 174.559 174.5"),
                sx = mascotFloats("1.034 1.012 1 1"),
                sy = mascotFloats("0.966 0.987 1 1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 65"),
                px = mascotFloats("164"),
                py = mascotFloats("136"),
                sx = mascotFloats("1"),
                sy = mascotFloats("1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5"),
                px = mascotFloats("230 228.604 224.322 221.014"),
                py = mascotFloats("174.5 174.629 174.963 175.165"),
                sx = mascotFloats("1 1.004 1.018 1.028"),
                sy = mascotFloats("1 0.996 0.982 0.972"),
                rot = mascotFloats("0 -1.222 -4.889 -7.639"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("6 8 10 12 13 14 16 18 20 21 22 24 26 28 29 30 34 38 42 43 44 51"),
                px = mascotFloats(
                    "217.223 220.828 231.2 240.926 243.261 244.03 241.278 232.679 223.55 221.183 " +
                        "220.386 222.675 229.329 235.674 237.213 237.722 236.579 233.963 231.817 231.58 " +
                        "231.5 231.125"
                ),
                py = mascotFloats(
                    "177.247 178.804 183.386 187.758 188.808 189.154 187.982 184.312 180.46 179.477 " +
                        "179.148 180.14 183.059 185.866 186.547 186.772 186.83 186.926 186.971 186.974 " +
                        "186.975 184.356"
                ),
                sx = mascotFloats(
                    "1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.039 1.038 1.034 " +
                        "1.031 1.03 1.029 1.033 1.041 1.048 1.049 1.049 1.037"
                ),
                sy = mascotFloats(
                    "0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.961 0.962 0.966 " +
                        "0.969 0.97 0.971 0.967 0.959 0.952 0.951 0.951 0.963"
                ),
                rot = mascotFloats(
                    "-5.459 -2.709 5.541 13.791 15.854 16.541 14.041 6.541 -0.959 -2.834 -3.459 " +
                        "-1.57 4.097 9.764 11.181 11.653 10.481 7.849 5.74 5.51 5.432 5.569"
                ),
                skew = mascotFloats(
                    "0.954 0.954 0.954 0.954 0.954 0.954 0.954 0.954 0.954 0.954 0.954 0.925 0.835 " +
                        "0.745 0.723 0.715 0.805 1.008 1.17 1.188 1.194 0.895"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("52 58 64 65"),
                px = mascotFloats("231.024 230.375 230.008 230"),
                py = mascotFloats("181.719 177.144 174.559 174.5"),
                sx = mascotFloats("1.034 1.012 1 1"),
                sy = mascotFloats("0.966 0.987 1 1"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 11 12 13 14 15 16 17 18 19 20 28 36 44 45 46 64 65"),
                px = mascotFloats(
                    "118 118 118 115.042 113.096 111.969 111.474 111.419 111.615 111.872 112 " +
                        "111.811 111.243 110.296 110.151 110 110 110"
                ),
                py = mascotFloats(
                    "174 174 174 176.958 178.904 180.031 180.526 180.581 180.385 180.128 180 " +
                        "182.462 189.846 202.154 204.038 206 206 206"
                ),
                sx = mascotFloats(
                    "0.248 0.248 0.248 0.627 0.876 1.021 1.084 1.091 1.066 1.033 1.017 1.024 1.045 " +
                        "1.08 1.086 1.091 1.091 0.248"
                ),
                sy = mascotFloats(
                    "0.248 0.248 0.248 0.627 0.876 1.021 1.084 1.091 1.066 1.033 1.017 1.033 1.083 " +
                        "1.165 1.177 1.19 1.19 0.248"
                ),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats(
                    "0 0 0 0.493 0.817 1.005 1.088 1.097 1.064 1.021 1 0.905 0.621 0.148 0.075 0 0 " +
                        "0"
                ),
            ),
            MascotTrack(
                times = mascotFloats("0 5 6 7 8 9 10 11 12 13 14 15 23 31 39 40 44 48 52 53 54 64 65"),
                px = mascotFloats(
                    "304 304 304 305.788 307.033 307.823 308.248 308.396 308.356 308.218 308.069 " +
                        "308 308 308 308 308 308 308 308 308 308 308 308"
                ),
                py = mascotFloats(
                    "126 126 126 117.059 110.835 106.884 104.761 104.021 104.22 104.912 105.654 106 " +
                        "105.536 104.574 104.008 104 103.184 100.735 96.653 95.378 94 94 94"
                ),
                sx = mascotFloats(
                    "0.126 0.126 0.126 0.678 1.062 1.306 1.437 1.483 1.471 1.428 1.382 1.361 1.337 " +
                        "1.289 1.26 1.26 1.183 0.951 0.566 0.445 0.315 0.315 0.126"
                ),
                sy = mascotFloats(
                    "0.126 0.126 0.126 0.678 1.062 1.306 1.437 1.483 1.471 1.428 1.382 1.361 1.337 " +
                        "1.289 1.26 1.26 1.183 0.951 0.566 0.445 0.315 0.315 0.126"
                ),
                rot = mascotFloats(
                    "-15 -15 -15 -5.612 0.923 5.072 7.301 8.078 7.869 7.142 6.363 6 4.607 1.723 " +
                        "0.024 0 0.98 3.918 8.816 10.347 12 12 12"
                ),
                skew = mascotFloats("0"),
                alpha = mascotFloats(
                    "0 0 0 0.447 0.758 0.956 1.062 1.099 1.089 1.054 1.017 1 1 1 1 1 0.918 0.673 " +
                        "0.265 0.138 0 0 0"
                ),
            ),
        ),
        layers = listOf(
            MascotLayer(0, 0, MascotBone.Shadow, null, 0f, 66f),
            MascotLayer(1, 0, MascotBone.Shadow, null, 0f, 66f),
            MascotLayer(2, 1, MascotBone.AntennaL, null, 0f, 66f),
            MascotLayer(3, 1, MascotBone.AntennaL, null, 0f, 66f),
            MascotLayer(2, 2, MascotBone.AntennaR, null, 0f, 66f),
            MascotLayer(3, 2, MascotBone.AntennaR, null, 0f, 66f),
            MascotLayer(23, 3, MascotBone.ArmL, null, 0f, 66f),
            MascotLayer(24, 3, MascotBone.ArmL, null, 0f, 66f),
            MascotLayer(23, 4, MascotBone.ArmR, null, 0f, 66f),
            MascotLayer(24, 4, MascotBone.ArmR, null, 0f, 66f),
            MascotLayer(4, 5, MascotBone.Body, null, 0f, 66f),
            MascotLayer(5, 5, MascotBone.Body, null, 0f, 66f),
            MascotLayer(6, 5, MascotBone.Body, null, 0f, 66f),
            MascotLayer(7, 5, MascotBone.Body, null, 0f, 66f),
            MascotLayer(8, 6, MascotBone.BodyKeylight, MascotBone.Body, 0f, 66f),
            MascotLayer(9, 7, MascotBone.Head, null, 0f, 66f),
            MascotLayer(10, 7, MascotBone.Head, null, 0f, 66f),
            MascotLayer(11, 7, MascotBone.Head, null, 0f, 66f),
            MascotLayer(12, 8, MascotBone.EyeL, null, 0f, 6f),
            MascotLayer(13, 8, MascotBone.EyeL, null, 0f, 6f),
            MascotLayer(14, 8, MascotBone.EyeL, null, 0f, 6f),
            MascotLayer(45, 9, MascotBone.EyeL, null, 6f, 52f),
            MascotLayer(12, 10, MascotBone.EyeL, null, 52f, 66f),
            MascotLayer(13, 10, MascotBone.EyeL, null, 52f, 66f),
            MascotLayer(14, 10, MascotBone.EyeL, null, 52f, 66f),
            MascotLayer(15, 11, MascotBone.HeadKeylight, MascotBone.Head, 0f, 66f),
            MascotLayer(12, 12, MascotBone.EyeR, null, 0f, 6f),
            MascotLayer(13, 12, MascotBone.EyeR, null, 0f, 6f),
            MascotLayer(14, 12, MascotBone.EyeR, null, 0f, 6f),
            MascotLayer(45, 13, MascotBone.EyeR, null, 6f, 52f),
            MascotLayer(12, 14, MascotBone.EyeR, null, 52f, 66f),
            MascotLayer(13, 14, MascotBone.EyeR, null, 52f, 66f),
            MascotLayer(14, 14, MascotBone.EyeR, null, 52f, 66f),
            MascotLayer(30, 15, MascotBone.Fx, null, 0f, 66f),
            MascotLayer(31, 15, MascotBone.Fx, null, 0f, 66f),
            MascotLayer(46, 16, MascotBone.Fx, null, 0f, 66f),
            MascotLayer(47, 16, MascotBone.Fx, null, 0f, 66f),
            MascotLayer(48, 16, MascotBone.Fx, null, 0f, 66f),
        ),
    )
}
