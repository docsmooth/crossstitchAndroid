package com.docsmooth.thumbstitch.persistence

import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.CheckpointKind
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.PatternRow
import com.docsmooth.thumbstitch.domain.ProjectSettings
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.StitchConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.io.path.createTempDirectory

class LocalProgressRepositoryTest {
    private val pattern = Pattern(
        "test", 2, "Test", 2, 2,
        listOf(PatternColor("1", "Red", 0), PatternColor("2", "Blue", 0)),
        listOf(PatternRow(intArrayOf(1, 2)), PatternRow(intArrayOf(0, 2))),
    )

    @Test
    fun commitWaitsForLockHeldByAnotherProcess() {
        val directory = createTempDirectory().toFile()
        val workers = Executors.newCachedThreadPool()
        var holder: Process? = null
        try {
            val repo = LocalProgressRepository(directory)
            val project = repo.createProject(pattern, "Project", SavedProgress(PatternProgress(pattern), "1"))
            val initial = repo.loadProject(project.projectId, pattern)
            val helper = ProjectLockHolder::class.java
            val classpath = File(requireNotNull(helper.protectionDomain?.codeSource).location.toURI()).path
            val process = ProcessBuilder(
                File(System.getProperty("java.home"), "bin/java").path,
                "-cp", classpath,
                helper.name, File(directory, ".project-lock").path,
            ).redirectErrorStream(true).start()
            holder = process
            val ready = workers.submit<String> { process.inputStream.bufferedReader().use { it.readLine() } }
            assertEquals("locked", ready.get(10, TimeUnit.SECONDS))

            val entered = CountDownLatch(1)
            val save = workers.submit<SavedProgress> {
                entered.countDown()
                repo.saveProject(project.projectId, initial.copy(selectedColorId = "2"))
            }
            assertTrue(entered.await(10, TimeUnit.SECONDS))
            assertThrows(TimeoutException::class.java) { save.get(250, TimeUnit.MILLISECONDS) }
            process.outputStream.close()
            assertEquals("2", save.get(10, TimeUnit.SECONDS).selectedColorId)
        } finally {
            holder?.destroyForcibly()?.waitFor(10, TimeUnit.SECONDS)
            workers.shutdownNow()
            directory.deleteRecursively()
        }
    }

