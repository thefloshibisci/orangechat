package me.rerere.rikkahub.theme.packageio

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_THEME_ZIP_BYTES = 512_000

/**
 * Copies a SAF document into a bounded temporary file and validates it as a v1 declarative theme
 * package. Used by the plugin-import entry so a v1 theme ZIP picked from the plugin manager is
 * recognised instead of being parsed as a plugin manifest.
 */
suspend fun loadThemePackageFromUri(
    context: Context,
    uri: Uri,
): ValidatedThemePackage = withContext(Dispatchers.IO) {
    val temporary = File.createTempFile("theme-import-", ".zip", context.cacheDir)
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            temporary.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_THEME_ZIP_BYTES) { "主题包超过 512 KB 限制" }
                    output.write(buffer, 0, count)
                }
            }
        }
        ThemePackageReader().read(temporary)
    } finally {
        temporary.delete()
    }
}
