package com.docsmooth.thumbstitch.persistence

import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.PatternRow
import com.docsmooth.thumbstitch.domain.StitchConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class LocalProgressRepositoryTest {
    private val pattern = Pattern(
        "test", 2, "Test", 2, 2,
        listOf(PatternColor("1", "Red", 0), PatternColor("2", "Blue", 0)),
        listOf(PatternRow(intArrayOf(1, 2)), PatternRow(intArrayOf(0, 2))),
    )

    @Test
    fun workingProjectAndIndependentCheckpointsRoundTrip() {
        val directory = createTempDir("thumbstitch-project-test")
        try {
            val repository = LocalProgressRepository(directory)
            val initial = SavedProgress(PatternProgress(pattern), "1")
            val project = repository.createProject(pattern, "My project", initial)
            val projectState = initial.copy(
                metadata = SaveMetadata(
                    projectId = project.projectId,
                    displayName = "My project",
                    createdAtMillis = project.createdAtMillis,
                    updatedAtMillis = project.updatedAtMillis,
                ),
            )

            val checkpointState = projectState.copy(
                progress = initial.progress.withStitch(
                    CellPosition(0, 0),
                    StitchConnection.SLASH,
                    "1",
                ),
            )
            val checkpoint = repository.createCheckpoint(project.projectId, "Before edit", checkpointState)

            val changed = checkpointState.copy(
                progress = checkpointState.progress.withStitch(
                    CellPosition(0, 1),
                    StitchConnection.BACKSLASH,
                    "2",
                ),
            )
            repository.saveProject(project.projectId, changed)

            assertEquals(listOf(checkpoint.checkpointId), repository.listCheckpoints(project.projectId).map { it.checkpointId })
            val (restored, recovery) = repository.restoreCheckpoint(project.projectId, checkpoint.checkpointId, pattern)
            assertEquals(checkpointState.progress.cells, restored.progress.cells)
            assertEquals(
                com.docsmooth.thumbstitch.domain.CheckpointKind.RECOVERY,
                repository.listCheckpoints(project.projectId).single { it.checkpointId == recovery.checkpointId }.checkpointKind,
            )
            assertFalse(repository.loadProject(project.projectId, pattern).progress.cells.containsKey(CellPosition(0, 1)))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun legacyMigrationPreservesOriginalAndCannotOverwriteCorruptSave() {
        val directory = createTempDir("thumbstitch-migration-test")
        try {
            val repository = LocalProgressRepository(directory)
            val legacy = """{"schemaVersion":1,"patternId":"test","patternRevision":2,"selectedColorId":"1","cells":[]}"""
            assertNull(repository.load(pattern))

            val digest = MessageDigest.getInstance("SHA-256").digest(pattern.id.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            val actualFile = directory.resolve("progress-$digest-2.json")
            actualFile.writeText(legacy)
            val migrated = repository.load(pattern)!!
            assertEquals(SaveMetadata.UNKNOWN, migrated.metadata)
            assertTrue(directory.listFiles()!!.any { it.name.endsWith(".legacy-v1") })
            assertThrows(InvalidProgressException::class.java) {
                actualFile.writeText("""{"schemaVersion":4,"patternId":"test","patternRevision":2}""")
                repository.load(pattern)
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
