package com.docsmooth.thumbstitch.persistence

import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.AutosaveMilestone
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.GridIntersection
import com.docsmooth.thumbstitch.domain.LongStitch
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.PatternRow
import com.docsmooth.thumbstitch.domain.ProjectSettings
import com.docsmooth.thumbstitch.domain.StitchCellProgress
import com.docsmooth.thumbstitch.domain.StitchConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.StringReader
import java.io.StringWriter
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy

class ProgressCodecTest {
    private val pattern = Pattern(
        "test", 2, "Test", 2, 2,
        listOf(PatternColor("1", "Red", 0), PatternColor("2", "Blue", 0)),
        listOf(PatternRow(intArrayOf(1, 2)), PatternRow(intArrayOf(0, 2))),
    )

    @Test
    fun legacyFixturesPreserveStitchesAndSelectionWithoutInventingMetadata() {
        val position = CellPosition(0, 0)
        val longStitch = LongStitch.between(GridIntersection(0, 0), GridIntersection(2, 1), "2")
        val fixtures = mapOf<String, Set<LongStitch>>(
            "v1-partial.json" to emptySet(),
            "v2-partial.json" to emptySet(),
            "v2-long-stitch.json" to setOf(longStitch),
        )
        for ((fixture, expectedLongStitches) in fixtures) {
            val state = readFixture(fixture)
            assertEquals(fixture, setOf(position), state.progress.cells.keys)
            val cell = state.progress.cells.getValue(position)
            assertEquals(fixture, "1", cell.colorId)
            assertEquals(fixture, setOf(StitchConnection.SLASH), cell.connections)
            assertEquals(fixture, expectedLongStitches, state.progress.longStitches)
            assertEquals(fixture, "2", state.selectedColorId)
            assertEquals(fixture, SaveMetadata(), state.metadata)
            assertNull(fixture, state.acceptancePolicy)
            assertNull(fixture, state.gameplayMode)
            assertNull(fixture, state.settings)
            assertNull(fixture, state.saveSequence)
            assertNull(fixture, state.checkpointKind)
        }
    }

    @Test
    fun roundTripsPartialProgressAndLongStitches() {
        val old = readFixture("v1-partial.json")
        val progress = old.progress.withLongStitch(GridIntersection(0, 0), GridIntersection(2, 1), "1")
        assertEquals(1, progress.longStitches.size)
        val output = StringWriter()
        ProgressCodec.write(old.copy(progress = progress), output)
        val restored = ProgressCodec.read(pattern, StringReader(output.toString()))
        assertEquals(progress.cells.keys, restored.progress.cells.keys)
        val position = CellPosition(0, 0)
        val originalCell = progress.cells.getValue(position)
        val restoredCell = restored.progress.cells.getValue(position)
        assertEquals(originalCell.colorId, restoredCell.colorId)
        assertEquals(originalCell.connections, restoredCell.connections)
        assertEquals(progress.longStitches, restored.progress.longStitches)
        assertEquals("2", restored.selectedColorId)
    }

    private fun readFixture(name: String): SavedProgress =
        requireNotNull(javaClass.getResourceAsStream("/progress/$name")) { "Missing fixture: $name" }
            .bufferedReader().use { ProgressCodec.read(pattern, it) }

