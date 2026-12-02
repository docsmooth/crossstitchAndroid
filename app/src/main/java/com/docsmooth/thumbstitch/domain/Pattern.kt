package com.docsmooth.thumbstitch.domain

data class PatternColor(val id: String, val name: String, val argb: Long)

class PatternRow internal constructor(private val runs: IntArray) {
    fun forEachRun(action: (startColumn: Int, length: Int, colorIndex: Int) -> Unit) {
        var start = 0
        for (i in runs.indices step 2) {
            val length = runs[i + 1]
            action(start, length, runs[i])
            start += length
        }
    }

    fun colorIndexAt(column: Int): Int {
        require(column >= 0)
        var end = 0
        for (i in runs.indices step 2) {
            end += runs[i + 1]
            if (column < end) return runs[i]
        }
        throw IndexOutOfBoundsException("Column $column is outside the row")
    }
}

data class Pattern(
    val id: String,
    val revision: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val palette: List<PatternColor>,
    val rows: List<PatternRow>,
) {
    fun usedColorIndices(): Set<Int> {
        val indices = mutableSetOf<Int>()
        rows.forEach { row -> row.forEachRun { _, _, index -> indices.add(index) } }
        return indices
    }

    fun targetColorAt(position: CellPosition): PatternColor? {
        requireContains(position)
        val index = rows[position.row].colorIndexAt(position.column)
        if (index == 0) return null
        return requireNotNull(palette.find { it.id == index.toString() }) {
            "No palette color for index $index"
        }
    }

    internal fun requireContains(position: CellPosition) {
        require(position.row in 0 until height && position.column in 0 until width) {
            "Cell $position is outside pattern $id ($width x $height)"
        }
    }
}
