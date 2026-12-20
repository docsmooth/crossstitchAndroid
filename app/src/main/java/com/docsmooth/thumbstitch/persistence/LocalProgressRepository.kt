package com.docsmooth.thumbstitch.persistence

import androidx.core.util.AtomicFile
import com.docsmooth.thumbstitch.domain.CheckpointKind
import com.docsmooth.thumbstitch.domain.Pattern
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import java.io.File
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.UUID

class LocalProgressRepository(private val directory: File) : ProgressRepository, ProjectRepository {
    init {
        if (!directory.exists() && !directory.mkdirs()) {
            invalid("Could not create progress directory")
        }
    }

    override fun load(pattern: Pattern): SavedProgress? {
        val file = fileFor(pattern)
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val (bytes, state) = readWithFallback(file, pattern)
            ?: return null
        val schema = readSchemaVersion(bytes)
        if (schema == 1 || schema == 2) migrateLegacySave(file, bytes, state)
        return state
    }

    override fun save(state: SavedProgress) {
        val file = fileFor(state.progress.pattern)
        val pending = File(file.baseFile.path + ".pending")
        pending.writeText("${state.metadata.projectId ?: ""}\n${state.progress.patternId}\n${state.progress.patternRevision}\n${state.saveSequence ?: 0}\n${System.currentTimeMillis()}")
        try {
            atomicWrite(file) { ProgressCodec.write(state, it) }
            pending.delete()
        } catch (e: Exception) {
            throw InvalidProgressException("Autosave failed; unsaved work must remain visible and retryable", e)
        }
    }

    override fun listProjects(): List<ProjectSummary> {
        if (!directory.exists()) return emptyList()
        return directory.listFiles { file -> file.isFile && file.name.startsWith("project-") && file.name.endsWith(".json") }
            ?.sortedBy { it.name }
            ?.map { file ->
                val header = readHeader(file)
                ProjectSummary(
                    projectId = header.projectId ?: invalid("Missing projectId in project save ${file.name}"),
                    patternId = header.patternId ?: invalid("Missing patternId in project save ${file.name}"),
                    patternRevision = header.patternRevision ?: invalid("Missing patternRevision in project save ${file.name}"),
                    displayName = header.displayName,
                    createdAtMillis = header.createdAtMillis,
                    updatedAtMillis = header.updatedAtMillis,
                )
            } ?: emptyList()
    }

    override fun createProject(pattern: Pattern, displayName: String?, state: SavedProgress): ProjectSummary {
        if (state.progress.patternId != pattern.id || state.progress.patternRevision != pattern.revision) {
            invalid("Project state pattern identity does not match the requested pattern")
        }
        val projectId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val metadata = SaveMetadata(projectId, null, displayName, now, now)
        val saved = state.copy(metadata = metadata)
        val file = projectFile(projectId, pattern)
        atomicWrite(file) { ProgressCodec.write(saved, it) }
        return ProjectSummary(projectId, pattern.id, pattern.revision, displayName, now, now)
    }

