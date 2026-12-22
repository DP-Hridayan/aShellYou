package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.playground

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotBone
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotLayer
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneData
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotTrack
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.mascotFloats

internal val WaddleStepLoopClip: MascotSceneData by lazy {
    MascotSceneData(
        frameCount = 20,
        fps = 30f,
        stageWidth = 960f,
        stageHeight = 240f,
        tracks = listOf(
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats("480"),
                py = mascotFloats("188 188 188 188 188.64 188.96 189 188.84 188.36 188 188 188 188"),
                sx = mascotFloats("0.52 0.509 0.476 0.452 0.495 0.517 0.52 0.509 0.476 0.452 0.503 0.516 0.52"),
                sy = mascotFloats("0.442 0.433 0.405 0.384 0.421 0.44 0.442 0.433 0.405 0.384 0.427 0.438 0.442"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1 0.987 0.948 0.919 0.971 0.997 1 0.987 0.948 0.919 0.98 0.995 1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "459.392 460.524 463.979 466.624 457.04 452.379 451.803 451.233 449.449 448.034 " +
                        "456.558 458.683 459.392"
                ),
                py = mascotFloats(
                    "95.861 93.013 84.514 78.185 91.651 98.511 99.374 96.615 88.255 81.905 92.407 " +
                        "95 95.861"
                ),
                sx = mascotFloats("0.511 0.507 0.499 0.499 0.502 0.506 0.507 0.506 0.499 0.489 0.507 0.51 0.511"),
                sy = mascotFloats("0.488 0.492 0.501 0.501 0.498 0.493 0.493 0.494 0.501 0.51 0.493 0.489 0.488"),
                rot = mascotFloats(
                    "-23.902 -25.868 -32.117 -36.994 -36.353 -36.112 -36.088 -35.209 -32.371 -29.94 " +
                        "-25.484 -24.302 -23.902"
                ),
                skew = mascotFloats(
                    "-3.801 -2.872 0.529 3.418 -1.648 -4.064 -4.358 -3.049 0.445 2.389 -2.059 " +
                        "-3.355 -3.801"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "507.175 508.324 511.711 514.189 506.24 502.187 501.677 499.946 494.723 490.776 " +
                        "503.162 506.178 507.175"
                ),
                py = mascotFloats(
                    "97.73 95.482 88.78 83.789 92.497 96.874 97.423 94.099 84.208 76.868 92.407 " +
                        "96.393 97.73"
                ),
                sx = mascotFloats("0.511 0.507 0.499 0.499 0.502 0.506 0.507 0.506 0.499 0.489 0.507 0.51 0.511"),
                sy = mascotFloats("0.488 0.492 0.501 0.501 0.498 0.493 0.493 0.494 0.501 0.51 0.493 0.489 0.488"),
                rot = mascotFloats(
                    "28.382 31.781 42.332 50.434 38.325 32.349 31.608 29.295 22.156 16.5 25.484 " +
                        "27.662 28.382"
                ),
                skew = mascotFloats(
                    "3.801 2.872 -0.529 -3.418 1.648 4.064 4.358 3.049 -0.445 -2.389 2.059 3.355 " +
                        "3.801"
                ),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "437.54 437.824 438.676 439.314 435.321 433.324 433.074 433.715 435.638 437.081 " +
                        "437.426 437.512 437.54"
                ),
                py = mascotFloats(
                    "151.943 149.211 141.017 134.871 148.281 154.986 155.824 153.991 148.49 144.364 " +
                        "150.048 151.469 151.943"
                ),
                sx = mascotFloats("0.52 0.514 0.498 0.485 0.507 0.519 0.52 0.514 0.498 0.485 0.511 0.518 0.52"),
                sy = mascotFloats("0.48 0.486 0.502 0.515 0.493 0.481 0.48 0.486 0.502 0.515 0.489 0.482 0.48"),
                rot = mascotFloats("-4 0.16 12.64 22 10.48 4.72 4 0.48 -10.08 -18 -7.5 -4.875 -4"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "525.021 525.332 526.265 526.966 525.301 524.469 524.365 522.918 518.577 " +
                        "515.321 522.596 524.414 525.021"
                ),
                py = mascotFloats(
                    "154.758 153.163 148.378 144.789 149.965 152.553 152.876 150.086 141.714 " +
                        "135.435 149.927 153.55 154.758"
                ),
                sx = mascotFloats("0.52 0.514 0.498 0.485 0.507 0.519 0.52 0.514 0.498 0.485 0.511 0.518 0.52"),
                sy = mascotFloats("0.48 0.486 0.502 0.515 0.493 0.481 0.48 0.486 0.502 0.515 0.489 0.482 0.48"),
                rot = mascotFloats("8 5.76 -0.96 -6 -7.28 -7.92 -8 -5.12 3.52 10 8.5 8.125 8"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "480.752 481.018 481.818 482.417 480.389 479.375 479.248 478.982 478.182 " +
                        "477.583 479.96 480.554 480.752"
                ),
                py = mascotFloats(
                    "162.032 160.002 153.913 149.346 158.105 162.484 163.032 160.842 154.273 " +
                        "149.346 158.86 161.239 162.032"
                ),
                sx = mascotFloats("0.52 0.514 0.498 0.485 0.507 0.519 0.52 0.514 0.498 0.485 0.511 0.518 0.52"),
                sy = mascotFloats("0.48 0.486 0.502 0.515 0.493 0.481 0.48 0.486 0.502 0.515 0.489 0.482 0.48"),
                rot = mascotFloats("1.76 2.323 4.013 5.28 0.774 -1.478 -1.76 -2.323 -4.013 -5.28 0 1.32 1.76"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "461.28 461.482 462.086 462.54 461.734 461.33 461.28 461.482 462.086 462.54 " +
                        "461.595 461.359 461.28"
                ),
                py = mascotFloats(
                    "147.14 144.921 138.263 133.27 142.787 147.545 148.14 145.761 138.623 133.27 " +
                        "143.672 146.273 147.14"
                ),
                sx = mascotFloats("0.52 0.514 0.498 0.485 0.507 0.519 0.52 0.514 0.498 0.485 0.511 0.518 0.52"),
                sy = mascotFloats("0.48 0.486 0.502 0.515 0.493 0.481 0.48 0.486 0.502 0.515 0.489 0.482 0.48"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "482.627 483.557 486.347 488.44 481.357 477.816 477.373 476.443 473.653 471.56 " +
                        "479.86 481.935 482.627"
                ),
                py = mascotFloats(
                    "113.587 111.042 103.405 97.678 108.5 113.911 114.587 111.882 103.765 97.678 " +
                        "109.61 112.593 113.587"
                ),
                sx = mascotFloats("0.52 0.514 0.498 0.485 0.507 0.519 0.52 0.514 0.498 0.485 0.511 0.518 0.52"),
                sy = mascotFloats("0.48 0.486 0.502 0.515 0.493 0.481 0.48 0.486 0.502 0.515 0.489 0.482 0.48"),
                rot = mascotFloats("2.24 2.957 5.107 6.72 0.986 -1.882 -2.24 -2.957 -5.107 -6.72 0 1.68 2.24"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "466.879 467.932 471.098 473.477 466.065 462.401 461.945 461.245 459.164 " +
                        "457.622 464.523 466.287 466.879"
                ),
                py = mascotFloats(
                    "117.055 114.368 106.33 100.322 112.424 118.512 119.274 116.8 109.347 103.728 " +
                        "113.764 116.234 117.055"
                ),
                sx = mascotFloats("0.52 0.514 0.498 0.485 0.507 0.519 0.52 0.514 0.498 0.485 0.511 0.518 0.52"),
                sy = mascotFloats("0.48 0.486 0.502 0.515 0.493 0.481 0.48 0.486 0.502 0.515 0.489 0.482 0.48"),
                rot = mascotFloats("2.24 2.957 5.107 6.72 0.986 -1.882 -2.24 -2.957 -5.107 -6.72 0 1.68 2.24"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "463.156 464.022 466.621 468.569 462.703 459.77 459.404 458.941 457.552 456.511 " +
                        "461.495 462.741 463.156"
                ),
                py = mascotFloats(
                    "99.173 96.439 88.237 82.086 93.662 99.449 100.173 97.279 88.597 82.086 94.901 " +
                        "98.105 99.173"
                ),
                sx = mascotFloats("0.52 0.514 0.498 0.485 0.507 0.519 0.52 0.514 0.498 0.485 0.511 0.518 0.52"),
                sy = mascotFloats("0.48 0.486 0.502 0.515 0.493 0.481 0.48 0.486 0.502 0.515 0.489 0.482 0.48"),
                rot = mascotFloats("0"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
            MascotTrack(
                times = mascotFloats("0 2 4 5 7 9 10 12 14 15 17 18 19"),
                px = mascotFloats(
                    "498.055 498.755 500.836 502.378 496.505 493.5 493.121 492.068 488.902 486.523 " +
                        "495.198 497.343 498.055"
                ),
                py = mascotFloats(
                    "118.274 115.96 108.987 103.728 112.948 117.49 118.055 115.208 106.69 100.322 " +
                        "113.764 117.145 118.274"
                ),
                sx = mascotFloats("0.52 0.514 0.498 0.485 0.507 0.519 0.52 0.514 0.498 0.485 0.511 0.518 0.52"),
                sy = mascotFloats("0.48 0.486 0.502 0.515 0.493 0.481 0.48 0.486 0.502 0.515 0.489 0.482 0.48"),
                rot = mascotFloats("2.24 2.957 5.107 6.72 0.986 -1.882 -2.24 -2.957 -5.107 -6.72 0 1.68 2.24"),
                skew = mascotFloats("0"),
                alpha = mascotFloats("1"),
            ),
        ),
        layers = listOf(
            MascotLayer(11, 0, MascotBone.Shadow, null, 0f, 20f),
            MascotLayer(12, 0, MascotBone.Shadow, null, 0f, 20f),
            MascotLayer(13, 1, MascotBone.AntennaL, null, 0f, 20f),
            MascotLayer(14, 1, MascotBone.AntennaL, null, 0f, 20f),
            MascotLayer(13, 2, MascotBone.AntennaR, null, 0f, 20f),
            MascotLayer(14, 2, MascotBone.AntennaR, null, 0f, 20f),
            MascotLayer(15, 3, MascotBone.ArmL, null, 0f, 20f),
            MascotLayer(16, 3, MascotBone.ArmL, null, 0f, 20f),
            MascotLayer(15, 4, MascotBone.ArmR, null, 0f, 20f),
            MascotLayer(16, 4, MascotBone.ArmR, null, 0f, 20f),
            MascotLayer(17, 5, MascotBone.Body, null, 0f, 20f),
            MascotLayer(18, 5, MascotBone.Body, null, 0f, 20f),
            MascotLayer(19, 5, MascotBone.Body, null, 0f, 20f),
            MascotLayer(20, 5, MascotBone.Body, null, 0f, 20f),
            MascotLayer(21, 6, MascotBone.BodyKeylight, MascotBone.Body, 0f, 20f),
            MascotLayer(22, 7, MascotBone.Head, null, 0f, 20f),
            MascotLayer(23, 7, MascotBone.Head, null, 0f, 20f),
            MascotLayer(24, 7, MascotBone.Head, null, 0f, 20f),
            MascotLayer(25, 8, MascotBone.EyeL, null, 0f, 20f),
            MascotLayer(26, 8, MascotBone.EyeL, null, 0f, 20f),
            MascotLayer(27, 8, MascotBone.EyeL, null, 0f, 20f),
            MascotLayer(31, 9, MascotBone.HeadKeylight, MascotBone.Head, 0f, 20f),
            MascotLayer(25, 10, MascotBone.EyeR, null, 0f, 20f),
            MascotLayer(26, 10, MascotBone.EyeR, null, 0f, 20f),
            MascotLayer(27, 10, MascotBone.EyeR, null, 0f, 20f),
        ),
    )
}
