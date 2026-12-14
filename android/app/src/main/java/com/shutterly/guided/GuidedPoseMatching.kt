package com.shutterly.guided

import com.shutterly.media.NormalizedLandmark
import com.shutterly.media.NormalizedRect
import com.shutterly.media.ReferenceSignature
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min

/** MediaPipe BlazePose 33-landmark indices consumed by the guided matcher. */
object GuidedPoseLandmarks {
  const val NOSE = 0
  const val LEFT_SHOULDER = 11
  const val RIGHT_SHOULDER = 12
  const val LEFT_ELBOW = 13
  const val RIGHT_ELBOW = 14
  const val LEFT_WRIST = 15
  const val RIGHT_WRIST = 16
  const val LEFT_HIP = 23
  const val RIGHT_HIP = 24
  const val LEFT_KNEE = 25
  const val RIGHT_KNEE = 26
  const val LEFT_ANKLE = 27
  const val RIGHT_ANKLE = 28

  /** Landmarks used for keypoint similarity and pose correction hints. */
  val TRACKED_KEYPOINTS: List<Int> =
      listOf(
          NOSE,
          LEFT_SHOULDER,
          RIGHT_SHOULDER,
          LEFT_ELBOW,
          RIGHT_ELBOW,
          LEFT_WRIST,
          RIGHT_WRIST,
          LEFT_HIP,
          RIGHT_HIP,
          LEFT_KNEE,
          RIGHT_KNEE,
          LEFT_ANKLE,
          RIGHT_ANKLE,
      )

  /** Core shoulder/hip landmarks required to build the torso frame. */
  val TORSO_CORE: List<Int> =
      listOf(LEFT_SHOULDER, RIGHT_SHOULDER, LEFT_HIP, RIGHT_HIP)
}

/** Landmark expressed in the translation-, scale- and rotation-normalized torso frame. */
data class TorsoFramePosePoint(
    val x: Float,
    val y: Float,
    val confidence: Float,
)

/**
 * Pose in a torso-local coordinate frame: origin at the midpoint between shoulders and hips,
 * uniform scale equal to torso length (mid-hip to mid-shoulder), x pointing toward the shoulder
 * line's right axis, y pointing from hips toward shoulders. Two identical poses at different
 * positions, scales, or in-plane rotations normalize to the same coordinates.
 */
data class NormalizedPose(
    val points: Map<Int, TorsoFramePosePoint>,
    val scale: Float,
)

/** Coarse body facing direction estimated from shoulder width relative to torso length. */
enum class BodyOrientation {
  UNKNOWN,
  FRONT,
  THREE_QUARTER,
  SIDE,
  BACK,
}

data class BodyOrientationEstimate(
    val orientation: BodyOrientation,
    val shoulderToTorsoRatio: Float,
)

/** Difference between one joint's reference angle and live angle, in degrees. */
data class JointAngleDeviation(
    val jointIndex: Int,
    val label: String,
    val referenceDegrees: Float,
    val liveDegrees: Float,
    val deltaDegrees: Float,
)

/** Tunables for pose normalization, similarity scoring, and corrective hints. */
data class GuidedPoseMatchConfig(
    val minVisibility: Float = 0.3f,
    val minTorsoScale: Float = 0.02f,
    val keypointDistanceSigma: Float = 0.35f,
    val jointAngleMaxDeltaDegrees: Float = 90f,
    val horizontalTolerance: Float = 0.07f,
    val verticalTolerance: Float = 0.07f,
    val scaleTolerance: Float = 0.18f,
    val poseHintDistanceThreshold: Float = 0.35f,
    val poseHintJointAngleThresholdDegrees: Float = 30f,
    val orientationFrontRatio: Float = 0.5f,
    val orientationThreeQuarterRatio: Float = 0.22f,
    val weightKeypoint: Float = 0.40f,
    val weightJointAngle: Float = 0.25f,
    val weightOrientation: Float = 0.15f,
    val weightFraming: Float = 0.20f,
) {
  init {
    require(minVisibility in 0f..1f) { "minVisibility must be in [0,1]." }
    require(minTorsoScale > 0f) { "minTorsoScale must be positive." }
    require(keypointDistanceSigma > 0f) { "keypointDistanceSigma must be positive." }
    require(jointAngleMaxDeltaDegrees > 0f) { "jointAngleMaxDeltaDegrees must be positive." }
    require(horizontalTolerance > 0f) { "horizontalTolerance must be positive." }
    require(verticalTolerance > 0f) { "verticalTolerance must be positive." }
    require(scaleTolerance > 0f) { "scaleTolerance must be positive." }
    require(poseHintDistanceThreshold > 0f) { "poseHintDistanceThreshold must be positive." }
    require(orientationFrontRatio > orientationThreeQuarterRatio) {
      "orientationFrontRatio must exceed orientationThreeQuarterRatio."
    }
  }
}

