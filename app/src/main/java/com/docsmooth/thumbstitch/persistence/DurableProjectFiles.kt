package com.docsmooth.thumbstitch.persistence

import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.READ
import java.security.MessageDigest

internal class DurableProjectFiles(
    private val directory: File,
    private val syncDirectory: (File) -> Unit = { file ->
        FileChannel.open(file.toPath(), READ).use { it.force(true) }
    },
) {
    fun replace(file: File, bytes: ByteArray) {
        val stage = Files.createTempFile(directory.toPath(), file.name + ".stage-", ".tmp")
        try {
            FileOutputStream(stage.toFile()).use {
                it.write(bytes)
                it.fd.sync()
            }
            Files.move(stage, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            sync()
        } finally {
            Files.deleteIfExists(stage)
        }
    }

    fun sync() = syncDirectory(directory)
}

internal fun ByteArray.saveDigest(): String =
    MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it.toInt() and 0xff) }