    override fun loadProject(projectId: String, pattern: Pattern): SavedProgress {
        val file = projectFile(projectId, pattern)
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) {
            invalid("Project not found: $projectId")
        }
        val (_, state) = readWithFallback(file, pattern)
            ?: invalid("Project not found: $projectId")
        if (state.metadata.projectId != projectId || state.metadata.checkpointId != null) {
            invalid("Project identity mismatch: $projectId")
        }
        return state
    }

    override fun saveProject(projectId: String, state: SavedProgress): ProjectSummary {
        if (state.metadata.projectId != projectId) invalid("Project identity mismatch: $projectId")
        if (state.metadata.checkpointId != null) invalid("Working project state cannot be a checkpoint")
        val pattern = state.progress.pattern
        val now = System.currentTimeMillis()
        val created = state.metadata.createdAtMillis ?: now
        val updatedMetadata = state.metadata.copy(updatedAtMillis = now)
        val saved = state.copy(metadata = updatedMetadata)
        val file = projectFile(projectId, pattern)
        val pending = File(file.baseFile.path + ".pending")
        pending.writeText("${projectId}\n${pattern.id}\n${pattern.revision}\n${saved.saveSequence ?: 0}\n${System.currentTimeMillis()}")
        try {
            atomicWrite(file) { ProgressCodec.write(saved, it) }
            pending.delete()
        } catch (e: Exception) {
            throw InvalidProgressException("Project autosave failed; unsaved work must remain visible and retryable", e)
        }
        return ProjectSummary(projectId, pattern.id, pattern.revision, saved.metadata.displayName, created, now)
    }

    override fun listCheckpoints(projectId: String): List<CheckpointSummary> {
        if (!directory.exists()) return emptyList()
        return directory.listFiles { file -> file.isFile && file.name.startsWith("checkpoint-") &&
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
            }?.filter { it.projectId == projectId } ?: emptyList()
    }

    override fun createCheckpoint(
        projectId: String,
        displayName: String?,
        state: SavedProgress,
        kind: CheckpointKind,
    ): CheckpointSummary {
        if (state.metadata.projectId != projectId) invalid("Project identity mismatch: $projectId")
        if (state.metadata.checkpointId != null) invalid("Checkpoint state cannot replace a working project checkpoint")
        val pattern = state.progress.pattern
        val checkpointId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val metadata = state.metadata.copy(checkpointId = checkpointId, displayName = displayName, createdAtMillis = now, updatedAtMillis = now)
        val saved = state.copy(metadata = metadata, checkpointKind = kind)
        atomicWrite(checkpointFile(projectId, checkpointId, pattern)) { ProgressCodec.write(saved, it) }
        return CheckpointSummary(checkpointId, projectId, pattern.id, pattern.revision, displayName, now, kind)
    }

    override fun restoreCheckpoint(
        projectId: String,
        checkpointId: String,
        pattern: Pattern,
    ): Pair<SavedProgress, CheckpointSummary> {
        val file = checkpointFile(projectId, checkpointId, pattern)
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) {
            invalid("Checkpoint not found: $checkpointId")
        }
        val (_, state) = readWithFallback(file, pattern)
            ?: invalid("Checkpoint not found: $checkpointId")
        if (state.metadata.projectId != projectId || state.metadata.checkpointId != checkpointId) {
            invalid("Checkpoint identity mismatch: $projectId/$checkpointId")
        }
        val current = loadProject(projectId, pattern)
        val recoveryName = "Recovery before restoring $checkpointId"
        val recovery = createCheckpoint(projectId, recoveryName, current, CheckpointKind.RECOVERY)
        val workingMetadata = current.metadata.copy(checkpointId = null, updatedAtMillis = System.currentTimeMillis())
        val restoredWorking = state.copy(
            metadata = workingMetadata,
            saveSequence = (current.saveSequence ?: 0) + 1,
            checkpointKind = null,
        )
        saveProject(projectId, restoredWorking)
        return restoredWorking to recovery
    }

    override fun pendingWriteEvidence(projectId: String, pattern: Pattern): PendingWriteEvidence? {
        val file = projectFile(projectId, pattern)
        val pending = File(file.baseFile.path + ".pending")
        if (!pending.exists()) return null
        val parts = pending.readText(Charsets.UTF_8).lines()
        if (parts.size < 5) return PendingWriteEvidence(projectId, pattern.id, pattern.revision, null, 0)
        return PendingWriteEvidence(
            parts[0],
            parts[1],
            parts[2].toIntOrNull() ?: pattern.revision,
            parts[3].toLongOrNull(),
            parts[4].toLongOrNull() ?: 0,
        )
    }

    private fun readWithFallback(file: AtomicFile, pattern: Pattern): Pair<ByteArray, SavedProgress>? {
        val backup = File(file.baseFile.path + ".bak")
        var baseException: Exception? = null
        val baseBytes: ByteArray?
        try {
            baseBytes = file.openRead().use { it.readBytes() }
        } catch (e: Exception) {
            baseBytes = if (file.baseFile.exists()) {
                try {
                    file.baseFile.readBytes()
                } catch (_: Exception) {
                    null
                }
            } else null
            baseException = e
        }
        if (baseBytes != null) {
            try {
                val state = ProgressCodec.read(pattern, baseBytes.toString(Charsets.UTF_8).reader())
                return baseBytes to state
            } catch (e: Exception) {
                baseException = e
            }
        }
        if (backup.exists()) {
            try {
                val bytes = backup.readBytes()
                val state = ProgressCodec.read(pattern, bytes.toString(Charsets.UTF_8).reader())
                val warned = state.metadata.copy(
                    recoveryWarning = "The newest save was unreadable; restored from the last valid backup.",
                )
                return bytes to state.copy(metadata = warned)
            } catch (e: Exception) {
                throw InvalidProgressException("Unreadable save and unreadable backup; originals preserved", e)
            }
        }
        if (baseException != null) throw InvalidProgressException("Unreadable save; original bytes preserved", baseException)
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
                            CheckpointKind.entries.firstOrNull { it.name == json.nextString() }
                        }
                        "selectedColorId", "acceptancePolicy", "gameplayMode", "settings", "saveSequence",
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

    private fun projectFile(projectId: String, pattern: Pattern): AtomicFile =
        AtomicFile(File(directory, "project-${patternDigest(pattern)}-${pattern.revision}-${projectId}.json"))

    private fun checkpointFile(projectId: String, checkpointId: String, pattern: Pattern): AtomicFile =
        AtomicFile(File(directory, "checkpoint-${patternDigest(pattern)}-${pattern.revision}-$projectId-$checkpointId.json"))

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