/** Subject framing comparison in normalized image coordinates. */
data class PoseFramingComparison(
    val hasFraming: Boolean,
    val score: Float,
    val horizontalOffset: Float,
    val verticalOffset: Float,
    val scaleRatio: Float,
)

/** Complete pose/framing match result for one live observation against a reference signature. */
data class PoseMatchResult(
    val hasPose: Boolean,
    val hasFraming: Boolean,
    val overallScore: Float,
    val keypointScore: Float,
    val jointAngleScore: Float,
    val orientationScore: Float,
    val framingScore: Float,
    val referenceOrientation: BodyOrientation,
    val liveOrientation: BodyOrientation,
    val horizontalOffset: Float,
    val verticalOffset: Float,
    val scaleRatio: Float,
    val keypointDistances: Map<Int, Float>,
    val jointAngleDeviations: List<JointAngleDeviation>,
    val poseCorrectionHint: String?,
) {
  companion object {
    val EMPTY =
        PoseMatchResult(
            hasPose = false,
            hasFraming = false,
            overallScore = 0f,
            keypointScore = 0f,
            jointAngleScore = 0f,
            orientationScore = 0f,
            framingScore = 0f,
            referenceOrientation = BodyOrientation.UNKNOWN,
            liveOrientation = BodyOrientation.UNKNOWN,
            horizontalOffset = 0f,
            verticalOffset = 0f,
            scaleRatio = 1f,
            keypointDistances = emptyMap(),
            jointAngleDeviations = emptyList(),
            poseCorrectionHint = null,
        )
  }
}

private data class JointDefinition(
    val label: String,
    val vertex: Int,
    val first: Int,
    val second: Int,
)

/** Pure math for pose normalization, joint angles, orientation, and framing comparison. */
object GuidedPoseMath {

  private const val EPSILON = 1e-6

  private val JOINTS =
      listOf(
          JointDefinition("left shoulder", GuidedPoseLandmarks.LEFT_SHOULDER, GuidedPoseLandmarks.LEFT_HIP, GuidedPoseLandmarks.LEFT_ELBOW),
          JointDefinition("right shoulder", GuidedPoseLandmarks.RIGHT_SHOULDER, GuidedPoseLandmarks.RIGHT_HIP, GuidedPoseLandmarks.RIGHT_ELBOW),
          JointDefinition("left elbow", GuidedPoseLandmarks.LEFT_ELBOW, GuidedPoseLandmarks.LEFT_SHOULDER, GuidedPoseLandmarks.LEFT_WRIST),
          JointDefinition("right elbow", GuidedPoseLandmarks.RIGHT_ELBOW, GuidedPoseLandmarks.RIGHT_SHOULDER, GuidedPoseLandmarks.RIGHT_WRIST),
          JointDefinition("left hip", GuidedPoseLandmarks.LEFT_HIP, GuidedPoseLandmarks.LEFT_SHOULDER, GuidedPoseLandmarks.LEFT_KNEE),
          JointDefinition("right hip", GuidedPoseLandmarks.RIGHT_HIP, GuidedPoseLandmarks.RIGHT_SHOULDER, GuidedPoseLandmarks.RIGHT_KNEE),
          JointDefinition("left knee", GuidedPoseLandmarks.LEFT_KNEE, GuidedPoseLandmarks.LEFT_HIP, GuidedPoseLandmarks.LEFT_ANKLE),
          JointDefinition("right knee", GuidedPoseLandmarks.RIGHT_KNEE, GuidedPoseLandmarks.RIGHT_HIP, GuidedPoseLandmarks.RIGHT_ANKLE),
      )

