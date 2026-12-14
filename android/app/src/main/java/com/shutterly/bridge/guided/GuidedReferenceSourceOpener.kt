package com.shutterly.bridge.guided

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/** Opened stream plus the picker's display name (when available) for a reference source URI. */
data class OpenedGuidedReferenceSource(
    val inputStream: InputStream,
    val displayName: String? = null,
)

/** Thin resolver that opens Android Photo Picker `content://` URIs or file paths as streams. */
fun interface GuidedReferenceSourceOpener {
  fun open(sourceUri: String): OpenedGuidedReferenceSource
}

class AndroidGuidedReferenceSourceOpener(
    private val context: Context,
    private val contentResolverProvider: (Context) -> ContentResolver = { it.contentResolver },
) : GuidedReferenceSourceOpener {

  override fun open(sourceUri: String): OpenedGuidedReferenceSource {
    val trimmed = sourceUri.trim()
    require(trimmed.isNotEmpty()) { "sourceUri must not be blank." }
    return when (val scheme = parseScheme(trimmed)) {
      null -> openFile(trimmed, File(trimmed).name)
      "file" -> {
        val path =
            when {
              trimmed.startsWith("file://") -> trimmed.removePrefix("file://")
              trimmed.startsWith("file:") -> trimmed.removePrefix("file:")
              else -> throw IllegalArgumentException("Invalid file URI: $trimmed")
            }.ifEmpty { throw IllegalArgumentException("Invalid file URI: $trimmed") }
        openFile(path, File(path).name)
      }
      "content" -> {
        val uri = Uri.parse(trimmed)
        val resolver = contentResolverProvider(context)
        val stream =
            resolver.openInputStream(uri)
                ?: throw IOException("Unable to open reference source: $trimmed")
        OpenedGuidedReferenceSource(stream, queryDisplayName(resolver, uri))
      }
      else ->
          throw IllegalArgumentException(
              "Unsupported reference source URI scheme '$scheme'.",
          )
    }
  }

  private fun parseScheme(uri: String): String? {
    val colon = uri.indexOf(':')
    if (colon <= 0) return null
    val candidate = uri.substring(0, colon)
    if (!candidate.matches(SCHEME_PATTERN)) return null
    return candidate.lowercase()
  }

  private fun openFile(path: String, displayName: String): OpenedGuidedReferenceSource {
    val file = File(path)
    if (!file.isFile) {
      throw IOException("Reference source file does not exist: $path")
    }
    return OpenedGuidedReferenceSource(FileInputStream(file), displayName.takeIf(String::isNotBlank))
  }

  private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
      runCatching {
            resolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                  if (!cursor.moveToFirst()) return@use null
                  val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                  if (index < 0) return@use null
                  cursor.getString(index)?.trim()?.takeIf(String::isNotEmpty)
                }
          }
          .getOrNull()

  private companion object {
    val SCHEME_PATTERN = Regex("[a-zA-Z][a-zA-Z0-9+.-]*")
  }
}
