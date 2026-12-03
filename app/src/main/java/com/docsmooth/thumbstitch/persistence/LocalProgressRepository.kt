package com.docsmooth.thumbstitch.persistence

import androidx.core.util.AtomicFile
import com.docsmooth.thumbstitch.domain.Pattern
import java.io.File
import java.security.MessageDigest

class LocalProgressRepository(private val directory: File) : ProgressRepository {
    override fun load(pattern: Pattern): SavedProgress? {
        val file = fileFor(pattern)
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        return file.openRead().bufferedReader(Charsets.UTF_8).use { ProgressCodec.read(pattern, it) }
    }

    override fun save(state: SavedProgress) {
        val file = fileFor(state.progress.pattern)
        val stream = file.startWrite()
        try {
            val writer = stream.writer(Charsets.UTF_8)
            ProgressCodec.write(state, writer)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    private fun fileFor(pattern: Pattern): AtomicFile {
        val digest = MessageDigest.getInstance("SHA-256").digest(pattern.id.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return AtomicFile(File(directory, "progress-$name-${pattern.revision}.json"))
    }
}