  private val LIMB_LABELS =
      mapOf(
          GuidedPoseLandmarks.LEFT_SHOULDER to "left arm",
          GuidedPoseLandmarks.LEFT_ELBOW to "left arm",
          GuidedPoseLandmarks.LEFT_WRIST to "left arm",
          GuidedPoseLandmarks.RIGHT_SHOULDER to "right arm",
          GuidedPoseLandmarks.RIGHT_ELBOW to "right arm",
          GuidedPoseLandmarks.RIGHT_WRIST to "right arm",
          GuidedPoseLandmarks.LEFT_HIP to "left leg",
          GuidedPoseLandmarks.LEFT_KNEE to "left leg",
          GuidedPoseLandmarks.LEFT_ANKLE to "left leg",
          GuidedPoseLandmarks.RIGHT_HIP to "right leg",
          GuidedPoseLandmarks.RIGHT_KNEE to "right leg",
          GuidedPoseLandmarks.RIGHT_ANKLE to "right leg",
      )

  fun isVisible(landmark: NormalizedLandmark?, minVisibility: Float): Boolean {
    if (landmark == null) return false
    val visibility = landmark.visibility ?: 1f
    return landmark.x.isFinite() &&
        landmark.y.isFinite() &&
        visibility >= minVisibility
  }

  private fun visibleLandmark(
      landmarks: List<NormalizedLandmark>,
      index: Int,
      minVisibility: Float,
  ): NormalizedLandmark? = landmarks.getOrNull(index)?.takeIf { isVisible(it, minVisibility) }

  /** Builds a torso-frame pose; returns null when shoulders/hips are missing or degenerate. */
  fun normalize(
      landmarks: List<NormalizedLandmark>,
      config: GuidedPoseMatchConfig = GuidedPoseMatchConfig(),
  ): NormalizedPose? {
    val leftShoulder =
        visibleLandmark(landmarks, GuidedPoseLandmarks.LEFT_SHOULDER, config.minVisibility)
            ?: return null
    val rightShoulder =
        visibleLandmark(landmarks, GuidedPoseLandmarks.RIGHT_SHOULDER, config.minVisibility)
            ?: return null
    val leftHip =
        visibleLandmark(landmarks, GuidedPoseLandmarks.LEFT_HIP, config.minVisibility) ?: return null
    val rightHip =
        visibleLandmark(landmarks, GuidedPoseLandmarks.RIGHT_HIP, config.minVisibility) ?: return null

    val midShoulderX = (leftShoulder.x + rightShoulder.x) / 2f
    val midShoulderY = (leftShoulder.y + rightShoulder.y) / 2f
    val midHipX = (leftHip.x + rightHip.x) / 2f
    val midHipY = (leftHip.y + rightHip.y) / 2f

    val torsoDx = midShoulderX - midHipX
    val torsoDy = midShoulderY - midHipY
    val scale = hypot(torsoDx.toDouble(), torsoDy.toDouble()).toFloat()
    if (!scale.isFinite() || scale < config.minTorsoScale) return null

    val upX = torsoDx / scale
    val upY = torsoDy / scale
    val rightX = -upY
    val rightY = upX
    val centerX = (midShoulderX + midHipX) / 2f
    val centerY = (midShoulderY + midHipY) / 2f

    val points = LinkedHashMap<Int, TorsoFramePosePoint>()
    landmarks.forEachIndexed { index, landmark ->
      if (!isVisible(landmark, config.minVisibility)) return@forEachIndexed
      val dx = landmark.x - centerX
      val dy = landmark.y - centerY
      val localX = (dx * rightX + dy * rightY) / scale
      val localY = (dx * upX + dy * upY) / scale
      points[index] =
          TorsoFramePosePoint(
              x = localX,
              y = localY,
              confidence = landmarkVisibility(landmark),
          )
    }
    return NormalizedPose(points = points, scale = scale)
  }