    @Test
    fun projectSaveRejectsModeChangesButKeepsIndependentDifficultyChanges() {
        val directory = createTempDirectory().toFile()
        try {
            val repository = LocalProgressRepository(directory)
            val settings = ProjectSettings(gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY)
            val initial = SavedProgress(PatternProgress(pattern), "1", settings = settings)
            val project = repository.createProject(pattern, "Gameplay", initial)
            val current = repository.loadProject(project.projectId, pattern)
            val changedMode = current.copy(settings = settings.copy(gameplayMode = GameplayMode.FREEFORM))
            assertThrows(InvalidProgressException::class.java) { repository.saveProject(project.projectId, changedMode) }
            val difficulty = settings.copy(
                acceptancePolicy = StitchAcceptancePolicy.STRICT_ASSIST,
                cornerTolerance = 0.25f,
            )
            repository.saveProject(project.projectId, current.copy(settings = difficulty))
            val reopened = LocalProgressRepository(directory).loadProject(project.projectId, pattern)
            assertEquals(difficulty, reopened.settings)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun restoringHistoricalCheckpointRestoresDifficultyButNotModeAndCanBeRetried() {
        val directory = createTempDirectory().toFile()
        try {
            val repository = LocalProgressRepository(directory)
            val gameplay = ProjectSettings(gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY)
            val initial = SavedProgress(PatternProgress(pattern), "1", settings = gameplay)
            val project = repository.createProject(pattern, "Gameplay", initial)
            val current = repository.loadProject(project.projectId, pattern)
            val historicalSettings = ProjectSettings(
                gameplayMode = GameplayMode.FREEFORM,
                acceptancePolicy = StitchAcceptancePolicy.STRICT_ASSIST,
            )
            val cell = CellPosition(0, 0)
            val checkpoint = repository.createCheckpoint(
                project.projectId, "Old Freeform checkpoint",
                current.copy(
                    settings = historicalSettings,
                    progress = current.progress.withStitch(cell, StitchConnection.SLASH, "1"),
                ),
            )
            val source = directory.listFiles()!!.single { it.name.endsWith("${checkpoint.checkpointId}.json") }
            val sourceBefore = source.readText()
            val (restored, recovery) = repository.restoreCheckpoint(project.projectId, checkpoint.checkpointId, pattern)
            val (retried, retryRecovery) = repository.restoreCheckpoint(project.projectId, checkpoint.checkpointId, pattern)

            assertEquals(historicalSettings.copy(gameplayMode = gameplay.gameplayMode), restored.settings)
            assertEquals(setOf(StitchConnection.SLASH), restored.progress.cells[cell]?.connections)
            assertEquals(restored.saveSequence, retried.saveSequence)
            assertEquals(recovery.checkpointId, retryRecovery.checkpointId)
            assertEquals(sourceBefore, source.readText())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun editorWritesRemainIsolatedBetweenProjectsOfTheSamePattern() {
        val directory = createTempDir("thumbstitch-project-editor-test")
        try {
            val projects = LocalProgressRepository(directory)
            val initial = SavedProgress(PatternProgress(pattern), "1")
            val first = projects.createProject(pattern, "First", initial)
            val second = projects.createProject(pattern, "Second", initial)
            val firstEditor = ProjectProgressRepository(projects, first.projectId)
            val secondEditor = ProjectProgressRepository(projects, second.projectId)
            val changed = firstEditor.load(pattern).copy(
                progress = initial.progress.withStitch(CellPosition(0, 0), StitchConnection.SLASH, "1"),
            )

            firstEditor.save(changed)

            assertTrue(firstEditor.load(pattern).progress.cells.containsKey(CellPosition(0, 0)))
            assertTrue(secondEditor.load(pattern).progress.cells.isEmpty())
            assertEquals("First", firstEditor.load(pattern).metadata.displayName)
            assertEquals("Second", secondEditor.load(pattern).metadata.displayName)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun deletingProjectRemovesItsCheckpointsAndPreventsStaleWrites() {
        val directory = createTempDir("thumbstitch-project-delete-test")
        try {
            val repository = LocalProgressRepository(directory)
            val staleRepository = LocalProgressRepository(directory)
            val initial = SavedProgress(PatternProgress(pattern), "1")
            val deleted = repository.createProject(pattern, "Delete", initial)
            val kept = repository.createProject(pattern, "Keep", initial)
            val deletedState = repository.loadProject(deleted.projectId, pattern)
            val keptState = repository.loadProject(kept.projectId, pattern)
            repository.createCheckpoint(deleted.projectId, "Manual", deletedState, CheckpointKind.MANUAL)
            repository.createCheckpoint(deleted.projectId, "Recovery", deletedState, CheckpointKind.RECOVERY)
            repository.createCheckpoint(kept.projectId, "Keep", keptState)
            val projectFile = directory.listFiles()!!.single { it.name.startsWith("project-") && it.name.contains(deleted.projectId) }
            File(projectFile.path + ".bak").writeText("old backup")
            File(projectFile.path + ".new").writeText("interrupted write")
            File(projectFile.path + ".preserved-123.copy").writeText("preserved copy")
            val unrelated = directory.resolve("unrelated-${deleted.projectId}.txt").apply { writeText("keep") }

            repository.deleteProject(deleted.projectId, pattern)

            assertEquals(listOf(kept.projectId), repository.listProjects().map { it.projectId })
            assertEquals(1, repository.listCheckpoints(kept.projectId).size)
            assertTrue(directory.listFiles()!!.none {
                (it.name.startsWith("project-") || it.name.startsWith("checkpoint-")) &&
                    it.name.contains(deleted.projectId)
            })
            assertTrue(unrelated.exists())
            assertThrows(InvalidProgressException::class.java) {
                staleRepository.saveProject(deleted.projectId, deletedState)
            }
            assertThrows(InvalidProgressException::class.java) {
                staleRepository.createCheckpoint(deleted.projectId, "Late", deletedState)
            }
            assertEquals(1, repository.listProjects().size)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun deletingProjectRejectsAmbiguousArtifactsBeforeRemovingAnything() {
        val directory = createTempDir("thumbstitch-delete-ambiguous-test")
        try {
            val repository = LocalProgressRepository(directory)
            val project = repository.createProject(pattern, "Keep", SavedProgress(PatternProgress(pattern), "1"))
            val state = repository.loadProject(project.projectId, pattern)
            repository.createCheckpoint(project.projectId, "Keep", state)
            val projectFile = directory.listFiles()!!.single { it.name.startsWith("project-") }
            val unknown = File(projectFile.path + ".unknown").apply { writeText("keep") }

            assertThrows(InvalidProgressException::class.java) { repository.deleteProject(project.projectId, pattern) }
            assertThrows(InvalidProgressException::class.java) { repository.deleteProject("../invalid", pattern) }

            assertTrue(unknown.exists())
            assertEquals(project.projectId, repository.loadProject(project.projectId, pattern).metadata.projectId)
            assertEquals(1, repository.listCheckpoints(project.projectId).size)
            assertTrue(unknown.delete())
            val conflicting = directory.resolve("project-${"0".repeat(64)}-1-${project.projectId}.json")
            conflicting.writeText("other project data")
            assertThrows(InvalidProgressException::class.java) { repository.deleteProject(project.projectId, pattern) }
            assertTrue(conflicting.exists())
            assertTrue(projectFile.exists())
            assertEquals(1, repository.listCheckpoints(project.projectId).size)
        } finally {
            directory.deleteRecursively()
        }
    }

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
            assertEquals(checkpointState.progress.cells.keys, restored.progress.cells.keys)
            assertEquals(
                checkpointState.progress.cells[CellPosition(0, 0)]?.connections,
                restored.progress.cells[CellPosition(0, 0)]?.connections,
            )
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
    fun restorePreservesUnsavedAndPersistedWorkAsSeparateRecoveryPoints() {
        val directory = createTempDir("thumbstitch-restore-unsaved-test")
        try {
            val repository = LocalProgressRepository(directory)
            val project = repository.createProject(pattern, "Project", SavedProgress(PatternProgress(pattern), "1"))
            val initial = repository.loadProject(project.projectId, pattern)
            val checkpoint = repository.createCheckpoint(project.projectId, null, initial)
            val persisted = repository.saveProject(project.projectId, initial.copy(
                progress = initial.progress.withStitch(CellPosition(0, 0), StitchConnection.SLASH, "1"),
            ))
            val unsaved = persisted.copy(
                progress = persisted.progress.withStitch(CellPosition(0, 1), StitchConnection.BACKSLASH, "2"),
            )

            val (restored, recovery) = repository.restoreCheckpoint(project.projectId, checkpoint.checkpointId, pattern, unsaved)

            assertTrue(restored.progress.cells.isEmpty())
            val recoveries = repository.listCheckpoints(project.projectId).filter { it.checkpointKind == CheckpointKind.RECOVERY }
            assertEquals(2, recoveries.size)
            val recoveredStates = recoveries.map { summary ->
                val file = directory.listFiles()!!.single { it.name.contains(summary.checkpointId) }
                file.reader().use { ProgressCodec.read(pattern, it) }
            }
            assertTrue(recoveredStates.any { it.progress.cells.keys == unsaved.progress.cells.keys && it.metadata.checkpointId == recovery.checkpointId })
            assertTrue(recoveredStates.any { it.progress.cells.keys == persisted.progress.cells.keys })
            assertEquals(CheckpointKind.MANUAL, repository.listCheckpoints(project.projectId).single { it.checkpointId == checkpoint.checkpointId }.checkpointKind)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun restoreFailureKeepsWorkingStateAndRecoveryCheckpoint() {
        val directory = createTempDir("thumbstitch-restore-failure-test")
        try {
            val repository = LocalProgressRepository(directory)
            val project = repository.createProject(pattern, "Project", SavedProgress(PatternProgress(pattern), "1"))
            val initial = repository.loadProject(project.projectId, pattern)
            val checkpoint = repository.createCheckpoint(project.projectId, null, initial)
            val current = repository.saveProject(project.projectId,
                initial.copy(progress = initial.progress.withStitch(CellPosition(0, 0), StitchConnection.SLASH, "1")),
            )
            val workingFile = directory.listFiles()!!.single { it.name.startsWith("project-") && it.name.endsWith(".json") }
            val original = workingFile.readBytes()
            val failing = failDirectorySync(directory, 3) // Recovery checkpoint, backup, then journal.

            assertThrows(IOException::class.java) {
                failing.restoreCheckpoint(project.projectId, checkpoint.checkpointId, pattern, current)
            }

            assertTrue(original.contentEquals(workingFile.readBytes()))
            assertTrue(repository.loadProject(project.projectId, pattern).progress.cells.containsKey(CellPosition(0, 0)))
            assertEquals(1, repository.listCheckpoints(project.projectId).count { it.checkpointKind == CheckpointKind.RECOVERY })
            assertEquals(1, repository.listCheckpoints(project.projectId).count { it.checkpointKind == CheckpointKind.MANUAL })
            val (restored, recovery) = repository.restoreCheckpoint(project.projectId, checkpoint.checkpointId, pattern, current)
            assertTrue(restored.progress.cells.isEmpty())
            val (retried, retryRecovery) = repository.restoreCheckpoint(project.projectId, checkpoint.checkpointId, pattern)
            assertEquals(recovery, retryRecovery)
            assertEquals(restored.saveSequence, retried.saveSequence)
            assertEquals(1, repository.listCheckpoints(project.projectId).count { it.checkpointKind == CheckpointKind.RECOVERY })
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun failDirectorySync(directory: File, invocation: Int): LocalProgressRepository {
        var syncs = 0
        return LocalProgressRepository(directory, DurableProjectFiles(directory) {
            if (++syncs == invocation) throw IOException("Injected directory sync failure")
            DurableProjectFiles(it).sync()
        })
    }

    @Test
    fun restartDistinguishesFailureBeforeJournalInterruptedWriteAndCompletedRename() {
        for (boundary in 1..3) {
            val directory = createTempDirectory().toFile()
            try {
                val repo = LocalProgressRepository(directory)
                val project = repo.createProject(pattern, "Project", SavedProgress(PatternProgress(pattern), "1"))
                val initial = repo.openProject(project.projectId, pattern)
                val update = initial.copy(selectedColorId = "2")
                val checkpoint = repo.createCheckpoint(project.projectId, "Original", initial)
                val checkpointFile = directory.listFiles()!!.single { it.name.contains(checkpoint.checkpointId) }
                val checkpointBytes = checkpointFile.readBytes()

                assertThrows(IOException::class.java) {
                    failDirectorySync(directory, boundary).saveProject(project.projectId, update)
                }
                val restarted = LocalProgressRepository(directory)
                assertEquals(project.projectId, restarted.lastOpenedProjectId())
                val loaded = restarted.loadProject(project.projectId, pattern)
                assertEquals(if (boundary == 3) "2" else "1", loaded.selectedColorId)
                assertEquals(boundary == 2, loaded.metadata.recoveryWarning != null)
                val retried = restarted.saveProject(project.projectId, update)
                assertEquals("2", retried.selectedColorId)
                assertEquals(1L, retried.saveSequence)
                assertNull(restarted.loadProject(project.projectId, pattern).metadata.recoveryWarning)
                assertTrue(checkpointBytes.contentEquals(checkpointFile.readBytes()))
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun staleEditorCannotOverwriteNewerWorkOrChangeContinueAfterSwitch() {
        val directory = createTempDirectory().toFile()
        try {
            val repo = LocalProgressRepository(directory)
            val other = LocalProgressRepository(directory)
            val empty = SavedProgress(PatternProgress(pattern), "1")
            val first = repo.createProject(pattern, "First", empty)
            val second = repo.createProject(pattern, "Second", empty)
            val stale = repo.openProject(first.projectId, pattern)
            val saved = other.saveProject(first.projectId, stale.copy(selectedColorId = "2"))
            val current = other.openProject(second.projectId, pattern)
            assertThrows(InvalidProgressException::class.java) { repo.saveProject(first.projectId, stale) }
            assertThrows(InvalidProgressException::class.java) { repo.saveProject(first.projectId, current) }

            val restarted = LocalProgressRepository(directory)
            assertEquals(second.projectId, restarted.lastOpenedProjectId())
            assertEquals(saved.saveSequence, restarted.loadProject(first.projectId, pattern).saveSequence)
            assertEquals("2", restarted.loadProject(first.projectId, pattern).selectedColorId)
            assertEquals("1", restarted.loadProject(second.projectId, pattern).selectedColorId)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun incompatibleNewestFileFallsBackWithoutOverwritingOriginalAndOtherProjectsStillList() {
        val directory = createTempDirectory().toFile()
        try {
            val repo = LocalProgressRepository(directory)
            val empty = SavedProgress(PatternProgress(pattern), "1")
            val project = repo.createProject(pattern, "Project", empty)
            val other = repo.createProject(pattern, "Other", empty)
            val initial = repo.loadProject(project.projectId, pattern)
            repo.saveProject(project.projectId, initial.copy(selectedColorId = "2"))
            val baseFile = directory.listFiles()!!.single { it.name.endsWith("${project.projectId}.json") }
            val otherFile = directory.listFiles()!!.single { it.name.endsWith("${other.projectId}.json") }
            val incompatible = baseFile.readText().replace("\"schemaVersion\":3", "\"schemaVersion\":400")
            baseFile.writeText(incompatible)
            otherFile.writeText("{broken")

            val restarted = LocalProgressRepository(directory)
            val listing = restarted.inspectProjects()
            assertEquals(listOf(project.projectId), listing.projects.map { it.projectId })
            assertEquals(1, listing.errors.size)
            val recovered = restarted.loadProject(project.projectId, pattern)
            assertEquals("1", recovered.selectedColorId)
            assertTrue(recovered.metadata.recoveryWarning.orEmpty().contains("schemaVersion"))
            assertThrows(UnvalidatedSaveException::class.java) { restarted.saveProject(project.projectId, recovered) }
            assertEquals(incompatible, baseFile.readText())
            assertEquals("{broken", otherFile.readText())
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
            val original = actualFile.readBytes()
            val state = SavedProgress(PatternProgress(pattern), "1")
            val rejected = assertThrows(UnvalidatedSaveException::class.java) { repository.save(state) }
            assertTrue(original.contentEquals(actualFile.readBytes()))
            repository.replaceUnvalidated(state, rejected.confirmation)
            val preserved = directory.listFiles()!!.single { it.name.contains(".preserved-") }
            assertTrue(original.contentEquals(preserved.readBytes()))
            assertEquals("1", repository.load(pattern)?.selectedColorId)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun confirmationCannotReplaceChangedOrDifferentProject() {
        val directory = createTempDir("thumbstitch-confirmation-test")
        try {
            val repository = LocalProgressRepository(directory)
            val initial = SavedProgress(PatternProgress(pattern), "1")
            val project = repository.createProject(pattern, "Project", initial)
            val state = repository.loadProject(project.projectId, pattern)
            val projectFile = directory.listFiles()!!.single { it.name.startsWith("project-") }
            projectFile.writeText("{invalid")
            val rejected = assertThrows(UnvalidatedSaveException::class.java) {
                repository.saveProject(project.projectId, state)
            }
            projectFile.writeText("{changed")
            assertThrows(IllegalArgumentException::class.java) {
                repository.replaceUnvalidatedProject(project.projectId, state, rejected.confirmation)
            }
            assertEquals("{changed", projectFile.readText())
            val renewed = assertThrows(UnvalidatedSaveException::class.java) {
                repository.saveProject(project.projectId, state)
            }
            repository.replaceUnvalidatedProject(project.projectId, state, renewed.confirmation)
            val preserved = directory.listFiles()!!.single { it.name.contains(".preserved-") }
            assertEquals("{changed", preserved.readText())
            assertEquals("1", repository.loadProject(project.projectId, pattern).selectedColorId)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun backupAndInterruptedFilesArePreservedUntilConfirmedReplacement() {
        val directory = createTempDir("thumbstitch-artifacts-test")
        try {
            val repository = LocalProgressRepository(directory)
            val state = SavedProgress(PatternProgress(pattern), "1")
            repository.save(state)
            val base = directory.listFiles()!!.single { it.name.endsWith(".json") }
            val backup = File(base.path + ".bak")
            val pending = File(base.path + ".new")
            backup.writeText("{backup")
            pending.writeText("{pending")
            assertEquals("1", repository.load(pattern)?.selectedColorId)
            assertEquals("{backup", backup.readText())
            val rejected = assertThrows(UnvalidatedSaveException::class.java) { repository.save(state) }
            repository.replaceUnvalidated(state, rejected.confirmation)
            val copies = directory.listFiles()!!.filter { it.name.contains(".preserved-") }
            assertEquals(3, copies.size)
            assertTrue(copies.any { it.readText() == "{backup" })
            assertTrue(copies.any { it.readText() == "{pending" })
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun listsEveryCheckpointKindAndRejectsUnknownKind() {
        val directory = createTempDir("thumbstitch-checkpoint-kind-test")
        try {
            val repository = LocalProgressRepository(directory)
            val initial = SavedProgress(PatternProgress(pattern), "1")
            val project = repository.createProject(pattern, "Project", initial)
            val state = repository.loadProject(project.projectId, pattern)
            for (kind in CheckpointKind.entries) {
                repository.createCheckpoint(project.projectId, kind.name, state, kind)
            }
            assertEquals(
                CheckpointKind.entries.toSet(),
                repository.listCheckpoints(project.projectId).map { it.checkpointKind }.toSet(),
            )
            val checkpoint = directory.listFiles()!!.first { it.name.startsWith("checkpoint-") }
            checkpoint.writeText(checkpoint.readText().replace(
                Regex(""""checkpointKind":"[^"]+""""),
                """"checkpointKind":"UNKNOWN"""",
            ))
            assertThrows(InvalidProgressException::class.java) { repository.listCheckpoints(project.projectId) }
        } finally {
            directory.deleteRecursively()
        }
    }
}
