package com.docsmooth.thumbstitch.persistence

import androidx.core.util.AtomicFile
import com.docsmooth.thumbstitch.domain.CheckpointKind
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.Pattern
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.io.StringWriter
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID

class LocalProgressRepository internal constructor(
    private val directory: File,
    private val durableFiles: DurableProjectFiles,
) : ProgressRepository, ProjectRepository {
    constructor(directory: File) : this(directory, DurableProjectFiles(directory))

    companion object {
        private val projectLock = Any()
        private val digestFormat = Regex("[0-9a-f]{64}")
        private const val interruptedWarning = "A save was interrupted. Newer work may not have been saved."
    }

    init {
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            invalid("Could not create progress directory")
        }
    }

    private fun <T> projectTransaction(action: () -> T): T {
        if (Thread.holdsLock(projectLock)) return action()
        return synchronized(projectLock) {
            RandomAccessFile(File(directory, ".project-lock"), "rw").use { lockFile ->
                lockFile.channel.lock().use { action() }
            }
        }
    }

    data class ProjectListing(val projects: List<ProjectSummary>, val errors: List<InvalidProgressException>)

    override fun load(pattern: Pattern): SavedProgress? {
        val file = fileFor(pattern)
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val (bytes, state) = readWithFallback(file, pattern)
            ?: return null
        val schema = readSchemaVersion(bytes)
        if ((schema == 1 || schema == 2) && !File(file.baseFile.path + ".bak").exists()) {
            validateForWrite(file, pattern)
            migrateLegacySave(file, bytes, state)
        }
        return state
    }

    @Synchronized
    override fun save(state: SavedProgress) {
        val file = fileFor(state.progress.pattern)
        validateForWrite(file, state.progress.pattern)
        writeProgress(file, state)
    }

    @Synchronized
    override fun replaceUnvalidated(state: SavedProgress, confirmation: SaveReplacementConfirmation) {
        val file = fileFor(state.progress.pattern)
        preserveConfirmedOriginals(file, confirmation)
        writeProgress(file, state)
    }

    private fun writeProgress(file: AtomicFile, state: SavedProgress) {
        val pending = File(file.baseFile.path + ".pending")
        pending.writeText("${state.metadata.projectId ?: ""}\n${state.progress.patternId}\n${state.progress.patternRevision}\n${state.saveSequence ?: 0}\n${System.currentTimeMillis()}")
        try {
            atomicWrite(file) { ProgressCodec.write(state, it) }
            pending.delete()
        } catch (e: Exception) {
            throw InvalidProgressException("Autosave failed; unsaved work must remain visible and retryable", e)
        }
    }

    override fun listProjects(): List<ProjectSummary> = inspectProjects().let {
        it.errors.firstOrNull()?.let { error -> throw error }
        it.projects
    }

    fun inspectProjects(): ProjectListing = projectTransaction {
        val errors = mutableListOf<InvalidProgressException>()
        val projects = directory.listFiles { file -> file.isFile && file.name.startsWith("project-") &&
            (file.name.endsWith(".json") || file.name.endsWith(".json.bak")) }
            ?.map { File(it.path.removeSuffix(".bak")) }
            ?.distinct()
            ?.sortedBy { it.name }
            ?.mapNotNull { file ->
                try {
                    val header = projectHeader(file)
                    ProjectSummary(
                        projectId = header.projectId ?: invalid("Missing projectId in project save ${file.name}"),
                        patternId = header.patternId ?: invalid("Missing patternId in project save ${file.name}"),
                        patternRevision = header.patternRevision ?: invalid("Missing patternRevision in project save ${file.name}"),
                        displayName = header.displayName,
                        createdAtMillis = header.createdAtMillis,
                        updatedAtMillis = header.updatedAtMillis,
                    )
                } catch (e: InvalidProgressException) {
                    errors.add(e)
                    null
                }
            } ?: invalid("Could not list project saves")
        ProjectListing(projects, errors)
    }

    private fun projectHeader(file: File): Header {
        val previous = File(file.path + ".bak")
        if (!file.exists() && previous.exists()) return readHeader(previous)
        return try {
            readHeader(file)
        } catch (e: InvalidProgressException) {
            if (!previous.exists()) throw e
            readHeader(previous)
        }
    }

    private val selectionFile get() = File(directory, ".last-project")

    fun lastOpenedProjectId(previousSelection: String? = null): String? = projectTransaction {
        if (selectionFile.exists()) {
            return@projectTransaction selectionFile.readText(Charsets.UTF_8)
                .takeIf { it.isNotEmpty() }?.also { validateId(it, "project") }
        }
        previousSelection?.also {
            validateId(it, "project")
            durableFiles.replace(selectionFile, it.toByteArray())
        }
    }

    fun openProject(projectId: String, pattern: Pattern): SavedProgress = projectTransaction {
        val state = readProject(projectId, pattern).second
        if (!selectionFile.exists() || selectionFile.readText(Charsets.UTF_8) != projectId) {
            durableFiles.replace(selectionFile, projectId.toByteArray())
        } else {
            durableFiles.sync()
        }
        state
    }

    override fun createProject(pattern: Pattern, displayName: String?, state: SavedProgress): ProjectSummary = projectTransaction {
        if (state.progress.patternId != pattern.id || state.progress.patternRevision != pattern.revision) {
            invalid("Project state pattern identity does not match the requested pattern")
        }
        val projectId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val metadata = SaveMetadata(projectId, null, displayName, now, now)
        val saved = state.copy(metadata = metadata, saveSequence = null, checkpointKind = null)
        val file = projectFile(projectId, pattern)
        durableFiles.replace(file.baseFile, encode(saved))
        ProjectSummary(projectId, pattern.id, pattern.revision, displayName, now, now)
    }

    override fun loadProject(projectId: String, pattern: Pattern): SavedProgress = projectTransaction {
        readProject(projectId, pattern).second
    }

    private fun readProject(projectId: String, pattern: Pattern): Pair<ByteArray, SavedProgress> {
        val file = projectFile(projectId, pattern)
        val base = file.baseFile
        val previous = File(base.path + ".bak")
        val pending = readPending(base, projectId, pattern)
        var failure: InvalidProgressException? = null
        for (candidate in listOf(base, previous).filter { it.exists() }) {
            val bytes = candidate.readBytes()
            val state = try {
                ProgressCodec.read(pattern, bytes.toString(Charsets.UTF_8).reader()).also {
                    requireWorkingIdentity(projectId, it)
                    if (it.sequence < 0) invalid("Invalid working save sequence")
                }
            } catch (e: InvalidProgressException) {
                failure = e
                continue
            }
            val warning = when {
                candidate == previous -> failure?.let {
                    "The working save could not be read (${it.message}). The previous save was recovered; originals were kept."
                } ?: "The working save is missing. The previous save was recovered."
                pending == null -> if (File(base.path + ".new").exists()) interruptedWarning else null
                else -> {
                    val digest = bytes.saveDigest()
                    when {
                        pending.target == digest -> null
                        pending.target == null || pending.base == digest -> interruptedWarning
                        else -> invalid("Save journal does not match the working project; original files were kept")
                    }
                }
            }
            return bytes to state.copy(metadata = state.metadata.copy(recoveryWarning = warning))
        }
        if (failure != null) throw InvalidProgressException("${failure.message}; original files were kept", failure)
        invalid("Project not found: $projectId")
    }

    override fun saveProject(projectId: String, state: SavedProgress): SavedProgress = projectTransaction {
        val file = projectFile(projectId, state.progress.pattern)
        requireWorkingIdentity(projectId, state)
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) {
            invalid("Project not found: $projectId")
        }
        validateForWrite(file, state.progress.pattern, projectId)
        val (bytes, persisted) = readProject(projectId, state.progress.pattern)
        requireSameGameplayMode(persisted, state)
        if (state.sequence != persisted.sequence) {
            val pending = readPending(file.baseFile, projectId, state.progress.pattern)
            if (state.sequence == persisted.sequence - 1 && pending?.target == bytes.saveDigest() &&
                pending.restore == null &&
                sameProjectContent(state, persisted)
            ) {
                // A previous attempt may have renamed the file before directory sync failed.
                durableFiles.sync()
                return@projectTransaction persisted
            }
            invalid("This project changed in another editor. Your edits have not replaced the newer save.")
        }
        commitProject(file.baseFile, bytes, state.copy(metadata = persisted.metadata), persisted.sequence)
    }

    override fun deleteProject(projectId: String, pattern: Pattern) = projectTransaction {
        val project = projectFile(projectId, pattern).baseFile
        if (!project.isFile) invalid("Project not found: $projectId")
        val state = project.reader(Charsets.UTF_8).use { ProgressCodec.read(pattern, it) }
        if (state.metadata.projectId != projectId || state.metadata.checkpointId != null) {
            invalid("Project identity mismatch: $projectId")
        }
        val allFiles = directory.listFiles() ?: invalid("Could not list project files for deletion")
        if (allFiles.any {
                it.name.startsWith("project-") && it.name.contains("-$projectId.json") &&
                    !it.name.startsWith(project.name)
            }
        ) {
            invalid("Conflicting project files; no files were deleted")
        }
        val suffix = """(?:\.(?:bak|new|pending))?(?:\.preserved-[A-Za-z0-9._-]+\.copy|\.stage-[0-9]+\.tmp)?"""
        val projectArtifact = Regex("^${Regex.escape(project.name)}$suffix$")
        val checkpointArtifact = Regex(
            """^checkpoint-[0-9a-f]{64}-[1-9][0-9]*-${Regex.escape(projectId)}-""" +
                """[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.json$suffix$""",
        )
        val related = allFiles.filter {
            it.name.startsWith(project.name) ||
                (it.name.startsWith("checkpoint-") && it.name.contains("-$projectId-"))
        }
        if (related.any { !projectArtifact.matches(it.name) && !checkpointArtifact.matches(it.name) }) {
            invalid("Unrecognized project file; no files were deleted")
        }
        if (related.any { !it.isFile }) invalid("Invalid project file; no files were deleted")
        val files = related.sortedWith(compareBy<File> { it.name == project.name }.thenBy { it.name })
        for (file in files) {
            if (!file.delete()) invalid("Could not delete ${file.name}; some project files may already have been deleted")
        }
        if (lastOpenedProjectId() == projectId) durableFiles.replace(selectionFile, byteArrayOf())
    }

    override fun replaceUnvalidatedProject(
        projectId: String,
        state: SavedProgress,
        confirmation: SaveReplacementConfirmation,
    ): ProjectSummary = projectTransaction {
        requireWorkingIdentity(projectId, state)
        val file = projectFile(projectId, state.progress.pattern)
        val lastReadable = listOfNotNull(confirmation.originals[""], confirmation.originals[".bak"])
            .mapNotNull { bytes ->
                try {
                    ProgressCodec.read(state.progress.pattern, bytes.toString(Charsets.UTF_8).reader()).also {
                        requireWorkingIdentity(projectId, it)
                    }
                } catch (_: InvalidProgressException) {
                    // Unreadable artifacts have no trustworthy sequence and are preserved below.
                    null
                }
            }.maxByOrNull { it.sequence }
        if (lastReadable != null) {
            if (lastReadable.sequence > state.sequence) {
                invalid("This project changed in another editor. Your edits have not replaced the newer save.")
            }
            requireSameGameplayMode(lastReadable, state)
        }
        preserveConfirmedOriginals(file, confirmation, includeJournal = true)
        durableFiles.sync()
        Files.deleteIfExists(File(file.baseFile.path + ".new").toPath())
        Files.deleteIfExists(File(file.baseFile.path + ".bak").toPath())
        val saved = commitProject(
            file.baseFile, null, state, state.sequence, baseDigest = confirmation.originals[""]?.saveDigest(),
        )
        ProjectSummary(projectId, state.progress.patternId, state.progress.patternRevision, saved.metadata.displayName,
            saved.metadata.createdAtMillis, saved.metadata.updatedAtMillis)
    }

    private fun requireWorkingIdentity(projectId: String, state: SavedProgress) {
        if (state.metadata.projectId != projectId) invalid("Project identity mismatch: $projectId")
        if (state.metadata.checkpointId != null) invalid("Working project state cannot be a checkpoint")
    }

    private fun requireSameGameplayMode(persisted: SavedProgress, updated: SavedProgress) {
        if (persisted.recordedGameplayMode != updated.recordedGameplayMode) {
            invalid("A working project's gameplay mode cannot change")
        }
    }

    private val SavedProgress.sequence: Long get() = saveSequence ?: 0

    private fun commitProject(
        file: File,
        previous: ByteArray?,
        state: SavedProgress,
        sequence: Long,
        restore: RestoreReceipt? = null,
        baseDigest: String? = previous?.saveDigest(),
    ): SavedProgress {
        val now = System.currentTimeMillis()
        if (sequence < 0 || sequence == Long.MAX_VALUE) invalid("Invalid working save sequence")
        val saved = state.copy(
            metadata = state.metadata.copy(updatedAtMillis = now, recoveryWarning = null),
            saveSequence = sequence + 1,
        )
        val bytes = encode(saved)
        if (previous != null) durableFiles.replace(File(file.path + ".bak"), previous)
        val receipt = restore?.let { "${it.checkpointId}/${it.recoveryId}" } ?: "-"
        durableFiles.replace(File(file.path + ".pending"), "1\n${baseDigest ?: "-"}\n${bytes.saveDigest()}\n$receipt".toByteArray())
        durableFiles.replace(file, bytes)
        return saved
    }

    override fun listCheckpoints(projectId: String): List<CheckpointSummary> = projectTransaction {
        directory.listFiles { file -> file.isFile && file.name.startsWith("checkpoint-") &&
            file.name.contains("-$projectId-") && file.name.endsWith(".json") }
            ?.sortedBy { it.name }
            ?.map { file ->
                val header = readHeader(file)
                val checkpointId = header.checkpointId
                    ?: invalid("Missing checkpointId in checkpoint save ${file.name}")
                CheckpointSummary(
                    checkpointId = checkpointId,
                    projectId = header.projectId ?: invalid("Missing projectId in checkpoint save ${file.name}"),
                    patternId = header.patternId ?: invalid("Missing patternId in checkpoint save ${file.name}"),
                    patternRevision = header.patternRevision ?: invalid("Missing patternRevision in checkpoint save ${file.name}"),
                    displayName = header.displayName,
                    createdAtMillis = header.createdAtMillis,
                    checkpointKind = header.checkpointKind,
                )
            }?.filter { it.projectId == projectId } ?: invalid("Could not list checkpoints")
    }

    override fun createCheckpoint(
        projectId: String,
        displayName: String?,
        state: SavedProgress,
        kind: CheckpointKind,
    ): CheckpointSummary = projectTransaction {
        writeCheckpoint(projectId, displayName, state, kind, UUID.randomUUID().toString())
    }

    private fun writeCheckpoint(
        projectId: String,
        displayName: String?,
        state: SavedProgress,
        kind: CheckpointKind,
        checkpointId: String,
    ): CheckpointSummary {
        if (state.metadata.projectId != projectId) invalid("Project identity mismatch: $projectId")
        if (state.metadata.checkpointId != null) invalid("Checkpoint state cannot replace a working project checkpoint")
        val pattern = state.progress.pattern
        loadProject(projectId, pattern)
        val file = checkpointFile(projectId, checkpointId, pattern).baseFile
        if (file.exists()) {
            val existing = file.reader().use { ProgressCodec.read(pattern, it) }
            if (existing.metadata.projectId != projectId || existing.metadata.checkpointId != checkpointId ||
                existing.checkpointKind != kind || !sameProjectContent(existing, state)
            ) invalid("Recovery checkpoint conflict: $checkpointId")
            durableFiles.sync()
            return CheckpointSummary(checkpointId, projectId, pattern.id, pattern.revision,
                existing.metadata.displayName, existing.metadata.createdAtMillis, kind)
        }
        val now = System.currentTimeMillis()
        val metadata = SaveMetadata(projectId, checkpointId, displayName, now, now)
        val saved = state.copy(metadata = metadata, checkpointKind = kind)
        durableFiles.replace(file, encode(saved))
        return CheckpointSummary(checkpointId, projectId, pattern.id, pattern.revision, displayName, now, kind)
    }

    override fun restoreCheckpoint(
        projectId: String,
        checkpointId: String,
        pattern: Pattern,
        currentState: SavedProgress?,
    ): Pair<SavedProgress, CheckpointSummary> = projectTransaction {
        val file = checkpointFile(projectId, checkpointId, pattern)
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) {
            invalid("Checkpoint not found: $checkpointId")
        }
        val (_, state) = readWithFallback(file, pattern)
            ?: invalid("Checkpoint not found: $checkpointId")
        if (state.metadata.projectId != projectId || state.metadata.checkpointId != checkpointId) {
            invalid("Checkpoint identity mismatch: $projectId/$checkpointId")
        }
        val workingFile = projectFile(projectId, pattern)
        validateForWrite(workingFile, pattern, projectId)
        val (bytes, persisted) = readProject(projectId, pattern)
        val current = currentState ?: persisted
        if (current.metadata.projectId != projectId || current.metadata.checkpointId != null ||
            current.progress.patternId != pattern.id || current.progress.patternRevision != pattern.revision
        ) invalid("Current state does not match the project being restored")
        requireSameGameplayMode(persisted, current)
        val workingMode = persisted.recordedGameplayMode
        val restored = if (state.recordedGameplayMode == workingMode) {
            state
        } else {
            if (workingMode == null) invalid("Cannot restore a known mode into a project whose mode is unknown")
            state.copy(
                gameplayMode = workingMode,
                settings = state.settings?.let { settings ->
                    val mode = GameplayMode.entries.firstOrNull { it.name == workingMode }
                        ?: invalid("Unknown gameplay mode: $workingMode")
                    settings.copy(gameplayMode = mode)
                },
            )
        }
        val recoveryName = "Recovery before restoring $checkpointId"
        val pending = readPending(workingFile.baseFile, projectId, pattern)
        val receipt = pending?.restore
        if (receipt?.checkpointId == checkpointId && pending.target == bytes.saveDigest() &&
            sameProjectContent(restored, persisted) &&
            ((current.sequence == persisted.sequence && sameProjectContent(current, persisted)) ||
                (current.sequence == persisted.sequence - 1 && receipt.recoveryId == recoveryId(checkpointId, current, "editor")))
        ) {
            val recoveryFile = checkpointFile(projectId, receipt.recoveryId, pattern).baseFile
            val recovery = recoveryFile.reader().use { ProgressCodec.read(pattern, it) }
            if (recovery.metadata.projectId != projectId || recovery.metadata.checkpointId != receipt.recoveryId ||
                recovery.checkpointKind != CheckpointKind.RECOVERY
            ) invalid("Invalid recovery checkpoint for completed restore")
            durableFiles.sync()
            return@projectTransaction persisted to CheckpointSummary(
                receipt.recoveryId, projectId, pattern.id, pattern.revision, recovery.metadata.displayName,
                recovery.metadata.createdAtMillis, CheckpointKind.RECOVERY,
            )
        }
        if (current.sequence != persisted.sequence) {
            invalid("This project changed in another editor. Reopen it before restoring a checkpoint.")
        }
        val recovery = writeCheckpoint(
            projectId, recoveryName, current, CheckpointKind.RECOVERY, recoveryId(checkpointId, current, "editor"),
        )
        if (currentState != null && !sameProjectContent(currentState, persisted)) {
            writeCheckpoint(
                projectId, "Persisted recovery before restoring $checkpointId", persisted, CheckpointKind.RECOVERY,
                recoveryId(checkpointId, persisted, "disk"),
            )
        }
        val restoredWorking = commitProject(
            workingFile.baseFile, bytes, restored.copy(metadata = persisted.metadata, checkpointKind = null),
            persisted.sequence, RestoreReceipt(checkpointId, recovery.checkpointId),
        )
        restoredWorking to recovery
    }

    private fun recoveryId(checkpointId: String, state: SavedProgress, source: String): String {
        val content = state.copy(metadata = SaveMetadata(projectId = state.metadata.projectId))
        return UUID.nameUUIDFromBytes("$checkpointId/$source/${encode(content).saveDigest()}".toByteArray()).toString()
    }

    private fun sameProjectContent(first: SavedProgress, second: SavedProgress): Boolean {
        val left = first.progress
        val right = second.progress
        return left.cells.size == right.cells.size &&
            left.cells.all { (position, cell) ->
                val other = right.cells[position]
                other != null && cell.colorId == other.colorId && cell.connections == other.connections
            } &&
            left.longStitches == right.longStitches &&
            first.selectedColorId == second.selectedColorId &&
            first.settings == second.settings &&
            first.acceptancePolicy == second.acceptancePolicy &&
            first.gameplayMode == second.gameplayMode
    }

    private data class RestoreReceipt(val checkpointId: String, val recoveryId: String)
    private data class PendingWrite(val base: String?, val target: String?, val restore: RestoreReceipt? = null)

    private fun readPending(file: File, projectId: String, pattern: Pattern): PendingWrite? {
        val pending = File(file.path + ".pending")
        if (!pending.exists()) return null
        val parts = pending.readLines(Charsets.UTF_8)
        if (parts.size == 4 && parts[0] == "1" &&
            (parts[1] == "-" || digestFormat.matches(parts[1])) && digestFormat.matches(parts[2])
        ) {
            val receipt = if (parts[3] == "-") null else {
                val ids = parts[3].split('/')
                if (ids.size != 2) invalid("Invalid restore receipt in save journal for project $projectId")
                validateId(ids[0], "restore checkpoint")
                validateId(ids[1], "recovery checkpoint")
                RestoreReceipt(ids[0], ids[1])
            }
            return PendingWrite(parts[1].takeUnless { it == "-" }, parts[2], receipt)
        }
        if (parts.size == 5 && parts[0] == projectId && parts[1] == pattern.id &&
            parts[2].toIntOrNull() == pattern.revision && parts[3].toLongOrNull() != null && parts[4].toLongOrNull() != null
        ) return PendingWrite(null, null)
        invalid("Unrecognized save journal for project $projectId; original files were kept")
    }

    private fun saveArtifacts(file: AtomicFile, includeJournal: Boolean = false): Map<String, ByteArray> =
        (listOf("", ".bak", ".new") + if (includeJournal) listOf(".pending") else emptyList()).mapNotNull { suffix ->
            val artifact = File(file.baseFile.path + suffix)
            if (artifact.exists()) suffix to artifact.readBytes() else null
        }.toMap()

    private fun validateForWrite(file: AtomicFile, pattern: Pattern, projectId: String? = null) {
        val originals = saveArtifacts(file, includeJournal = projectId != null)
        try {
            for ((suffix, bytes) in originals) {
                if (suffix == ".new") invalid("Interrupted save requires confirmation")
                if (suffix == ".pending") continue
                val state = ProgressCodec.read(pattern, bytes.toString(Charsets.UTF_8).reader())
                if (projectId != null &&
                    (state.metadata.projectId != projectId || state.metadata.checkpointId != null)
                ) invalid("Project identity mismatch")
            }
            if (projectId != null) readProject(projectId, pattern)
        } catch (e: InvalidProgressException) {
            throw UnvalidatedSaveException(SaveReplacementConfirmation(file.baseFile.absolutePath, originals), e)
        }
    }

    private fun preserveConfirmedOriginals(
        file: AtomicFile,
        confirmation: SaveReplacementConfirmation,
        includeJournal: Boolean = false,
    ) {
        require(confirmation.targetPath == file.baseFile.absolutePath) { "Confirmation is for a different save" }
        val originals = saveArtifacts(file, includeJournal)
        require(originals.keys == confirmation.originals.keys &&
            originals.all { (suffix, bytes) -> bytes.contentEquals(confirmation.originals[suffix]) }
        ) { "Save changed since confirmation; confirmation is no longer valid" }
        for ((suffix, bytes) in originals) {
            val preserved = File.createTempFile(file.baseFile.name + suffix + ".preserved-", ".copy", directory)
            FileOutputStream(preserved).use {
                it.write(bytes)
                it.fd.sync()
            }
        }
    }

    private fun encode(state: SavedProgress): ByteArray =
        StringWriter().also { ProgressCodec.write(state, it) }.toString().toByteArray(Charsets.UTF_8)

    private fun readWithFallback(file: AtomicFile, pattern: Pattern): Pair<ByteArray, SavedProgress>? {
        val backup = File(file.baseFile.path + ".bak")
        val candidates = listOf(backup, file.baseFile).filter { it.exists() }
        var failure: InvalidProgressException? = null
        for (candidate in candidates) {
            val bytes = candidate.readBytes()
            try {
                val state = ProgressCodec.read(pattern, bytes.toString(Charsets.UTF_8).reader())
                val result = if (candidate == backup) {
                    state.copy(metadata = state.metadata.copy(
                        recoveryWarning = "A previous save was recovered; newer work may not have been saved.",
                    ))
                } else state
                return bytes to result
            } catch (e: InvalidProgressException) {
                failure = e
            }
        }
        if (failure != null) throw InvalidProgressException("Unreadable save; original bytes preserved", failure)
        return null
    }

    private fun migrateLegacySave(file: AtomicFile, bytes: ByteArray, state: SavedProgress) {
        val schema = readSchemaVersion(bytes)
        val legacy = File(file.baseFile.path + ".legacy-v$schema")
        if (!legacy.exists()) legacy.writeBytes(bytes)
        try {
            atomicWrite(file) { ProgressCodec.write(state, it) }
        } catch (e: Exception) {
            throw InvalidProgressException("Legacy save migration failed; original bytes preserved", e)
        }
    }

    private fun readSchemaVersion(bytes: ByteArray): Int? {
        return try {
            JsonReader(bytes.toString(Charsets.UTF_8).reader()).use { json ->
                json.beginObject()
                var schema: Int? = null
                while (json.hasNext()) {
                    if (json.nextName() == "schemaVersion" && json.peek() == com.google.gson.stream.JsonToken.NUMBER) {
                        schema = json.nextString().toIntOrNull()
                    } else {
                        json.skipValue()
                    }
                }
                json.endObject()
                schema
            }
        } catch (_: Exception) {
            null
        }
    }

    private data class Header(
        val projectId: String?,
        val checkpointId: String?,
        val displayName: String?,
        val patternId: String?,
        val patternRevision: Int?,
        val createdAtMillis: Long?,
        val updatedAtMillis: Long?,
        val checkpointKind: CheckpointKind?,
    )

    private fun readHeader(file: File): Header {
        var projectId: String? = null
        var checkpointId: String? = null
        var displayName: String? = null
        var patternId: String? = null
        var patternRevision: Int? = null
        var createdAtMillis: Long? = null
        var updatedAtMillis: Long? = null
        var schemaVersion: Int? = null
        var checkpointKind: CheckpointKind? = null
        try {
            JsonReader(file.reader(Charsets.UTF_8)).use { json ->
                json.strictness = Strictness.STRICT
                json.beginObject()
                val seen = mutableSetOf<String>()
                while (json.hasNext()) {
                    val field = json.nextName()
                    if (!seen.add(field)) invalid("Duplicate field: $field in ${file.name}")
                    when (field) {
                        "schemaVersion" -> schemaVersion = json.nextInt()
                        "projectId" -> projectId = nullableJsonString(json)
                        "checkpointId" -> checkpointId = nullableJsonString(json)
                        "displayName" -> displayName = nullableJsonString(json)
                        "patternId" -> patternId = nullableJsonString(json)
                        "patternRevision" -> patternRevision = json.nextInt()
                        "createdAtMillis" -> createdAtMillis = if (json.peek() == com.google.gson.stream.JsonToken.NULL) { json.nextNull(); null } else json.nextLong()
                        "updatedAtMillis" -> updatedAtMillis = if (json.peek() == com.google.gson.stream.JsonToken.NULL) { json.nextNull(); null } else json.nextLong()
                        "checkpointKind" -> checkpointKind = if (json.peek() == com.google.gson.stream.JsonToken.NULL) {
                            json.nextNull()
                            null
                        } else {
                            val name = json.nextString()
                            CheckpointKind.entries.firstOrNull { it.name == name }
                                ?: invalid("Unknown checkpointKind: $name in ${file.name}")
                        }
                        "selectedColorId", "acceptancePolicy", "gameplayMode", "settings", "saveSequence", "recoveryWarning",
                        "cells", "longStitches" -> json.skipValue()
                        else -> invalid("Unknown field: $field in ${file.name}")
                    }
                }
                json.endObject()
                if (json.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT) {
                    invalid("Trailing content in ${file.name}")
                }
            }
        } catch (e: Exception) {
            if (e is InvalidProgressException) throw e
            throw InvalidProgressException("Invalid project save ${file.name}: ${e.message}", e)
        }
        if (schemaVersion != ProgressCodec.CURRENT_SCHEMA_VERSION) {
            invalid("Unsupported schemaVersion in ${file.name}: $schemaVersion")
        }
        return Header(projectId, checkpointId, displayName, patternId, patternRevision, createdAtMillis, updatedAtMillis, checkpointKind)
    }

    private fun nullableJsonString(json: JsonReader): String? =
        if (json.peek() == com.google.gson.stream.JsonToken.NULL) { json.nextNull(); null } else json.nextString()

    private fun atomicWrite(file: AtomicFile, write: (java.io.Writer) -> Unit) {
        val stream = file.startWrite()
        try {
            val writer = stream.writer(Charsets.UTF_8)
            write(writer)
            writer.flush()
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    private fun validateId(id: String, kind: String) {
        val canonical = try {
            UUID.fromString(id).toString()
        } catch (e: IllegalArgumentException) {
            throw InvalidProgressException("Invalid $kind ID", e)
        }
        if (canonical != id) invalid("Invalid $kind ID")
    }

    private fun projectFile(projectId: String, pattern: Pattern): AtomicFile {
        validateId(projectId, "project")
        return AtomicFile(File(directory, "project-${patternDigest(pattern)}-${pattern.revision}-$projectId.json"))
    }

    private fun checkpointFile(projectId: String, checkpointId: String, pattern: Pattern): AtomicFile {
        validateId(projectId, "project")
        validateId(checkpointId, "checkpoint")
        return AtomicFile(File(directory, "checkpoint-${patternDigest(pattern)}-${pattern.revision}-$projectId-$checkpointId.json"))
    }

    private fun fileFor(pattern: Pattern): AtomicFile {
        val name = patternDigest(pattern)
        return AtomicFile(File(directory, "progress-$name-${pattern.revision}.json"))
    }

    private fun patternDigest(pattern: Pattern): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(pattern.id.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun invalid(message: String): Nothing = throw InvalidProgressException(message)
}
