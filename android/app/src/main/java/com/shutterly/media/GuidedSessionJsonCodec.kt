package com.shutterly.media

/** Pure Kotlin RFC-8259 JSON codec for guided reference/session persistence. */
internal object GuidedSessionJsonCodec {
  private const val SCHEMA_VERSION = 1

  fun encodeReferences(references: List<GuidedReference>): String {
    val sb = StringBuilder(references.size * 384 + 32)
    sb.append("{\"version\":").append(SCHEMA_VERSION).append(",\"references\":[")
    references.forEachIndexed { index, reference ->
      if (index > 0) sb.append(',')
      appendReference(sb, reference)
    }
    sb.append("]}")
    return sb.toString()
  }

  fun decodeReferences(rawJson: String?): List<GuidedReference> {
    if (rawJson.isNullOrBlank()) return emptyList()
    return runCatching {
      val root = MiniJson.parse(rawJson) as? Map<*, *> ?: return emptyList()
      val items = root["references"] as? List<*> ?: return emptyList()
      items.mapNotNull { entry -> (entry as? Map<*, *>)?.let(::parseReference) }
    }.getOrDefault(emptyList())
  }

  fun encodeSessions(sessions: List<GuidedSession>): String {
    val sb = StringBuilder(sessions.size * 256 + 32)
    sb.append("{\"version\":").append(SCHEMA_VERSION).append(",\"sessions\":[")
    sessions.forEachIndexed { index, session ->
      if (index > 0) sb.append(',')
      appendSession(sb, session)
    }
    sb.append("]}")
    return sb.toString()
  }

  fun decodeSessions(rawJson: String?): List<GuidedSession> {
    if (rawJson.isNullOrBlank()) return emptyList()
    return runCatching {
      val root = MiniJson.parse(rawJson) as? Map<*, *> ?: return emptyList()
      val items = root["sessions"] as? List<*> ?: return emptyList()
      items.mapNotNull { entry -> (entry as? Map<*, *>)?.let(::parseSession) }
    }.getOrDefault(emptyList())
  }

  private fun appendReference(sb: StringBuilder, reference: GuidedReference) {
    sb.append('{')
    sb.appendField("id", reference.id, first = true)
    sb.appendField("title", reference.title)
    sb.appendField("imageUri", reference.imageUri)
    sb.appendNullableStringField("thumbnailUri", reference.thumbnailUri)
    sb.appendIntField("widthPx", reference.widthPx)
    sb.appendIntField("heightPx", reference.heightPx)
    sb.appendFloatField("aspectRatio", reference.aspectRatio)
    sb.appendNullableStringField("sourceDisplayName", reference.sourceDisplayName)
    sb.appendNullableStringField("sourceUri", reference.sourceUri)
    sb.appendStringArrayField("tags", reference.tags)
    sb.appendField("analysisState", reference.analysisState.name)
    sb.append(",\"signature\":")
    appendSignature(sb, reference.signature)
    sb.appendLongField("createdAtMs", reference.createdAtMs)
    sb.appendLongField("updatedAtMs", reference.updatedAtMs)
    sb.append('}')
  }

  private fun appendSignature(sb: StringBuilder, signature: ReferenceSignature?) {
    if (signature == null) {
      sb.append("null")
      return
    }
    sb.append('{')
    sb.appendIntField("schemaVersion", signature.schemaVersion, first = true)
    sb.appendFloatField("confidence", signature.confidence)
    sb.append(",\"faceBounds\":")
    appendRect(sb, signature.faceBounds)
    sb.append(",\"bodyBounds\":")
    appendRect(sb, signature.bodyBounds)
    sb.appendNullableStringField("personMaskUri", signature.personMaskUri)
    sb.append(",\"landmarks\":[")
    signature.landmarks.forEachIndexed { index, landmark ->
      if (index > 0) sb.append(',')
      sb.append('{')
      sb.appendFloatField("x", landmark.x, first = true)
      sb.appendFloatField("y", landmark.y)
      sb.appendNullableFloatField("z", landmark.z)
      sb.appendNullableFloatField("visibility", landmark.visibility)
      sb.append('}')
    }
    sb.append("]}")
  }

  private fun appendRect(sb: StringBuilder, rect: NormalizedRect?) {
    if (rect == null) {
      sb.append("null")
      return
    }
    sb.append('{')
    sb.appendFloatField("left", rect.left, first = true)
    sb.appendFloatField("top", rect.top)
    sb.appendFloatField("right", rect.right)
    sb.appendFloatField("bottom", rect.bottom)
    sb.append('}')
  }

