# Bundled guided-photography models

Guided Mode must run with zero network access, so inference models ship inside the APK.

| Asset | Source | SHA-256 |
| --- | --- | --- |
| `pose_landmarker_lite.task` | `https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task` | `59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a` |

`pose_landmarker_lite.task` bundles the BlazePose detector + landmarker and can also emit a
person-only segmentation mask (`PoseLandmarkerOptions.setOutputSegmentationMasks(true)`), which is
why no separate segmentation model asset is required. Face bounds come from the bundled
`com.google.mlkit:face-detection` model, which is compiled into the app and needs no Play Services
download.

Re-download with the URL above and update the checksum here when bumping the model.
