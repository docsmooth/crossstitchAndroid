package com.docsmooth.thumbstitch.rendering

internal data class BoardViewport(val zoom: Float = 1f, val panX: Float = 0f, val panY: Float = 0f) {
    fun bounded(
        layout: BoardLayout, columns: Int, rows: Int, width: Float, height: Float, padding: Float,
    ): BoardViewport {
        val boundedZoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        fun boundedPan(pan: Float, origin: Float, boardSize: Float, viewportSize: Float): Float {
            val margin = padding.coerceAtMost(viewportSize / 2f)
            val newOrigin = if (boardSize <= viewportSize - 2f * margin) {
                (viewportSize - boardSize) / 2f
            } else {
                (origin + pan).coerceIn(viewportSize - margin - boardSize, margin)
            }
            return newOrigin - origin
        }
        return BoardViewport(
            boundedZoom,
            boundedPan(panX, layout.left, columns * layout.cellSize * boundedZoom, width),
            boundedPan(panY, layout.top, rows * layout.cellSize * boundedZoom, height),
        )
    }

    fun navigate(
        layout: BoardLayout,
        columns: Int,
        rows: Int,
        width: Float,
        height: Float,
        padding: Float,
        centroid: ScreenPoint,
        pan: ScreenPoint,
        zoomChange: Float,
    ): BoardViewport {
        val current = bounded(layout, columns, rows, width, height, padding)
        val newZoom = (current.zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val ratio = newZoom / current.zoom
        return BoardViewport(
            zoom = newZoom,
            panX = centroid.x + pan.x - (centroid.x - layout.left - current.panX) * ratio - layout.left,
            panY = centroid.y + pan.y - (centroid.y - layout.top - current.panY) * ratio - layout.top,
        ).bounded(layout, columns, rows, width, height, padding)
    }

    fun transform(layout: BoardLayout, columns: Int, rows: Int): BoardTransform =
        BoardTransform(layout, columns, rows, zoom, panX, panY)

    private companion object {
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 8f
    }
}