  private fun landmarkVisibility(landmark: NormalizedLandmark): Float =
      (landmark.visibility ?: 1f).coerceIn(0f, 1f)

  /** Interior angle at [vertex] in degrees, or null when any point is missing/degenerate. */
  fun angleDegrees(
      first: NormalizedLandmark?,
      vertex: NormalizedLandmark?,
      second: NormalizedLandmark?,
  ): Float? {
    if (first == null || vertex == null || second == null) return null
    val ax = first.x - vertex.x
    val ay = first.y - vertex.y
    val bx = second.x - vertex.x
    val by = second.y - vertex.y
    val lengthA = hypot(ax.toDouble(), ay.toDouble())
    val lengthB = hypot(bx.toDouble(), by.toDouble())
    if (!lengthA.isFinite() || !lengthB.isFinite() || lengthA < EPSILON || lengthB < EPSILON) {
      return null
    }
    val cosine = ((ax * bx + ay * by) / (lengthA * lengthB)).coerceIn(-1.0, 1.0)
    return Math.toDegrees(acos(cosine)).toFloat()
  }

  /**
   * Estimates facing direction from the shoulder-width/torso-length ratio. Face bounds (when
   * available) and nose visibility distinguish a front-facing pose from a back-facing pose.
   */
  fun estimateOrientation(
      landmarks: List<NormalizedLandmark>,
      faceBounds: NormalizedRect?,
      config: GuidedPoseMatchConfig = GuidedPoseMatchConfig(),
  ): BodyOrientationEstimate {
    val leftShoulder =
        visibleLandmark(landmarks, GuidedPoseLandmarks.LEFT_SHOULDER, config.minVisibility)
    val rightShoulder =
        visibleLandmark(landmarks, GuidedPoseLandmarks.RIGHT_SHOULDER, config.minVisibility)
    val leftHip =
        visibleLandmark(landmarks, GuidedPoseLandmarks.LEFT_HIP, config.minVisibility)
    val rightHip =
        visibleLandmark(landmarks, GuidedPoseLandmarks.RIGHT_HIP, config.minVisibility)
    if (leftShoulder == null ||
        rightShoulder == null ||
        leftHip == null ||
        rightHip == null) {
      return BodyOrientationEstimate(BodyOrientation.UNKNOWN, 0f)
    }
    val shoulderWidth =
        hypot(
                (leftShoulder.x - rightShoulder.x).toDouble(),
                (leftShoulder.y - rightShoulder.y).toDouble(),
            )
            .toFloat()
    val midShoulderX = (leftShoulder.x + rightShoulder.x) / 2f
    val midShoulderY = (leftShoulder.y + rightShoulder.y) / 2f
    val midHipX = (leftHip.x + rightHip.x) / 2f
    val midHipY = (leftHip.y + rightHip.y) / 2f
    val torsoLength =
        hypot((midShoulderX - midHipX).toDouble(), (midShoulderY - midHipY).toDouble()).toFloat()
    if (!torsoLength.isFinite() || torsoLength < config.minTorsoScale) {
      return BodyOrientationEstimate(BodyOrientation.UNKNOWN, 0f)
    }
    val ratio = shoulderWidth / torsoLength
    val orientation =
        when {
          ratio >= config.orientationFrontRatio -> {
            val faceVisible = faceBounds != null && faceBounds.width > 0f && faceBounds.height > 0f
            val noseVisible =
                visibleLandmark(landmarks, GuidedPoseLandmarks.NOSE, config.minVisibility) != null
            if (faceVisible || noseVisible) BodyOrientation.FRONT else BodyOrientation.BACK
          }
          ratio >= config.orientationThreeQuarterRatio -> BodyOrientation.THREE_QUARTER
          else -> BodyOrientation.SIDE
        }
    return BodyOrientationEstimate(orientation = orientation, shoulderToTorsoRatio = ratio)
  }

