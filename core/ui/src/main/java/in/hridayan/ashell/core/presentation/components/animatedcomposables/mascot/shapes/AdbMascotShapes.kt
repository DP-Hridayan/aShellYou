package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotShape

internal object AdbMascotShapes {
    val all: List<MascotShape> by lazy {
        val combined = AdbMascotCoreShapes + AdbMascotFxShapes
        val ordered = arrayOfNulls<MascotShape>(combined.size)
        for ((index, shape) in combined) {
            ordered[index] = shape
        }
        ordered.mapIndexed { index, shape ->
            requireNotNull(shape) { "Missing mascot shape for index $index" }
        }
    }
}
