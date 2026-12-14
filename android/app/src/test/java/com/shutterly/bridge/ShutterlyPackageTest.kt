package com.shutterly.bridge

import com.facebook.react.bridge.ReactApplicationContext
import com.shutterly.BuildConfig
import com.shutterly.bridge.generated.NativeCameraSpec
import com.shutterly.bridge.generated.NativeDiagnosticsSpec
import com.shutterly.bridge.generated.NativeGuidedSpec
import com.shutterly.bridge.preview.ShutterlyCameraPreviewManager
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShutterlyPackageTest {

  @Test
  fun `package registers NativeDiagnostics, NativeCamera, NativeGuided, and preview ViewManager`() {
    val pkg = ShutterlyPackage()
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)

    val diagnosticsModule = pkg.getModule(NativeDiagnosticsSpec.NAME, reactContext)
    assertTrue(diagnosticsModule is NativeDiagnosticsModule)
    val cameraModule = pkg.getModule(NativeCameraSpec.NAME, reactContext)
    assertTrue(cameraModule is NativeCameraModule)
    val guidedModule = pkg.getModule(NativeGuidedSpec.NAME, reactContext)
    assertTrue(guidedModule is NativeGuidedModule)
    assertNull(pkg.getModule("UnknownModule", reactContext))

    val moduleInfos = pkg.getReactModuleInfoProvider().getReactModuleInfos()
    val diagnosticsInfo = moduleInfos[NativeDiagnosticsSpec.NAME]
    val cameraInfo = moduleInfos[NativeCameraSpec.NAME]
    val guidedInfo = moduleInfos[NativeGuidedSpec.NAME]
    assertNotNull(diagnosticsInfo)
    assertNotNull(cameraInfo)
    assertNotNull(guidedInfo)
    assertEquals(BuildConfig.IS_NEW_ARCHITECTURE_ENABLED, diagnosticsInfo?.isTurboModule)
    assertEquals(BuildConfig.IS_NEW_ARCHITECTURE_ENABLED, cameraInfo?.isTurboModule)
    assertEquals(BuildConfig.IS_NEW_ARCHITECTURE_ENABLED, guidedInfo?.isTurboModule)

    val viewManagers = pkg.createViewManagers(reactContext)
    assertEquals(1, viewManagers.size)
    assertTrue(viewManagers.first() is ShutterlyCameraPreviewManager)
  }
}