  fun orientationScore(reference: BodyOrientation, live: BodyOrientation): Float {
    if (reference == BodyOrientation.UNKNOWN || live == BodyOrientation.UNKNOWN) return 0f
    if (reference == live) return 1f
    if (reference == BodyOrientation.BACK || live == BodyOrientation.BACK) {
      return if (
          (reference == BodyOrientation.BACK && live == BodyOrientation.THREE_QUARTER) ||
              (live == BodyOrientation.BACK && reference == BodyOrientation.THREE_QUARTER)
      ) {
        0.5f
      } else {
        0f
      }
    }
    val referenceRank = orientationRank(reference)
    val liveRank = orientationRank(live)
    return when (abs(referenceRank - liveRank)) {
      1 -> 0.5f
      else -> 0f
    }
  }

  private fun orientationRank(orientation: BodyOrientation): Int =
      when (orientation) {
        BodyOrientation.FRONT -> 0
        BodyOrientation.THREE_QUARTER -> 1
        BodyOrientation.SIDE -> 2
        else -> 3
      }

  /** Mean Gaussian similarity between matching torso-frame keypoints, in `[0,1]`. */
  fun keypointSimilarity(
      reference: NormalizedPose,
      live: NormalizedPose,
      config: GuidedPoseMatchConfig = GuidedPoseMatchConfig(),
  ): Pair<Float, Map<Int, Float>> {
    var weightedSum = 0f
    var totalWeight = 0f
    val distances = LinkedHashMap<Int, Float>()
    for (index in GuidedPoseLandmarks.TRACKED_KEYPOINTS) {
      val refPoint = reference.points[index] ?: continue
      val livePoint = live.points[index] ?: continue
      val distance = hypot((refPoint.x - livePoint.x).toDouble(), (refPoint.y - livePoint.y).toDouble())
          .toFloat()
      distances[index] = distance
      val weight = min(refPoint.confidence, livePoint.confidence).coerceAtLeast(0.05f)
      val similarity =
          exp(-0.5 * (distance / config.keypointDistanceSigma).toDouble().let { it * it })
              .toFloat()
              .coerceIn(0f, 1f)
      weightedSum += similarity * weight
      totalWeight += weight
    }
    return if (totalWeight <= 0f) 0f to distances else (weightedSum / totalWeight) to distances
  }

  /** Compares joint angles at shoulders/elbows/hips/knees, ignoring invisible joints. */
  fun jointAngleDeviations(
      referenceLandmarks: List<NormalizedLandmark>,
      liveLandmarks: List<NormalizedLandmark>,
      config: GuidedPoseMatchConfig = GuidedPoseMatchConfig(),
  ): List<JointAngleDeviation> {
    val deviations = mutableListOf<JointAngleDeviation>()
    for (joint in JOINTS) {
      val referenceAngle =
          angleDegrees(
              visibleLandmark(referenceLandmarks, joint.first, config.minVisibility),
              visibleLandmark(referenceLandmarks, joint.vertex, config.minVisibility),
              visibleLandmark(referenceLandmarks, joint.second, config.minVisibility),
          ) ?: continue
      val liveAngle =
          angleDegrees(
              visibleLandmark(liveLandmarks, joint.first, config.minVisibility),
              visibleLandmark(liveLandmarks, joint.vertex, config.minVisibility),
              visibleLandmark(liveLandmarks, joint.second, config.minVisibility),
          ) ?: continue
      deviations.add(
          JointAngleDeviation(
              jointIndex = joint.vertex,
              label = joint.label,
              referenceDegrees = referenceAngle,
              liveDegrees = liveAngle,
              deltaDegrees = abs(referenceAngle - liveAngle),
          ),
      )
    }
    return deviations
  }

  fun jointAngleScore(
      deviations: List<JointAngleDeviation>,
      config: GuidedPoseMatchConfig = GuidedPoseMatchConfig(),
  ): Float {
    if (deviations.isEmpty()) return 0f
    val average =
        deviations.map { deviation ->
          (1f - (deviation.deltaDegrees / config.jointAngleMaxDeltaDegrees)).coerceIn(0f, 1f)
        }.average().toFloat()
    return average.coerceIn(0f, 1f)
  }

