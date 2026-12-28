package me.rerere.rikkahub.data.sync

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal const val MAX_BACKUP_ARCHIVE_BYTES = 2L * 1024 * 1024 * 1024

internal data class BackupArchiveLimits(
    val entries: Int = 25_000,
    val compressedBytes: Long = MAX_BACKUP_ARCHIVE_BYTES,
    val unpackedBytes: Long = 2L * 1024 * 1024 * 1024,
    val metadataBytes: Long = 20L * 1024 * 1024,
)

internal class BoundedBackupZipOutputStream(
    output: OutputStream,
    private val limits: BackupArchiveLimits = BackupArchiveLimits(),
) : ZipOutputStream(LimitedOutputStream(output, limits.compressedBytes)) {
    private var entryCount = 0
    private var totalUnpackedBytes = 0L
    private var currentEntryName: String? = null
    private var currentEntryBytes = 0L

    override fun putNextEntry(e: ZipEntry) {
        check(entryCount < limits.entries) { "备份包含过多文件，无法在应用中恢复" }
        super.putNextEntry(e)
        entryCount++
        currentEntryName = e.name
        currentEntryBytes = 0
    }

    override fun closeEntry() {
        super.closeEntry()
        currentEntryName = null
        currentEntryBytes = 0
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        val entryName = currentEntryName
        val nextTotal = totalUnpackedBytes + length
        check(nextTotal >= totalUnpackedBytes && nextTotal <= limits.unpackedBytes) {
            "备份解压后超过应用恢复上限"
        }
        val nextEntry = currentEntryBytes + length
        check(nextEntry >= currentEntryBytes) { "备份文件大小超出支持范围" }
        if (entryName == "settings.json" || entryName == "plugin_settings.json") {
            check(nextEntry <= limits.metadataBytes) { "备份设置文件超过应用恢复上限" }
        }
        super.write(buffer, offset, length)
        totalUnpackedBytes = nextTotal
        currentEntryBytes = nextEntry
    }

    override fun write(value: Int) {
        write(byteArrayOf(value.toByte()), 0, 1)
    }
}

internal class LimitedOutputStream(
    output: OutputStream,
    private val limit: Long,
) : java.io.FilterOutputStream(output) {
    private var bytesWritten = 0L

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        val next = bytesWritten + length
        check(next >= bytesWritten && next <= limit) { "备份压缩文件超过应用存储上限" }
        out.write(buffer, offset, length)
        bytesWritten = next
    }

    override fun write(value: Int) {
        if (bytesWritten >= limit) error("备份压缩文件超过应用存储上限")
        out.write(value)
        bytesWritten++
    }
}

internal object VerifiedBackupWriter {
    private val limits = BackupArchiveLimits()

    data class Checksum(
        val size: Long,
        val sha256: ByteArray,
    ) {
        fun matches(other: Checksum): Boolean =
            size == other.size && sha256.contentEquals(other.sha256)
    }

    fun validateArchive(file: File, checkActive: () -> Unit = {}) {
        check(file.isFile) { "备份文件不存在" }
        check(file.length() <= MAX_BACKUP_ARCHIVE_BYTES) { "备份压缩文件超过应用存储上限" }
        ZipFile(file).use { zip ->
            check(zip.getEntry("settings.json") != null) { "备份缺少设置文件" }
            val entries = zip.entries()
            val buffer = ByteArray(BUFFER_SIZE)
            var entryCount = 0
            var totalSize = 0L
            while (entries.hasMoreElements()) {
                checkActive()
                entryCount++
                check(entryCount <= limits.entries) { "备份包含过多文件，无法在应用中恢复" }
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val crc = CRC32()
                var entrySize = 0L
                zip.getInputStream(entry).use { input ->
                    while (true) {
                        checkActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        crc.update(buffer, 0, count)
                        entrySize += count
                        check(entrySize <= limits.unpackedBytes - totalSize) {
                            "备份解压后超过应用恢复上限"
                        }
                    }
                }
                check(entry.size < 0 || entrySize == entry.size) { "备份压缩包大小校验失败" }
                check(entry.crc < 0 || crc.value == entry.crc) { "备份压缩包完整性校验失败" }
                if (entry.name == "settings.json" || entry.name == "plugin_settings.json") {
                    check(entrySize <= limits.metadataBytes) { "备份设置文件超过应用恢复上限" }
                }
                totalSize += entrySize
            }
        }
    }

    fun copyAndVerify(
        file: File,
        output: () -> OutputStream,
        readBack: () -> InputStream,
        checkActive: () -> Unit = {},
    ): Checksum {
        validateArchive(file, checkActive)
        val written = output().use { destination ->
            file.inputStream().use { source ->
                copyWithDigest(source, destination, checkActive)
            }
        }
        check(written.size == file.length()) { "备份写入长度不一致，保留原备份" }

        val stored = readBack().use { digest(it, checkActive) }
        check(written.matches(stored)) { "备份写入校验失败，保留原备份" }
        return written
    }

    private fun copyWithDigest(
        input: InputStream,
        output: OutputStream,
        checkActive: () -> Unit,
    ): Checksum {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        var size = 0L
        while (true) {
            checkActive()
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
            digest.update(buffer, 0, count)
            size += count
        }
        return Checksum(size, digest.digest())
    }

    private fun digest(input: InputStream, checkActive: () -> Unit): Checksum {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        var size = 0L
        while (true) {
            checkActive()
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
            size += count
        }
        return Checksum(size, digest.digest())
    }

    private const val BUFFER_SIZE = 64 * 1024
}
