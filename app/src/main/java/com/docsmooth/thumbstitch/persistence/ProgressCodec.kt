package com.docsmooth.thumbstitch.persistence

import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.GridIntersection
import com.docsmooth.thumbstitch.domain.LongStitch
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchCellProgress
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.ProjectSettings
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.AutosaveMilestone
import com.docsmooth.thumbstitch.domain.CheckpointKind
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.io.Reader
import java.io.Writer

object ProgressCodec {
    const val CURRENT_SCHEMA_VERSION = 3

    fun write(state: SavedProgress, output: Writer) {
        validateSelection(state.progress.pattern, state.selectedColorId)
        val json = JsonWriter(output)
        json.beginObject()
        json.name("schemaVersion").value(CURRENT_SCHEMA_VERSION)
        json.name("patternId").value(state.progress.patternId)
        json.name("patternRevision").value(state.progress.patternRevision)
        json.name("projectId").value(state.metadata.projectId)
        json.name("checkpointId").value(state.metadata.checkpointId)
        json.name("displayName").value(state.metadata.displayName)
        if (state.metadata.createdAtMillis == null) json.name("createdAtMillis").nullValue()
        else json.name("createdAtMillis").value(state.metadata.createdAtMillis)
        if (state.metadata.updatedAtMillis == null) json.name("updatedAtMillis").nullValue()
        else json.name("updatedAtMillis").value(state.metadata.updatedAtMillis)
        if (state.metadata.recoveryWarning == null) json.name("recoveryWarning").nullValue()
        else json.name("recoveryWarning").value(state.metadata.recoveryWarning)
        json.name("selectedColorId").value(state.selectedColorId)
        json.name("acceptancePolicy").value(state.settings?.acceptancePolicy?.name ?: state.acceptancePolicy?.name)
        json.name("gameplayMode").value(state.settings?.gameplayMode?.name ?: state.gameplayMode)
        if (state.settings == null) json.name("settings").nullValue()
        else writeSettings(json, state.settings)
        if (state.saveSequence == null) json.name("saveSequence").nullValue()
        else json.name("saveSequence").value(state.saveSequence)
        json.name("checkpointKind").value(state.checkpointKind?.name)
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

    private fun writeSettings(json: JsonWriter, settings: ProjectSettings) {
        json.name("settings").beginObject()
        json.name("acceptancePolicy").value(settings.acceptancePolicy.name)
        json.name("gameplayMode").value(settings.gameplayMode.name)
        json.name("autosaveMilestone").value(settings.autosaveMilestone.name)
        json.name("cornerTolerance").value(settings.cornerTolerance.toDouble())
        json.name("minimumTraversal").value(settings.minimumTraversal.toDouble())
        json.name("snapDistance").value(settings.snapDistance.toDouble())
        json.name("allowedConnections").beginArray()
        settings.allowedConnections.sortedBy { it.ordinal }.forEach { json.value(it.name) }
        json.endArray()
        json.name("protectCompletedCells").value(settings.protectCompletedCells)
        json.name("removerMinimumTraversal").value(settings.removerMinimumTraversal.toDouble())
        json.name("removeOnePerStroke").value(settings.removeOnePerStroke)
        json.name("perpAngleTolerance").value(settings.perpAngleTolerance.toDouble())
        json.name("hapticsEnabled").value(settings.hapticsEnabled)
        if (settings.hapticsPerStitch != ProjectSettings.DEFAULT_HAPTICS_PER_STITCH) {
            json.name("hapticsPerStitch").value(settings.hapticsPerStitch)
        }
        if (settings.hapticsPerRow != ProjectSettings.DEFAULT_HAPTICS_PER_ROW) {
            json.name("hapticsPerRow").value(settings.hapticsPerRow)
        }
        json.name("soundEnabled").value(settings.soundEnabled)
        json.name("guideOpacity").value(settings.guideOpacity.toDouble())
        json.name("gridVisible").value(settings.gridVisible)
        json.name("splitScreenPatternHeight").value(settings.splitScreenPatternHeight.toDouble())
        json.endObject()
    }

    fun read(pattern: Pattern, input: Reader): SavedProgress {
        try {
            val json = JsonReader(input).apply { strictness = Strictness.STRICT }
            var schema: Int? = null
            var id: String? = null
            var revision: Int? = null
            var projectId: String? = null
            var checkpointId: String? = null
            var displayName: String? = null
            var createdAtMillis: Long? = null
            var updatedAtMillis: Long? = null
            var recoveryWarning: String? = null
            var selected: String? = null
            var hasSelection = false
            var hasProjectId = false
            var hasCheckpointId = false
            var hasDisplayName = false
            var hasCreatedAtMillis = false
            var hasUpdatedAtMillis = false
            var hasRecoveryWarning = false
            var acceptancePolicy: StitchAcceptancePolicy? = null
            var hasAcceptancePolicy = false
            var gameplayMode: String? = null
            var hasGameplayMode = false
            var settings: ProjectSettings? = null
            var hasSettings = false
            var saveSequence: Long? = null
            var hasSaveSequence = false
            var checkpointKind: CheckpointKind? = null
            var hasCheckpointKind = false
            var cells: Map<CellPosition, StitchCellProgress>? = null
            var longStitches: Set<LongStitch>? = null
            json.fields { field ->
                when (field) {
                    "schemaVersion" -> schema = json.integer()
                    "patternId" -> id = json.string()
                    "patternRevision" -> revision = json.integer()
                    "projectId" -> {
                        hasProjectId = true
                        projectId = json.nullableString()
                    }
                    "checkpointId" -> {
                        hasCheckpointId = true
                        checkpointId = json.nullableString()
                    }
                    "displayName" -> {
                        hasDisplayName = true
                        displayName = json.nullableString()
                    }
                    "createdAtMillis" -> {
                        hasCreatedAtMillis = true
                        createdAtMillis = json.nullableLong()
                    }
                    "updatedAtMillis" -> {
                        hasUpdatedAtMillis = true
                        updatedAtMillis = json.nullableLong()
                    }
                    "recoveryWarning" -> {
                        hasRecoveryWarning = true
                        recoveryWarning = json.nullableString()
                    }
                    "selectedColorId" -> {
                        hasSelection = true
                        selected = if (json.peek() == JsonToken.NULL) { json.nextNull(); null } else json.string()
                    }
                    "acceptancePolicy" -> {
                        hasAcceptancePolicy = true
                        acceptancePolicy = json.nullableString()?.let { name ->
                            StitchAcceptancePolicy.entries.firstOrNull { it.name == name }
                                ?: invalid("Unknown acceptancePolicy: $name")
                        }
                    }
                    "gameplayMode" -> {
                        hasGameplayMode = true
                        gameplayMode = json.nullableString()
                    }
                    "settings" -> {
                        hasSettings = true
                        settings = if (json.peek() == JsonToken.NULL) { json.nextNull(); null } else readSettings(json)
                    }
                    "saveSequence" -> {
                        hasSaveSequence = true
                        saveSequence = json.nullableLong()
                    }
                    "checkpointKind" -> {
                        hasCheckpointKind = true
                        checkpointKind = json.nullableString()?.let { name ->
                            CheckpointKind.entries.firstOrNull { it.name == name }
                                ?: invalid("Unknown checkpointKind: $name")
                        }
                    }
                    "cells" -> cells = readCells(json, pattern)
                    "longStitches" -> longStitches = readLongStitches(json)
                    else -> invalid("Unknown field: $field")
                }
            }
            if (json.peek() != JsonToken.END_DOCUMENT) invalid("Trailing content")
            if (schema !in setOf(1, 2, 3)) invalid("Unsupported or missing schemaVersion: $schema")
            if (schema == 1 && longStitches != null) invalid("Unexpected longStitches in schema version 1")
            if (schema == 1 && (hasProjectId || hasCheckpointId || hasDisplayName || hasCreatedAtMillis ||
                    hasUpdatedAtMillis || hasRecoveryWarning || hasAcceptancePolicy || hasGameplayMode || hasSettings ||
                    hasSaveSequence || hasCheckpointKind)) {
                invalid("Unexpected project metadata in schema version 1")
            }
            if ((schema == 2 || schema == 3) && longStitches == null) invalid("Missing longStitches")
            if (schema == 2 && (hasProjectId || hasCheckpointId || hasDisplayName || hasCreatedAtMillis ||
                    hasUpdatedAtMillis || hasRecoveryWarning || hasAcceptancePolicy || hasGameplayMode || hasSettings ||
                    hasSaveSequence || hasCheckpointKind)) {
                invalid("Unexpected project metadata in schema version 2")
            }
            if (schema == 3 && (!hasProjectId || !hasCheckpointId || !hasDisplayName ||
                    !hasCreatedAtMillis || !hasUpdatedAtMillis || !hasRecoveryWarning || !hasAcceptancePolicy || !hasGameplayMode ||
                    !hasSettings || !hasSaveSequence || !hasCheckpointKind)) {
                invalid("Missing schema version 3 project metadata")
            }
            if (schema == 3 && settings != null &&
                (acceptancePolicy != settings.acceptancePolicy ||
                    gameplayMode != settings.gameplayMode.name)
            ) {
                invalid("Acceptance policy or gameplay mode conflicts with settings")
            }
            if (id != pattern.id || revision != pattern.revision) invalid("Pattern identity or revision does not match")
            if (!hasSelection) invalid("Missing selectedColorId")
            validateSelection(pattern, selected)
            return SavedProgress(
                PatternProgress(pattern, cells = cells ?: invalid("Missing cells"), longStitches = longStitches ?: emptySet()),
                selected,
                if (schema == 3) SaveMetadata(projectId, checkpointId, displayName, createdAtMillis, updatedAtMillis, recoveryWarning)
                else SaveMetadata.UNKNOWN,
                if (schema == 3) acceptancePolicy else null,
                if (schema == 3) gameplayMode else null,
                if (schema == 3) settings else null,
                if (schema == 3) saveSequence else null,
                if (schema == 3) checkpointKind else null,
            )
        } catch (e: InvalidProgressException) {
            throw e
        } catch (e: Exception) {
            throw InvalidProgressException("Invalid progress: ${e.message}", e)
        }
    }

    private fun readSettings(json: JsonReader): ProjectSettings {
        var acceptancePolicy: StitchAcceptancePolicy? = null
        var gameplayMode: GameplayMode? = null
        var autosaveMilestone: AutosaveMilestone? = null
        var cornerTolerance: Float? = null
        var minimumTraversal: Float? = null
        var snapDistance: Float? = null
        var allowedConnections: Set<StitchConnection>? = null
        var protectCompletedCells: Boolean? = null
        var removerMinimumTraversal: Float? = null
        var removeOnePerStroke: Boolean? = null
        var perpAngleTolerance: Float? = null
        var hapticsEnabled: Boolean? = null
        var hapticsPerStitch = ProjectSettings.DEFAULT_HAPTICS_PER_STITCH
        var hapticsPerRow = ProjectSettings.DEFAULT_HAPTICS_PER_ROW
        var soundEnabled: Boolean? = null
        var guideOpacity: Float? = null
        var gridVisible: Boolean? = null
        var splitScreenPatternHeight: Float? = null
        json.fields { field ->
            when (field) {
                "acceptancePolicy" -> {
                    val name = json.string()
                    acceptancePolicy = StitchAcceptancePolicy.entries.firstOrNull { it.name == name }
                        ?: invalid("Unknown acceptancePolicy: $name")
                }
                "gameplayMode" -> {
                    val name = json.string()
                    gameplayMode = GameplayMode.entries.firstOrNull { it.name == name }
                        ?: invalid("Unknown gameplayMode: $name")
                }
                "autosaveMilestone" -> {
                    val name = json.string()
                    autosaveMilestone = AutosaveMilestone.entries.firstOrNull { it.name == name }
                        ?: invalid("Unknown autosaveMilestone: $name")
                }
                "cornerTolerance" -> cornerTolerance = json.float()
                "minimumTraversal" -> minimumTraversal = json.float()
                "snapDistance" -> snapDistance = json.float()
                "allowedConnections" -> {
                    val values = mutableSetOf<StitchConnection>()
                    json.beginArray()
                    while (json.hasNext()) {
                        val name = json.string()
                        val connection = StitchConnection.entries.firstOrNull { it.name == name }
                            ?: invalid("Unknown connection: $name")
                        if (!values.add(connection)) invalid("Duplicate connection: $name")
                    }
                    json.endArray()
                    allowedConnections = values
                }
                "protectCompletedCells" -> protectCompletedCells = json.boolean()
                "removerMinimumTraversal" -> removerMinimumTraversal = json.float()
                "removeOnePerStroke" -> removeOnePerStroke = json.boolean()
                "perpAngleTolerance" -> perpAngleTolerance = json.float()
                "hapticsEnabled" -> hapticsEnabled = json.boolean()
                "hapticsPerStitch" -> hapticsPerStitch = json.boolean()
                "hapticsPerRow" -> hapticsPerRow = json.boolean()
                "soundEnabled" -> soundEnabled = json.boolean()
                "guideOpacity" -> guideOpacity = json.float()
                "gridVisible" -> gridVisible = json.boolean()
                "splitScreenPatternHeight" -> splitScreenPatternHeight = json.float()
                else -> invalid("Unknown settings field: $field")
            }
        }
        return ProjectSettings(
            acceptancePolicy ?: invalid("Missing acceptancePolicy"),
            gameplayMode ?: invalid("Missing gameplayMode"),
            autosaveMilestone ?: invalid("Missing autosaveMilestone"),
            cornerTolerance ?: invalid("Missing cornerTolerance"),
            minimumTraversal ?: invalid("Missing minimumTraversal"),
            snapDistance ?: invalid("Missing snapDistance"),
            allowedConnections ?: invalid("Missing allowedConnections"),
            protectCompletedCells ?: invalid("Missing protectCompletedCells"),
            removerMinimumTraversal ?: invalid("Missing removerMinimumTraversal"),
            removeOnePerStroke ?: invalid("Missing removeOnePerStroke"),
            perpAngleTolerance ?: invalid("Missing perpAngleTolerance"),
            hapticsEnabled ?: invalid("Missing hapticsEnabled"),
            soundEnabled ?: invalid("Missing soundEnabled"),
            guideOpacity ?: invalid("Missing guideOpacity"),
            gridVisible ?: invalid("Missing gridVisible"),
            splitScreenPatternHeight ?: invalid("Missing splitScreenPatternHeight"),
            hapticsPerStitch = hapticsPerStitch,
            hapticsPerRow = hapticsPerRow,
        )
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

    private fun JsonReader.nullableString(): String? {
        if (peek() == JsonToken.NULL) {
            nextNull()
            return null
        }
        return string()
    }

    private fun JsonReader.nullableLong(): Long? {
        if (peek() == JsonToken.NULL) {
            nextNull()
            return null
        }
        if (peek() != JsonToken.NUMBER) invalid("Expected integer")
        val value = nextString()
        if (!Regex("0|[1-9][0-9]*").matches(value)) invalid("Expected nonnegative integer")
        return value.toLongOrNull() ?: invalid("Integer is too large")
    }

    private fun JsonReader.integer(): Int {
        if (peek() != JsonToken.NUMBER) invalid("Expected integer")
        val value = nextString()
        if (!Regex("0|[1-9][0-9]*").matches(value)) invalid("Expected nonnegative integer")
        return value.toIntOrNull() ?: invalid("Integer is too large")
    }

    private fun JsonReader.float(): Float {
        if (peek() != JsonToken.NUMBER) invalid("Expected number")
        return nextDouble().toFloat().also {
            if (!it.isFinite()) invalid("Number must be finite")
        }
    }

    private fun JsonReader.boolean(): Boolean {
        if (peek() != JsonToken.BOOLEAN) invalid("Expected boolean")
        return nextBoolean()
    }

    private fun invalid(message: String): Nothing = throw InvalidProgressException(message)
}