  /** Compares live subject framing/scale against the reference subject bounds. */
  fun compareFraming(
      referenceBounds: NormalizedRect?,
      liveBounds: NormalizedRect?,
      config: GuidedPoseMatchConfig = GuidedPoseMatchConfig(),
  ): PoseFramingComparison {
    if (referenceBounds == null ||
        liveBounds == null ||
        referenceBounds.width <= 0f ||
        referenceBounds.height <= 0f ||
        liveBounds.width <= 0f ||
        liveBounds.height <= 0f) {
      return PoseFramingComparison(
          hasFraming = false,
          score = 0f,
          horizontalOffset = 0f,
          verticalOffset = 0f,
          scaleRatio = 1f,
      )
    }
    val referenceCenterX = (referenceBounds.left + referenceBounds.right) / 2f
    val referenceCenterY = (referenceBounds.top + referenceBounds.bottom) / 2f
    val liveCenterX = (liveBounds.left + liveBounds.right) / 2f
    val liveCenterY = (liveBounds.top + liveBounds.bottom) / 2f
    val horizontalOffset = liveCenterX - referenceCenterX
    val verticalOffset = liveCenterY - referenceCenterY
    val scaleRatio = liveBounds.height / referenceBounds.height

    val horizontalScore =
        gaussianScore(horizontalOffset, config.horizontalTolerance * 2f)
    val verticalScore = gaussianScore(verticalOffset, config.verticalTolerance * 2f)
    val distanceScore =
        if (scaleRatio.isFinite() && scaleRatio > 0f) {
          val logRatio = abs(ln(scaleRatio.toDouble())).toFloat()
          val sigma = ln((1f + config.scaleTolerance).toDouble()).toFloat() * 2f
          gaussianScore(logRatio, sigma)
        } else {
          0f
        }
    val framingScore = ((horizontalScore + verticalScore + distanceScore) / 3f).coerceIn(0f, 1f)
    return PoseFramingComparison(
        hasFraming = true,
        score = framingScore,
        horizontalOffset = horizontalOffset,
        verticalOffset = verticalOffset,
        scaleRatio = scaleRatio,
    )
  }

  private fun gaussianScore(value: Float, sigma: Float): Float {
    if (!value.isFinite()) return 0f
    val ratio = value / sigma
    return exp(-0.5 * ratio.toDouble() * ratio.toDouble()).toFloat().coerceIn(0f, 1f)
  }

  /** Builds a directional correction hint from the largest keypoint/joint mismatch. */
  fun correctionHint(
      reference: NormalizedPose,
      live: NormalizedPose,
      keypointDistances: Map<Int, Float>,
      jointDeviations: List<JointAngleDeviation>,
      config: GuidedPoseMatchConfig = GuidedPoseMatchConfig(),
  ): String? {
    val worst =
        keypointDistances.entries
            .filter { (_, distance) -> distance >= config.poseHintDistanceThreshold }
            .maxByOrNull { it.value }
    if (worst != null) {
      val index = worst.key
      val refPoint = reference.points[index]
      val livePoint = live.points[index]
      if (index == GuidedPoseLandmarks.NOSE) {
        return "Align your head with the reference"
      }
      val limb = LIMB_LABELS[index] ?: "body"
      if (refPoint != null && livePoint != null && limb.endsWith("arm")) {
        val deltaY = refPoint.y - livePoint.y
        val deltaX = refPoint.x - livePoint.x
        if (abs(deltaY) >= abs(deltaX) && abs(deltaY) > 0.05f) {
          return if (deltaY > 0f) "Raise your $limb" else "Lower your $limb"
        }
        return "Adjust your $limb position"
      }
      return "Adjust your $limb to match the reference"
    }

    val worstJoint =
        jointDeviations
            .filter { it.deltaDegrees >= config.poseHintJointAngleThresholdDegrees }
            .maxByOrNull { it.deltaDegrees }
    if (worstJoint != null) {
      val limb = worstJoint.label.substringAfterLast(' ')
      val side = worstJoint.label.substringBeforeLast(' ')
      return when (limb) {
        "elbow" -> "Adjust your $side elbow angle"
        "shoulder" -> "Adjust your $side shoulder angle"
        "hip" -> "Adjust your $side hip angle"
        "knee" -> "Bend your $side knee to match the reference"
        else -> "Adjust your ${worstJoint.label} to match the reference"
      }
    }
    return null
  }
}