    @Test
    fun rejectsInvalidLongStitchesAndIncompleteVersionTwoSaves() {
        val stitch = """{"startRow":0,"startColumn":0,"endRow":2,"endColumn":1,"colorId":"1"}"""
        val valid = """{"schemaVersion":2,"patternId":"test","patternRevision":2,"selectedColorId":null,"cells":[],"longStitches":[$stitch]}"""
        val invalid = listOf(
            valid.replace(""","longStitches":[$stitch]""", ""),
            valid.replace(""""endRow":2""", """"endRow":3"""),
            valid.replace(""""endRow":2""", """"endRow":1"""),
            valid.replace(""""colorId":"1"""", """"colorId":"missing""""),
            valid.replace(stitch, "$stitch,$stitch"),
            valid.replace(""""schemaVersion":2""", """"schemaVersion":1"""),
        )
        invalid.forEach { json ->
            assertThrows(json, InvalidProgressException::class.java) {
                ProgressCodec.read(pattern, StringReader(json))
            }
        }
    }

    @Test
    fun roundTripPreservesAllConnectionsColorsAndFabricSelection() {
        val cells = mapOf(
            CellPosition(1, 0) to StitchCellProgress("2", StitchConnection.entries.toSet()),
            CellPosition(0, 1) to StitchCellProgress("1", setOf(StitchConnection.SLASH)),
        )
        val state = SavedProgress(PatternProgress(pattern, cells = cells), null)
        val output = StringWriter()
        ProgressCodec.write(state, output)
        val restored = ProgressCodec.read(pattern, StringReader(output.toString()))
        assertNull(restored.selectedColorId)
        assertEquals(cells.keys, restored.progress.cells.keys)
        for ((position, cell) in cells) {
            assertEquals(cell.colorId, restored.progress.cells[position]?.colorId)
            assertEquals(cell.connections, restored.progress.cells[position]?.connections)
        }
    }

    @Test
    fun emptyProgressAndSelectedColorRoundTrip() {
        val output = StringWriter()
        ProgressCodec.write(SavedProgress(PatternProgress(pattern), "2"), output)
        val restored = ProgressCodec.read(pattern, StringReader(output.toString()))
        assertEquals("2", restored.selectedColorId)
        assertEquals(emptyMap<CellPosition, StitchCellProgress>(), restored.progress.cells)
    }

    @Test
    fun savesWhenOneColorIsCompleteInARowWithoutWaitingForOtherColors() {
        val rowPattern = pattern.copy(
            width = 4,
            height = 1,
            rows = listOf(PatternRow(intArrayOf(1, 2, 2, 2))),
        )
        val saved = mutableListOf<SavedProgress>()
        val repository = object : ProgressRepository {
            override fun load(pattern: Pattern): SavedProgress? = saved.lastOrNull()
            override fun save(state: SavedProgress) { saved.add(state) }
            override fun replaceUnvalidated(state: SavedProgress, confirmation: SaveReplacementConfirmation) {
                throw UnsupportedOperationException()
            }
        }
        var state = SavedProgress(PatternProgress(rowPattern), "1")
        for (column in 0..1) {
            for (connection in listOf(StitchConnection.SLASH, StitchConnection.BACKSLASH)) {
                val updated = state.copy(progress = state.progress.withStitch(CellPosition(0, column), connection, "1"))
                repository.saveIfChanged(state, updated)
                state = updated
            }
        }
        assertEquals(4, saved.size)
        val restored = repository.load(rowPattern)!!
        assertEquals(2, restored.progress.completedCellCount)
        assertNull(restored.progress.cells[CellPosition(0, 2)])
        repository.saveIfChanged(state, state)
        assertEquals(4, saved.size)
    }

    @Test
    fun rejectsInvalidOrIncompatibleSaves() {
        val cell = """{"row":0,"column":1,"colorId":"1","connections":["SLASH"]}"""
        val valid = """{"schemaVersion":1,"patternId":"test","patternRevision":2,"selectedColorId":null,"cells":[$cell]}"""
        val invalid = listOf(
            valid.replace(""""schemaVersion":1""", """"schemaVersion":3"""),
            valid.replace(""""patternId":"test"""", """"patternId":"other""""),
            valid.replace(""""patternRevision":2""", """"patternRevision":1"""),
            valid.replace(""""selectedColorId":null""", """"selectedColorId":"missing""""),
            valid.replace(""""selectedColorId":null,""", ""),
            valid.replace(""""column":1""", """"column":2"""),
            valid.replace(""""colorId":"1"""", """"colorId":"missing""""),
            valid.replace(""""SLASH"""", """"UNKNOWN""""),
            valid.replace(""""SLASH"""", """"SLASH","SLASH""""),
            valid.replace(""""SLASH"""", ""),
            valid.replace(cell, "$cell,$cell"),
            valid.replace(""""schemaVersion":1""", """"schemaVersion":1,"schemaVersion":1"""),
            valid.replace(""""schemaVersion":1""", """"schemaVersion":1,"extra":0"""),
            "$valid {}",
            valid.dropLast(1),
        )
        invalid.forEach { json ->
            assertThrows(json, InvalidProgressException::class.java) {
                ProgressCodec.read(pattern, StringReader(json))
            }
        }
    }

    @Test
    fun v3RoundTripsProjectMetadata() {
        val metadata = SaveMetadata(
            projectId = "project-1",
            checkpointId = null,
            displayName = "Heart checkpoint",
            createdAtMillis = 100,
            updatedAtMillis = 200,
        )
        val state = SavedProgress(
            PatternProgress(pattern),
            "1",
            metadata,
            StitchAcceptancePolicy.STRICT_ASSIST,
            "SPLIT_SCREEN_EMOJI_KEY",
        )
        val output = StringWriter()
        ProgressCodec.write(state, output)
        val restored = ProgressCodec.read(pattern, StringReader(output.toString()))
        assertEquals(metadata, restored.metadata)
        assertEquals(StitchAcceptancePolicy.STRICT_ASSIST, restored.acceptancePolicy)
        assertEquals("SPLIT_SCREEN_EMOJI_KEY", restored.gameplayMode)
    }

    @Test
    fun v3RejectsMissingMetadataAndUnsupportedFutureVersions() {
        val valid = """{"schemaVersion":3,"patternId":"test","patternRevision":2,"projectId":"p","checkpointId":null,"displayName":"Name","createdAtMillis":1,"updatedAtMillis":2,"recoveryWarning":null,"selectedColorId":null,"acceptancePolicy":"FREEFORM","gameplayMode":"FREEFORM","settings":null,"saveSequence":null,"checkpointKind":null,"cells":[],"longStitches":[]}"""
        assertThrows(InvalidProgressException::class.java) {
            ProgressCodec.read(pattern, StringReader(valid.replace("\"projectId\":\"p\",", "")))
        }
        assertThrows(InvalidProgressException::class.java) {
            ProgressCodec.read(pattern, StringReader(valid.replace("\"schemaVersion\":3", "\"schemaVersion\":4")))
        }
    }

    @Test
    fun roundTripsEverySettingsEnumAndRejectsUnknownValues() {
        for (policy in StitchAcceptancePolicy.entries) {
            for (mode in GameplayMode.entries) {
                for (milestone in AutosaveMilestone.entries) {
                    val settings = ProjectSettings(
                        acceptancePolicy = policy,
                        gameplayMode = mode,
                        autosaveMilestone = milestone,
                    )
                    val output = StringWriter()
                    ProgressCodec.write(SavedProgress(PatternProgress(pattern), "1", settings = settings), output)
                    val json = output.toString()
                    assertEquals(settings, ProgressCodec.read(pattern, StringReader(json)).settings)
                    listOf(
                        "\"acceptancePolicy\":\"${policy.name}\"",
                        "\"gameplayMode\":\"${mode.name}\"",
                        "\"autosaveMilestone\":\"${milestone.name}\"",
                    ).forEach { field ->
                        val invalid = json.replace(field, field.substringBefore(':') + ":\"UNKNOWN\"")
                        assertThrows(InvalidProgressException::class.java) {
                            ProgressCodec.read(pattern, StringReader(invalid))
                        }
                    }
                }
            }
        }
    }
}
