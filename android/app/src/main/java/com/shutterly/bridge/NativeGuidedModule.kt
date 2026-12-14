package com.shutterly.bridge

import android.app.Activity
import android.content.Intent
import android.util.Log
import com.facebook.react.bridge.ActivityEventListener
import com.facebook.react.bridge.BaseActivityEventListener
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableArray
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.ReadableType
import com.facebook.react.bridge.WritableMap
import com.facebook.react.module.annotations.ReactModule
import com.shutterly.bridge.generated.NativeGuidedSpec
import com.shutterly.bridge.guided.AndroidGuidedReferenceSourceOpener
import com.shutterly.bridge.guided.GuidedBridgeMapper
import com.shutterly.bridge.guided.GuidedReferenceSourceOpener
import com.shutterly.camera.CameraSessionManager
import com.shutterly.guided.GuidanceSnapshot
import com.shutterly.guided.GuidedCaptureOutcome
import com.shutterly.guided.GuidedReferencePreparationService
import com.shutterly.guided.GuidedRuntimeSettingsPatch
import com.shutterly.guided.GuidedSessionController
import com.shutterly.guided.GuidedSessionCoordinator
import com.shutterly.guided.GuidedSessionListener
import com.shutterly.guided.GuidedSessionUpdateReason
import com.shutterly.guided.GuidedStartSessionRequest
import com.shutterly.media.DataStoreGuidedSessionRepository
import com.shutterly.media.GuidedSession
import com.shutterly.media.GuidedSessionRepository
import com.shutterly.media.ImportGuidedReferenceStreamRequest
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Event sink abstraction allowing JVM unit tests to verify guided TurboModule emissions. */
interface GuidedBridgeEventSink {
  fun emitGuidanceUpdated(payload: WritableMap)

  fun emitGuidedCaptureCompleted(payload: WritableMap)

  fun emitGuidedSessionUpdated(payload: WritableMap)
}

/**
 * Thin TurboModule adapter forwarding guided reference management, session lifecycle, auto-capture
 * configuration, manual override, and compact guidance events to [GuidedSessionController],
 * [GuidedSessionRepository], and [GuidedReferencePreparationService]. Holds no CV or matching logic.
 */
