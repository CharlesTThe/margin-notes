package app.margin.core

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** A note as read from storage, with a fingerprint of its exact bytes to detect changes made in the meantime. */
data class StoredNote(val text: String, val version: String)

class UnreadableNoteException(path: String, reason: String) : RuntimeException("$path cannot be read safely: $reason")

/**
 * Where notes live. The app's one writes into Documents/Margin on the phone;
 * [FileNoteStore] does the same on any file system, so the rules are tested on the laptop.
 */
interface NoteStore {
    /** The note, or null only when the file is certainly absent. Throws when it exists but cannot be read safely. */
    fun read(path: String): StoredNote?

    /** Writes [text] only if the file is still at [expectedVersion] (null: must not exist yet). Returns false if it changed. */
    fun replace(path: String, text: String, expectedVersion: String?): Boolean
}

class FileNoteStore(private val root: Path) : NoteStore {
    // One lock per note, so two saves inside the app (a Save and an outbox retry) never interleave their check and swap.
    private val locks = ConcurrentHashMap<Path, Any>()

    override fun read(path: String): StoredNote? {
        val file = root.resolve(path)
        // Files.exists is also false when existence "cannot be determined"; only a certain absence may count as no note.
        if (Files.notExists(file)) return null
        val bytes = Files.readAllBytes(file)
        return StoredNote(decodeStrict(bytes, path), fingerprint(bytes))
    }

    override fun replace(path: String, text: String, expectedVersion: String?): Boolean {
        val target = root.resolve(path).normalize()
        Files.createDirectories(target.parent) // a missing folder is recreated
        // Hidden (starts with a dot) so the sync app skips it, and unique per write so two writers never share one.
        val temp = Files.createTempFile(target.parent, ".${target.fileName}.", ".tmp")
        try {
            Durable.write(temp, text.toByteArray(Charsets.UTF_8))
            synchronized(locks.computeIfAbsent(target) { Any() }) {
                // Checked right before the swap. An edit by another program in the instant between check and swap
                // can still be overwritten: a file system offers no lock across apps, so this is best effort.
                val current = if (Files.exists(target)) fingerprint(Files.readAllBytes(target)) else null
                if (current != expectedVersion) return false
                if (expectedVersion == null) {
                    // A new note must never replace a file that appeared in the meantime.
                    try {
                        Files.move(temp, target)
                    } catch (e: FileAlreadyExistsException) {
                        return false
                    }
                } else {
                    try {
                        Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    } catch (e: AtomicMoveNotSupportedException) {
                        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
                    }
                }
                return true
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    companion object {
        fun fingerprint(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        /** Refuses text that is not valid UTF-8, instead of silently replacing characters and writing the damage back. */
        private fun decodeStrict(bytes: ByteArray, path: String): String = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            throw UnreadableNoteException(path, "not valid UTF-8")
        }
    }
}

/** Writes that reach the storage itself before returning, so a rename after them never points at lost data. */
internal object Durable {
    fun write(file: Path, bytes: ByteArray) {
        FileChannel.open(file, StandardOpenOption.WRITE, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING).use { ch ->
            val buf = ByteBuffer.wrap(bytes)
            while (buf.hasRemaining()) ch.write(buf)
            ch.force(true)
        }
    }

    /** Copies [from] over [to] and waits until the copy is on the storage, so the original may then be deleted. */
    fun copy(from: Path, to: Path) {
        Files.copy(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        FileChannel.open(to, StandardOpenOption.WRITE).use { it.force(true) }
    }
}