  private fun appendSession(sb: StringBuilder, session: GuidedSession) {
    sb.append('{')
    sb.appendField("id", session.id, first = true)
    sb.appendField("title", session.title)
    sb.appendStringArrayField("referenceIds", session.referenceIds)
    sb.appendNullableStringField("activeReferenceId", session.activeReferenceId)
    sb.appendField("status", session.status.name)
    sb.append(",\"attempts\":[")
    session.attempts.forEachIndexed { index, attempt ->
      if (index > 0) sb.append(',')
      appendAttempt(sb, attempt)
    }
    sb.append(']')
    sb.appendLongField("startedAtMs", session.startedAtMs)
    sb.appendLongField("updatedAtMs", session.updatedAtMs)
    sb.appendNullableLongField("completedAtMs", session.completedAtMs)
    sb.append('}')
  }

  private fun appendAttempt(sb: StringBuilder, attempt: GuidedAttempt) {
    sb.append('{')
    sb.appendField("attemptId", attempt.attemptId, first = true)
    sb.appendField("mediaUri", attempt.mediaUri)
    sb.appendLongField("capturedAtMs", attempt.capturedAtMs)
    sb.appendNullableFloatField("matchScore", attempt.matchScore)
    sb.appendBooleanField("autoCaptured", attempt.autoCaptured)
    sb.appendField("lensFacing", attempt.lensFacing)
    sb.appendNullableStringField("referenceId", attempt.referenceId)
    sb.append('}')
  }

