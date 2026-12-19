package com.docsmooth.thumbstitch.persistence

import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.GridIntersection
import com.docsmooth.thumbstitch.domain.LongStitch
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchCellProgress
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.io.Reader
import java.io.Writer

object ProgressCodec {
    fun write(state: SavedProgress, output: Writer) {
        validateSelection(state.progress.pattern, state.selectedColorId)
        val json = JsonWriter(output)
        json.beginObject()
        json.name("schemaVersion").value(2)
        json.name("patternId").value(state.progress.patternId)
        json.name("patternRevision").value(state.progress.patternRevision)
        json.name("selectedColorId").value(state.selectedColorId)
        json.name("cells").beginArray()
        state.progress.cells.entries.sortedWith(compareBy({ it.key.row }, { it.key.column })).forEach { (position, cell) ->
            json.beginObject()
            json.name("row").value(position.row)
            json.name("column").value(position.column)
            json.name("colorId").value(cell.colorId)
            json.name("connections").beginArray()
            cell.connections.sortedBy { it.ordinal }.forEach { json.value(it.name) }
            json.endArray()
            json.endObject()
        }
        json.endArray()
        json.name("longStitches").beginArray()
        state.progress.longStitches.sortedWith(
            compareBy({ it.start.row }, { it.start.column }, { it.end.row }, { it.end.column }, { it.colorId }),
        ).forEach { stitch ->
            json.beginObject()
            json.name("startRow").value(stitch.start.row)
            json.name("startColumn").value(stitch.start.column)
            json.name("endRow").value(stitch.end.row)
            json.name("endColumn").value(stitch.end.column)
            json.name("colorId").value(stitch.colorId)
            json.endObject()
        }
        json.endArray()
        json.endObject()
        json.flush()
    }

    fun read(pattern: Pattern, input: Reader): SavedProgress {
        try {
            val json = JsonReader(input).apply { strictness = Strictness.STRICT }
            var schema: Int? = null
            var id: String? = null
            var revision: Int? = null
            var selected: String? = null
            var hasSelection = false
            var cells: Map<CellPosition, StitchCellProgress>? = null
            var longStitches: Set<LongStitch>? = null
            json.fields { field ->
                when (field) {
                    "schemaVersion" -> schema = json.integer()
                    "patternId" -> id = json.string()
                    "patternRevision" -> revision = json.integer()
                    "selectedColorId" -> {
                        hasSelection = true
                        selected = if (json.peek() == JsonToken.NULL) { json.nextNull(); null } else json.string()
                    }
                    "cells" -> cells = readCells(json, pattern)
                    "longStitches" -> longStitches = readLongStitches(json)
                    else -> invalid("Unknown field: $field")
                }
            }
            if (json.peek() != JsonToken.END_DOCUMENT) invalid("Trailing content")
            if (schema != 1 && schema != 2) invalid("Unsupported or missing schemaVersion: $schema")
            if (schema == 1 && longStitches != null) invalid("Unexpected longStitches in schema version 1")
            if (schema == 2 && longStitches == null) invalid("Missing longStitches")
            if (id != pattern.id || revision != pattern.revision) invalid("Pattern identity or revision does not match")
            if (!hasSelection) invalid("Missing selectedColorId")
            validateSelection(pattern, selected)
            return SavedProgress(
                PatternProgress(pattern, cells = cells ?: invalid("Missing cells"), longStitches = longStitches ?: emptySet()),
                selected,
            )
        } catch (e: InvalidProgressException) {
            throw e
        } catch (e: Exception) {
            throw InvalidProgressException("Invalid progress: ${e.message}", e)
        }
    }

    private fun readLongStitches(json: JsonReader): Set<LongStitch> {
        val stitches = mutableSetOf<LongStitch>()
        json.beginArray()
        while (json.hasNext()) {
            var startRow: Int? = null
            var startColumn: Int? = null
            var endRow: Int? = null
            var endColumn: Int? = null
            var color: String? = null
            json.fields { field ->
                when (field) {
                    "startRow" -> startRow = json.integer()
                    "startColumn" -> startColumn = json.integer()
                    "endRow" -> endRow = json.integer()
                    "endColumn" -> endColumn = json.integer()
                    "colorId" -> color = json.string()
                    else -> invalid("Unknown long stitch field: $field")
                }
            }
            val stitch = LongStitch.between(
                GridIntersection(startRow ?: invalid("Missing startRow"), startColumn ?: invalid("Missing startColumn")),
                GridIntersection(endRow ?: invalid("Missing endRow"), endColumn ?: invalid("Missing endColumn")),
                color ?: invalid("Missing colorId"),
            )
            if (!stitches.add(stitch)) invalid("Duplicate long stitch")
        }
        json.endArray()
        return stitches
    }

    private fun readCells(json: JsonReader, pattern: Pattern): Map<CellPosition, StitchCellProgress> {
        val cells = mutableMapOf<CellPosition, StitchCellProgress>()
        json.beginArray()
        while (json.hasNext()) {
            if (cells.size >= pattern.width.toLong() * pattern.height) invalid("Too many cells")
            var row: Int? = null
            var column: Int? = null
            var color: String? = null
            var connections: Set<StitchConnection>? = null
            json.fields { field ->
                when (field) {
                    "row" -> row = json.integer()
                    "column" -> column = json.integer()
                    "colorId" -> color = json.string()
                    "connections" -> {
                        val values = mutableSetOf<StitchConnection>()
                        json.beginArray()
                        while (json.hasNext()) {
                            val name = json.string()
                            val connection = StitchConnection.entries.firstOrNull { it.name == name }
                                ?: invalid("Unknown connection: $name")
                            if (!values.add(connection)) invalid("Duplicate connection: $name")
                        }
                        json.endArray()
                        connections = values
                    }
                    else -> invalid("Unknown cell field: $field")
                }
            }
            val position = CellPosition(row ?: invalid("Missing row"), column ?: invalid("Missing column"))
            val cell = StitchCellProgress(color ?: invalid("Missing colorId"), connections ?: invalid("Missing connections"))
            if (cells.put(position, cell) != null) invalid("Duplicate cell: $position")
        }
        json.endArray()
        return cells
    }

    private fun validateSelection(pattern: Pattern, selected: String?) {
        if (selected != null && pattern.palette.none { it.id == selected }) invalid("Unknown selected color: $selected")
    }

    private inline fun JsonReader.fields(read: (String) -> Unit) {
        val seen = mutableSetOf<String>()
        beginObject()
        while (hasNext()) {
            val field = nextName()
            if (!seen.add(field)) invalid("Duplicate field: $field")
            read(field)
        }
        endObject()
    }

    private fun JsonReader.string(): String {
        if (peek() != JsonToken.STRING) invalid("Expected string")
        return nextString()
    }

    private fun JsonReader.integer(): Int {
        if (peek() != JsonToken.NUMBER) invalid("Expected integer")
        val value = nextString()
        if (!Regex("0|[1-9][0-9]*").matches(value)) invalid("Expected nonnegative integer")
        return value.toIntOrNull() ?: invalid("Integer is too large")
    }

    private fun invalid(message: String): Nothing = throw InvalidProgressException(message)
}
