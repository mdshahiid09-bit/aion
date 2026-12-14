package com.aion.assistant.core.models

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class DownloadProgress(
    val modelId: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val speedMbps: Float,
    val isPaused: Boolean = false,
    val error: String? = null
)

data class InstalledModel(
    val name: String,
    val filePath: String,
    val sizeMb: Long,
    val sha256Short: String
)

class ModelDownloadManager(private val context: Context) {
    val modelsDir: File = File(context.filesDir, "models").apply { mkdirs() }

    private val _activeDownload = MutableStateFlow<DownloadProgress?>(null)
    val activeDownload: StateFlow<DownloadProgress?> = _activeDownload.asStateFlow()

    private val _installedModels = MutableStateFlow<List<InstalledModel>>(emptyList())
    val installedModels: StateFlow<List<InstalledModel>> = _installedModels.asStateFlow()

    private var downloadJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        refreshInstalledModels()
    }

    fun refreshInstalledModels() {
        val list = modelsDir.listFiles { f -> f.isFile && f.name.endsWith(".gguf", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                InstalledModel(
                    name = f.name,
                    filePath = f.absolutePath,
                    sizeMb = f.length() / (1024L * 1024L),
                    sha256Short = readCachedHash(f)
                )
            } ?: emptyList()
        _installedModels.value = list
    }

    private fun readCachedHash(file: File): String {
        val hashFile = File(file.parentFile, "${file.name}.sha256")
        return if (hashFile.exists()) hashFile.readText().trim().take(12) else "unverified"
    }

    fun startOrResumeDownload(model: CatalogModel) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val partFile = File(modelsDir, "${model.fileName}.part")
            val finalFile = File(modelsDir, model.fileName)
            var existingBytes = if (partFile.exists()) partFile.length() else 0L

            try {
                val url = URL(model.downloadUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 20000
                    readTimeout = 30000
                    if (existingBytes > 0) {
                        setRequestProperty("Range", "bytes=$existingBytes-")
                    }
                }

                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    _activeDownload.value = DownloadProgress(model.id, existingBytes, 0L, 0f, error = "HTTP $code")
                    return@launch
                }

                if (code == HttpURLConnection.HTTP_OK) {
                    existingBytes = 0L
                }

                val contentLength = conn.contentLengthLong
                val totalBytes = if (contentLength > 0) existingBytes + contentLength else model.sizeMb * 1024L * 1024L

                var downloaded = existingBytes
                val startTime = System.currentTimeMillis()
                var lastEmit = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(partFile, code == HttpURLConnection.HTTP_PARTIAL).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 350L) {
                                val elapsedSec = ((now - startTime) / 1000f).coerceAtLeast(0.1f)
                                val speedMb = ((downloaded - existingBytes) / (1024f * 1024f)) / elapsedSec
                                _activeDownload.value = DownloadProgress(model.id, downloaded, totalBytes, speedMb)
                                lastEmit = now
                            }
                        }
                    }
                }

                if (!isActive) {
                    _activeDownload.value = DownloadProgress(model.id, downloaded, totalBytes, 0f, isPaused = true)
                    return@launch
                }

                // Verify GGUF magic header & compute SHA-256
                val header = ByteArray(4)
                partFile.inputStream().use { it.read(header) }
                if (String(header) != "GGUF") {
                    partFile.delete()
                    _activeDownload.value = DownloadProgress(model.id, 0, totalBytes, 0f, error = "Corrupt download: not a valid GGUF file")
                    return@launch
                }

                if (finalFile.exists()) finalFile.delete()
                partFile.renameTo(finalFile)
                val sha = computeSha256(finalFile)
                File(modelsDir, "${finalFile.name}.sha256").writeText(sha)

                _activeDownload.value = null
                refreshInstalledModels()
            } catch (e: CancellationException) {
                _activeDownload.value = _activeDownload.value?.copy(isPaused = true, speedMbps = 0f)
            } catch (e: Exception) {
                _activeDownload.value = DownloadProgress(model.id, existingBytes, 0L, 0f, error = e.message ?: "Download failed")
            }
        }
    }

    fun pauseDownload() {
        downloadJob?.cancel()
    }

    fun cancelDownload(model: CatalogModel) {
        downloadJob?.cancel()
        File(modelsDir, "${model.fileName}.part").delete()
        _activeDownload.value = null
    }

    fun deleteModel(filePath: String) {
        val f = File(filePath)
        f.delete()
        File(f.parentFile, "${f.name}.sha256").delete()
        refreshInstalledModels()
    }

    suspend fun importLocalGguf(uri: Uri, displayName: String): Result<InstalledModel> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = if (displayName.endsWith(".gguf", ignoreCase = true)) displayName else "$displayName.gguf"
            val dest = File(modelsDir, safeName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(4)
                val readHeader = input.read(header)
                if (readHeader < 4 || String(header) != "GGUF") {
                    error("Selected file is not a valid GGUF model.")
                }
                FileOutputStream(dest).use { out ->
                    out.write(header)
                    input.copyTo(out, 64 * 1024)
                }
            } ?: error("Unable to open selected file.")

            val sha = computeSha256(dest)
            File(modelsDir, "${dest.name}.sha256").writeText(sha)
            refreshInstalledModels()
            InstalledModel(dest.name, dest.absolutePath, dest.length() / (1024L * 1024L), sha.take(12))
        }
    }

    private fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