/** Compares a live display-oriented [GuidedFrameObservation] to a reference [ReferenceSignature]. */
class GuidedPoseMatcher(
    private val config: GuidedPoseMatchConfig = GuidedPoseMatchConfig(),
) {

  fun compare(
      reference: ReferenceSignature,
      observation: GuidedFrameObservation,
  ): PoseMatchResult {
    val referencePose = GuidedPoseMath.normalize(reference.landmarks, config)
    val livePose = GuidedPoseMath.normalize(observation.landmarks, config)
    val referenceOrientation =
        GuidedPoseMath.estimateOrientation(reference.landmarks, reference.faceBounds, config)
    val liveOrientation =
        GuidedPoseMath.estimateOrientation(observation.landmarks, observation.faceBounds, config)
    val referenceBounds =
        reference.bodyBounds?.takeIf { it.width > 0f && it.height > 0f }
            ?: GuidedCoordinateMath.boundsOf(reference.landmarks, config.minVisibility)
    val liveBounds =
        observation.bodyBounds?.takeIf { it.width > 0f && it.height > 0f }
            ?: GuidedCoordinateMath.boundsOf(observation.landmarks, config.minVisibility)
    val framing = GuidedPoseMath.compareFraming(referenceBounds, liveBounds, config)

    if (referencePose == null || livePose == null) {
      return PoseMatchResult.EMPTY.copy(
          hasFraming = framing.hasFraming,
          framingScore = framing.score,
          referenceOrientation = referenceOrientation.orientation,
          liveOrientation = liveOrientation.orientation,
          horizontalOffset = framing.horizontalOffset,
          verticalOffset = framing.verticalOffset,
          scaleRatio = framing.scaleRatio,
      )
    }

    val (keypointScore, keypointDistances) =
        GuidedPoseMath.keypointSimilarity(referencePose, livePose, config)
    val jointDeviations =
        GuidedPoseMath.jointAngleDeviations(reference.landmarks, observation.landmarks, config)
    val jointAngleScore = GuidedPoseMath.jointAngleScore(jointDeviations, config)
    val orientationScore =
        GuidedPoseMath.orientationScore(
            referenceOrientation.orientation,
            liveOrientation.orientation,
        )
    val hint =
        GuidedPoseMath.correctionHint(
            reference = referencePose,
            live = livePose,
            keypointDistances = keypointDistances,
            jointDeviations = jointDeviations,
            config = config,
        )

    var weightedSum = 0f
    var totalWeight = 0f
    fun add(score: Float, weight: Float) {
      if (weight <= 0f) return
      weightedSum += score * weight
      totalWeight += weight
    }
    add(keypointScore, config.weightKeypoint)
    if (jointDeviations.isNotEmpty()) add(jointAngleScore, config.weightJointAngle)
    if (referenceOrientation.orientation != BodyOrientation.UNKNOWN &&
        liveOrientation.orientation != BodyOrientation.UNKNOWN) {
      add(orientationScore, config.weightOrientation)
    }
    if (framing.hasFraming) add(framing.score, config.weightFraming)
    val overallScore = if (totalWeight > 0f) (weightedSum / totalWeight).coerceIn(0f, 1f) else 0f

    return PoseMatchResult(
        hasPose = true,
        hasFraming = framing.hasFraming,
        overallScore = overallScore,
        keypointScore = keypointScore,
        jointAngleScore = jointAngleScore,
        orientationScore = orientationScore,
        framingScore = framing.score,
        referenceOrientation = referenceOrientation.orientation,
        liveOrientation = liveOrientation.orientation,
        horizontalOffset = framing.horizontalOffset,
        verticalOffset = framing.verticalOffset,
        scaleRatio = framing.scaleRatio,
        keypointDistances = keypointDistances,
        jointAngleDeviations = jointDeviations,
        poseCorrectionHint = hint,
    )
  }
}