@ReactModule(name = NativeGuidedSpec.NAME)
class NativeGuidedModule(
    private val reactContext: ReactApplicationContext,
    private val repository: GuidedSessionRepository? = null,
    private val coordinator: GuidedSessionController? = null,
    private val preparationService: GuidedReferencePreparationService? = null,
    private val sourceOpener: GuidedReferenceSourceOpener? = null,
    private val mapper: GuidedBridgeMapper = GuidedBridgeMapper(),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val eventSink: GuidedBridgeEventSink? = null,
) : NativeGuidedSpec(reactContext) {

  private val scope = CoroutineScope(SupervisorJob() + dispatcher)
  private val pickerRequestCodeCounter = AtomicInteger(0)
  private val pendingPickerPromises = ConcurrentHashMap<Int, Promise>()

  private val pickerActivityListener: ActivityEventListener =
      object : BaseActivityEventListener() {
        override fun onActivityResult(
            activity: Activity,
            requestCode: Int,
            resultCode: Int,
            data: Intent?,
        ) {
          val promise = pendingPickerPromises.remove(requestCode) ?: return
          if (resultCode != Activity.RESULT_OK) {
            promise.resolve("")
            return
          }
          val uri = data?.data
          if (uri == null) {
            promise.reject(ERROR_IO, "Image picker returned no URI.")
          } else {
            promise.resolve(uri.toString())
          }
        }
      }

  init {
    reactContext.addActivityEventListener(pickerActivityListener)
  }

  private val repositoryDelegate: GuidedSessionRepository by lazy {
    repository ?: DataStoreGuidedSessionRepository.getInstance(reactApplicationContext)
  }

  private val preparationDelegate: GuidedReferencePreparationService by lazy {
    preparationService
        ?: GuidedReferencePreparationService(reactApplicationContext, repositoryDelegate)
  }

  private val sourceOpenerDelegate: GuidedReferenceSourceOpener by lazy {
    sourceOpener ?: AndroidGuidedReferenceSourceOpener(reactApplicationContext)
  }

  private val guidedListener =
      object : GuidedSessionListener {
        override fun onGuidanceUpdated(
            sessionId: String,
            referenceId: String,
            snapshot: GuidanceSnapshot,
        ) {
          emitSafe("onGuidanceUpdated") {
            val payload = mapper.toWritableMap(snapshot, sessionId, referenceId)
            val sink = eventSink
            if (sink != null) sink.emitGuidanceUpdated(payload) else emitOnGuidanceUpdated(payload)
          }
        }

        override fun onGuidedCaptureCompleted(
            sessionId: String?,
            attemptId: String?,
            outcome: GuidedCaptureOutcome,
        ) {
          emitSafe("onGuidedCaptureCompleted") {
            val payload = mapper.toWritableMap(outcome, sessionId, attemptId)
            val sink = eventSink
            if (sink != null) {
              sink.emitGuidedCaptureCompleted(payload)
            } else {
              emitOnGuidedCaptureCompleted(payload)
            }
          }
        }

        override fun onGuidedSessionUpdated(
            session: GuidedSession,
            reason: GuidedSessionUpdateReason,
        ) {
          emitSafe("onGuidedSessionUpdated") {
            val payload = mapper.toWritableMap(session, reason)
            val sink = eventSink
            if (sink != null) {
              sink.emitGuidedSessionUpdated(payload)
            } else {
              emitOnGuidedSessionUpdated(payload)
            }
          }
        }
      }

  private val coordinatorLazy =
      lazy {
        val delegate =
            coordinator
                ?: GuidedSessionCoordinator(
                    context = reactApplicationContext,
                    cameraSessionManager = CameraSessionManager.getInstance(reactApplicationContext),
                    repository = repositoryDelegate,
                    scope = scope,
                )
        delegate.listener = guidedListener
        delegate
      }

  private val coordinatorDelegate: GuidedSessionController by coordinatorLazy

  override fun listReferences(promise: Promise) {
    scope.launch {
      try {
        promise.resolve(mapper.toWritableArray(repositoryDelegate.listReferences()))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to list guided references", t)
      }
    }
  }

  override fun importReference(request: ReadableMap, promise: Promise) {
    val parsed =
        try {
          parseImportRequest(request)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message ?: "Invalid import request.", e)
          return
        }
    scope.launch {
      try {
        val opened = sourceOpenerDelegate.open(parsed.sourceUri)
        val displayName =
            parsed.displayName
                ?: opened.displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: defaultDisplayName(parsed.sourceUri)
        val imported =
            try {
              repositoryDelegate.importReference(
                  inputStream = opened.inputStream,
                  request =
                      ImportGuidedReferenceStreamRequest(
                          sourceDisplayName = displayName,
                          title = parsed.title,
                          sourceUri = parsed.sourceUri,
                          tags = parsed.tags,
                      ),
              )
            } catch (t: Throwable) {
              runCatching { opened.inputStream.close() }
              throw t
            }
        promise.resolve(mapper.toWritableMap(imported))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to import guided reference", t)
      }
    }
  }

  override fun updateReference(request: ReadableMap, promise: Promise) {
    val parsed =
        try {
          parseUpdateRequest(request)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message ?: "Invalid update request.", e)
          return
        }
    scope.launch {
      try {
        var updated =
            repositoryDelegate.getReference(parsed.referenceId)
                ?: throw NoSuchElementException(
                    "Reference '${parsed.referenceId}' was not found.",
                )
        parsed.title?.let { title ->
          updated = repositoryDelegate.renameReference(parsed.referenceId, title)
        }
        parsed.tags?.let { tags ->
          updated = repositoryDelegate.updateReferenceTags(parsed.referenceId, tags)
        }
        promise.resolve(mapper.toWritableMap(updated))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to update guided reference", t)
      }
    }
  }

  override fun deleteReference(referenceId: String, promise: Promise) {
    val normalizedId = referenceId.trim()
    if (normalizedId.isEmpty()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "referenceId must not be blank.")
      return
    }
    scope.launch {
      try {
        val activeReferenceId = coordinatorDelegate.activeReferenceId
        val deleted = repositoryDelegate.deleteReference(normalizedId)
        if (deleted && activeReferenceId == normalizedId) {
          runCatching { coordinatorDelegate.stopSession(complete = false) }
        }
        promise.resolve(deleted)
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to delete guided reference", t)
      }
    }
  }

  override fun prepareReferenceCutout(referenceId: String, promise: Promise) {
    val normalizedId = referenceId.trim()
    if (normalizedId.isEmpty()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "referenceId must not be blank.")
      return
    }
    scope.launch {
      try {
        val updated = preparationDelegate.prepare(normalizedId)
        promise.resolve(mapper.toWritableMap(updated))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to prepare guided reference cutout", t)
      }
    }
  }

  override fun startGuidedSession(request: ReadableMap, promise: Promise) {
    val parsed =
        try {
          parseStartRequest(request)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message ?: "Invalid session request.", e)
          return
        }
    scope.launch {
      try {
        val session = coordinatorDelegate.startSession(parsed)
        promise.resolve(mapper.toWritableMap(session))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to start guided session", t)
      }
    }
  }

  override fun stopGuidedSession(request: ReadableMap, promise: Promise) {
    val parsed =
        try {
          parseStopRequest(request)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message ?: "Invalid stop request.", e)
          return
        }
    scope.launch {
      try {
        val session =
            coordinatorDelegate.stopSession(parsed.sessionId, parsed.completeSession)
                ?: throw IllegalStateException("No guided session is active.")
        promise.resolve(mapper.toWritableMap(session))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to stop guided session", t)
      }
    }
  }

  override fun selectActiveReference(request: ReadableMap, promise: Promise) {
    val parsed =
        try {
          parseSelectRequest(request)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message ?: "Invalid selection request.", e)
          return
        }
    scope.launch {
      try {
        val session =
            coordinatorDelegate.selectActiveReference(
                sessionId = parsed.sessionId,
                referenceId = parsed.referenceId,
            )
        promise.resolve(mapper.toWritableMap(session))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to select active reference", t)
      }
    }
  }

  override fun configureGuidedCapture(patch: ReadableMap, promise: Promise) {
    val parsed =
        try {
          parseSettingsPatch(patch)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message ?: "Invalid capture config patch.", e)
          return
        }
    scope.launch {
      try {
        val settings = coordinatorDelegate.configure(parsed)
        promise.resolve(mapper.toWritableMap(settings))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to configure guided capture", t)
      }
    }
  }

  override fun getGuidedCaptureConfig(promise: Promise) {
    try {
      promise.resolve(mapper.toWritableMap(coordinatorDelegate.getCaptureSettings()))
    } catch (t: Throwable) {
      rejectGuided(promise, "Failed to read guided capture config", t)
    }
  }

  override fun triggerManualGuidedCapture(promise: Promise) {
    try {
      promise.resolve(coordinatorDelegate.triggerManualCapture())
    } catch (t: Throwable) {
      rejectGuided(promise, "Failed to trigger manual guided capture", t)
    }
  }

  override fun getGuidedSessionAttempts(sessionId: String, promise: Promise) {
    val normalizedId = sessionId.trim()
    if (normalizedId.isEmpty()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "sessionId must not be blank.")
      return
    }
    scope.launch {
      try {
        val session =
            repositoryDelegate.getSession(normalizedId)
                ?: throw NoSuchElementException("Guided session '$normalizedId' was not found.")
        promise.resolve(mapper.toWritableAttemptsArray(session.attempts))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to read guided session attempts", t)
      }
    }
  }

  override fun listSessions(promise: Promise) {
    scope.launch {
      try {
        promise.resolve(mapper.toWritableSessionsArray(repositoryDelegate.listSessions()))
      } catch (t: Throwable) {
        rejectGuided(promise, "Failed to list guided sessions", t)
      }
    }
  }

  override fun pickReferenceImage(promise: Promise) {
    val activity = reactContext.currentActivity
    if (activity == null) {
      promise.reject(ERROR_STATE, "No active activity available to launch the image picker.")
      return
    }
    val requestCode =
        PICKER_REQUEST_CODE_BASE +
            (pickerRequestCodeCounter.getAndIncrement() % PICKER_REQUEST_CODE_RANGE)
    pendingPickerPromises[requestCode] = promise
    val intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
          addCategory(Intent.CATEGORY_OPENABLE)
          type = "image/*"
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    try {
      activity.startActivityForResult(intent, requestCode)
    } catch (t: Throwable) {
      pendingPickerPromises.remove(requestCode)
      promise.reject(ERROR_FAILED, "Failed to launch the image picker.", t)
    }
  }

  private fun parseImportRequest(request: ReadableMap): ParsedImportRequest {
    val sourceUri =
        readOptionalString(request, "sourceUri")?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("sourceUri is required.")
    return ParsedImportRequest(
        sourceUri = sourceUri,
        displayName = readOptionalString(request, "displayName")?.trim()?.takeIf { it.isNotEmpty() },
        title = readOptionalString(request, "title")?.trim(),
        tags = readOptionalStringList(request, "tags") ?: emptyList(),
    )
  }

  private fun parseUpdateRequest(request: ReadableMap): ParsedUpdateRequest {
    val referenceId =
        readOptionalString(request, "referenceId")?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("referenceId is required.")
    val title = readOptionalString(request, "title")?.trim()
    val tags = readOptionalStringList(request, "tags")
    if (title == null && tags == null) {
      throw IllegalArgumentException("At least one of title or tags is required.")
    }
    return ParsedUpdateRequest(referenceId = referenceId, title = title, tags = tags)
  }

  private fun parseStartRequest(request: ReadableMap): GuidedStartSessionRequest {
    val targetFps =
        readOptionalNumber(request, "targetFps")?.let { raw ->
          require(raw.isFinite()) { "targetFps must be a finite number." }
          raw.roundToInt()
        }
    return GuidedStartSessionRequest(
        sessionId = readOptionalString(request, "sessionId")?.trim()?.takeIf { it.isNotEmpty() },
        referenceIds = readOptionalStringList(request, "referenceIds") ?: emptyList(),
        title = readOptionalString(request, "title")?.trim()?.takeIf { it.isNotEmpty() },
        activeReferenceId =
            readOptionalString(request, "activeReferenceId")?.trim()?.takeIf { it.isNotEmpty() },
        targetFps = targetFps,
    )
  }

  private fun parseStopRequest(request: ReadableMap): ParsedStopRequest =
      ParsedStopRequest(
          sessionId =
              readOptionalString(request, "sessionId")?.trim()?.takeIf { it.isNotEmpty() },
          completeSession = readOptionalBoolean(request, "completeSession") ?: true,
      )

  private fun parseSelectRequest(request: ReadableMap): ParsedSelectRequest {
    val sessionId =
        readOptionalString(request, "sessionId")?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("sessionId is required.")
    val referenceId =
        readOptionalString(request, "referenceId")?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("referenceId is required.")
    return ParsedSelectRequest(sessionId = sessionId, referenceId = referenceId)
  }

  private fun parseSettingsPatch(patch: ReadableMap): GuidedRuntimeSettingsPatch =
      GuidedRuntimeSettingsPatch(
          autoCaptureEnabled = readOptionalBoolean(patch, "autoCaptureEnabled"),
          captureThreshold = readOptionalFiniteFloat(patch, "captureThreshold"),
          captureExitThreshold = readOptionalFiniteFloat(patch, "captureExitThreshold"),
          stabilityHoldMs = readOptionalFiniteLong(patch, "stabilityHoldMs"),
          countdownMs = readOptionalFiniteLong(patch, "countdownMs"),
          cooldownMs = readOptionalFiniteLong(patch, "cooldownMs"),
          minPoseConfidence = readOptionalFiniteFloat(patch, "minPoseConfidence"),
          smoothingAlpha = readOptionalFiniteFloat(patch, "smoothingAlpha"),
          cueHysteresisRatio = readOptionalFiniteFloat(patch, "cueHysteresisRatio"),
          horizontalTolerance = readOptionalFiniteFloat(patch, "horizontalTolerance"),
          verticalTolerance = readOptionalFiniteFloat(patch, "verticalTolerance"),
          scaleTolerance = readOptionalFiniteFloat(patch, "scaleTolerance"),
      )

  private fun readOptionalFiniteFloat(map: ReadableMap, key: String): Float? {
    val raw = readOptionalNumber(map, key) ?: return null
    require(raw.isFinite()) { "$key must be a finite number." }
    val value = raw.toFloat()
    require(value.isFinite()) { "$key is out of range." }
    return value
  }

  private fun readOptionalFiniteLong(map: ReadableMap, key: String): Long? {
    val raw = readOptionalNumber(map, key) ?: return null
    require(raw.isFinite()) { "$key must be a finite number." }
    return Math.round(raw)
  }

  private fun readOptionalStringList(map: ReadableMap, key: String): List<String>? {
    if (!map.hasKey(key) || map.isNull(key)) return null
    if (map.getType(key) != ReadableType.Array) {
      throw IllegalArgumentException("Expected array for '$key'.")
    }
    val array: ReadableArray = map.getArray(key) ?: return emptyList()
    val values = ArrayList<String>(array.size())
    for (index in 0 until array.size()) {
      if (array.isNull(index)) continue
      if (array.getType(index) != ReadableType.String) {
        throw IllegalArgumentException("Expected string entries for '$key'.")
      }
      values.add(array.getString(index) ?: "")
    }
    return values
  }

  private fun readOptionalString(map: ReadableMap, key: String): String? {
    if (!map.hasKey(key) || map.isNull(key)) return null
    if (map.getType(key) != ReadableType.String) {
      throw IllegalArgumentException("Expected string for '$key'.")
    }
    return map.getString(key)
  }

  private fun readOptionalNumber(map: ReadableMap, key: String): Double? {
    if (!map.hasKey(key) || map.isNull(key)) return null
    if (map.getType(key) != ReadableType.Number) {
      throw IllegalArgumentException("Expected number for '$key'.")
    }
    return map.getDouble(key)
  }

  private fun readOptionalBoolean(map: ReadableMap, key: String): Boolean? {
    if (!map.hasKey(key) || map.isNull(key)) return null
    if (map.getType(key) != ReadableType.Boolean) {
      throw IllegalArgumentException("Expected boolean for '$key'.")
    }
    return map.getBoolean(key)
  }

  private fun defaultDisplayName(sourceUri: String): String =
      sourceUri
          .substringBefore('?')
          .substringAfterLast('/')
          .trim()
          .takeIf { it.isNotEmpty() }
          ?: DEFAULT_REFERENCE_DISPLAY_NAME

  private fun rejectGuided(promise: Promise, message: String, t: Throwable) {
    when (t) {
      is IllegalArgumentException ->
          promise.reject(ERROR_INVALID_ARGUMENT, t.message ?: message, t)
      is NoSuchElementException -> promise.reject(ERROR_NOT_FOUND, t.message ?: message, t)
      is IllegalStateException -> promise.reject(ERROR_STATE, t.message ?: message, t)
      is SecurityException ->
          promise.reject(ERROR_PERMISSION_DENIED, t.message ?: message, t)
      is IOException -> promise.reject(ERROR_IO, t.message ?: message, t)
      else -> promise.reject(ERROR_FAILED, message, t)
    }
  }

  private inline fun emitSafe(eventName: String, emit: () -> Unit) {
    try {
      emit()
    } catch (t: Throwable) {
      Log.w(TAG, "Failed to emit $eventName event", t)
    }
  }

  override fun invalidate() {
    reactContext.removeActivityEventListener(pickerActivityListener)
    val pendingPickers = pendingPickerPromises.values.toList()
    pendingPickerPromises.clear()
    pendingPickers.forEach { promise ->
      runCatching { promise.reject(ERROR_STATE, "Guided module was invalidated.") }
    }
    if (coordinatorLazy.isInitialized()) {
      runCatching { coordinatorDelegate.listener = null }
      runCatching { coordinatorDelegate.close() }
    }
    scope.cancel()
    super.invalidate()
  }

  private data class ParsedImportRequest(
      val sourceUri: String,
      val displayName: String?,
      val title: String?,
      val tags: List<String>,
  )

  private data class ParsedUpdateRequest(
      val referenceId: String,
      val title: String?,
      val tags: List<String>?,
  )

  private data class ParsedStopRequest(
      val sessionId: String?,
      val completeSession: Boolean,
  )

  private data class ParsedSelectRequest(
      val sessionId: String,
      val referenceId: String,
  )

  companion object {
    private const val TAG = "NativeGuidedModule"
    private const val DEFAULT_REFERENCE_DISPLAY_NAME = "reference.jpg"
    private const val PICKER_REQUEST_CODE_BASE = 0x4700
    private const val PICKER_REQUEST_CODE_RANGE = 0x1000
    const val ERROR_INVALID_ARGUMENT = "E_INVALID_ARGUMENT"
    const val ERROR_NOT_FOUND = "E_GUIDED_NOT_FOUND"
    const val ERROR_STATE = "E_GUIDED_STATE"
    const val ERROR_IO = "E_GUIDED_IO"
    const val ERROR_PERMISSION_DENIED = "E_PERMISSION_DENIED"
    const val ERROR_FAILED = "E_GUIDED_FAILED"
  }
}