  private fun parseReference(map: Map<*, *>): GuidedReference? {
    val id = map.string("id") ?: return null
    val title = map.string("title") ?: return null
    val imageUri = map.string("imageUri") ?: return null
    val widthPx = (map["widthPx"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
    val heightPx = (map["heightPx"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
    val storedAspectRatio = (map["aspectRatio"] as? Number)?.toFloat()
    val aspectRatio =
        storedAspectRatio?.takeIf { it.isFinite() && it > 0f }
            ?: if (heightPx > 0) widthPx.toFloat() / heightPx else 1f
    val storedState =
        ReferenceAnalysisState.entries.firstOrNull { it.name == map.string("analysisState") }
            ?: ReferenceAnalysisState.PENDING
    val parsedSignature = parseSignature(map["signature"])
    // Hand-edited/corrupt JSON must not violate the READY ⇔ non-null signature invariant.
    val analysisState =
        if (storedState == ReferenceAnalysisState.READY && parsedSignature == null) {
          ReferenceAnalysisState.PENDING
        } else {
          storedState
        }
    val signature = parsedSignature.takeIf { analysisState == ReferenceAnalysisState.READY }

    return GuidedReference(
        id = id,
        title = title,
        imageUri = imageUri,
        thumbnailUri = map.string("thumbnailUri"),
        widthPx = widthPx,
        heightPx = heightPx,
        aspectRatio = aspectRatio,
        sourceDisplayName = map.string("sourceDisplayName"),
        sourceUri = map.string("sourceUri"),
        tags = map.stringList("tags"),
        analysisState = analysisState,
        signature = signature,
        createdAtMs = (map["createdAtMs"] as? Number)?.toLong() ?: 0L,
        updatedAtMs = (map["updatedAtMs"] as? Number)?.toLong() ?: 0L,
    )
  }

  private fun parseSignature(raw: Any?): ReferenceSignature? {
    val map = raw as? Map<*, *> ?: return null
    val landmarks =
        (map["landmarks"] as? List<*>).orEmpty().mapNotNull { entry ->
          val landmark = entry as? Map<*, *> ?: return@mapNotNull null
          val x = (landmark["x"] as? Number)?.toFloat() ?: return@mapNotNull null
          val y = (landmark["y"] as? Number)?.toFloat() ?: return@mapNotNull null
          NormalizedLandmark(
              x = x,
              y = y,
              z = (landmark["z"] as? Number)?.toFloat(),
              visibility = (landmark["visibility"] as? Number)?.toFloat(),
          )
        }

    return ReferenceSignature(
        schemaVersion =
            (map["schemaVersion"] as? Number)?.toInt()
                ?: ReferenceSignature.CURRENT_SCHEMA_VERSION,
        landmarks = landmarks,
        faceBounds = parseRect(map["faceBounds"]),
        bodyBounds = parseRect(map["bodyBounds"]),
        personMaskUri = map.string("personMaskUri"),
        confidence = ((map["confidence"] as? Number)?.toFloat() ?: 0f).coerceIn(0f, 1f),
    )
        // An empty/garbage signature object carries no usable matching data: treat it as absent so
        // the reference degrades to PENDING instead of claiming to be READY.
        .takeIf {
          landmarks.isNotEmpty() ||
              it.faceBounds != null ||
              it.bodyBounds != null ||
              it.personMaskUri != null
        }
  }

  private fun parseRect(raw: Any?): NormalizedRect? {
    val map = raw as? Map<*, *> ?: return null
    val left = (map["left"] as? Number)?.toFloat() ?: return null
    val top = (map["top"] as? Number)?.toFloat() ?: return null
    val right = (map["right"] as? Number)?.toFloat() ?: return null
    val bottom = (map["bottom"] as? Number)?.toFloat() ?: return null
    return NormalizedRect(left = left, top = top, right = right, bottom = bottom)
  }

  private fun parseSession(map: Map<*, *>): GuidedSession? {
    val id = map.string("id") ?: return null
    val title = map.string("title") ?: return null
    val referenceIds = map.stringList("referenceIds")
    val status =
        GuidedSessionStatus.entries.firstOrNull { it.name == map.string("status") }
            ?: GuidedSessionStatus.ACTIVE
    val attempts =
        (map["attempts"] as? List<*>).orEmpty().mapNotNull { entry ->
          (entry as? Map<*, *>)?.let(::parseAttempt)
        }

    return GuidedSession(
        id = id,
        title = title,
        referenceIds = referenceIds,
        activeReferenceId = map.string("activeReferenceId")?.takeIf { it in referenceIds },
        attempts = attempts,
        status = status,
        startedAtMs = (map["startedAtMs"] as? Number)?.toLong() ?: 0L,
        updatedAtMs = (map["updatedAtMs"] as? Number)?.toLong() ?: 0L,
        completedAtMs = (map["completedAtMs"] as? Number)?.toLong(),
    )
  }

  private fun parseAttempt(map: Map<*, *>): GuidedAttempt? {
    val attemptId = map.string("attemptId") ?: return null
    val mediaUri = map.string("mediaUri") ?: return null
    return GuidedAttempt(
        attemptId = attemptId,
        mediaUri = mediaUri,
        capturedAtMs = (map["capturedAtMs"] as? Number)?.toLong() ?: 0L,
        matchScore = (map["matchScore"] as? Number)?.toFloat()?.coerceIn(0f, 1f),
        autoCaptured = map["autoCaptured"] as? Boolean ?: false,
        lensFacing =
            if ((map.string("lensFacing") ?: GuidedAttempt.LENS_FACING_BACK).equals(
                GuidedAttempt.LENS_FACING_FRONT,
                ignoreCase = true,
            )) {
              GuidedAttempt.LENS_FACING_FRONT
            } else {
              GuidedAttempt.LENS_FACING_BACK
            },
        referenceId = map.string("referenceId"),
    )
  }

  private fun Map<*, *>.string(key: String): String? =
      (this[key] as? String)?.trim()?.takeIf(String::isNotEmpty)

  private fun Map<*, *>.stringList(key: String): List<String> =
      (this[key] as? List<*>).orEmpty().mapNotNull { entry ->
        (entry as? String)?.trim()?.takeIf(String::isNotEmpty)
      }

  private fun StringBuilder.appendField(key: String, value: String, first: Boolean = false) {
    if (!first) appendComma()
    MiniJson.appendString(this, key)
    append(':')
    MiniJson.appendString(this, value)
  }

  private fun StringBuilder.appendNullableStringField(
      key: String,
      value: String?,
      first: Boolean = false,
  ) {
    if (!first) appendComma()
    MiniJson.appendString(this, key)
    append(':')
    if (value == null) append("null") else MiniJson.appendString(this, value)
  }

  private fun StringBuilder.appendStringArrayField(key: String, values: List<String>) {
    appendComma()
    MiniJson.appendString(this, key)
    append(":[")
    values.forEachIndexed { index, value ->
      if (index > 0) append(',')
      MiniJson.appendString(this, value)
    }
    append(']')
  }

  private fun StringBuilder.appendIntField(key: String, value: Int, first: Boolean = false) {
    if (!first) appendComma()
    MiniJson.appendString(this, key)
    append(':').append(value)
  }

  private fun StringBuilder.appendLongField(key: String, value: Long) {
    appendComma()
    MiniJson.appendString(this, key)
    append(':').append(value)
  }

  private fun StringBuilder.appendNullableLongField(key: String, value: Long?) {
    appendComma()
    MiniJson.appendString(this, key)
    append(':').append(value?.toString() ?: "null")
  }

  private fun StringBuilder.appendFloatField(key: String, value: Float, first: Boolean = false) {
    if (!first) appendComma()
    MiniJson.appendString(this, key)
    append(':')
    if (!value.isFinite()) append("0") else append(value)
  }

  private fun StringBuilder.appendNullableFloatField(key: String, value: Float?) {
    appendComma()
    MiniJson.appendString(this, key)
    append(':')
    if (value == null || !value.isFinite()) append("null") else append(value)
  }

  private fun StringBuilder.appendBooleanField(key: String, value: Boolean) {
    appendComma()
    MiniJson.appendString(this, key)
    append(':').append(value)
  }

  private fun StringBuilder.appendComma() {
    append(',')
  }
}
