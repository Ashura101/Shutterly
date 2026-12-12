package com.shutterly.bridge

import com.facebook.react.bridge.ReactApplicationContext
import com.shutterly.BuildConfig
import com.shutterly.bridge.generated.NativeDiagnosticsSpec
import com.shutterly.bridge.preview.ShutterlyCameraPreviewManager
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShutterlyPackageTest {

  @Test
  fun `package registers NativeDiagnostics TurboModule and preview ViewManager`() {
    val pkg = ShutterlyPackage()
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)

    val module = pkg.getModule(NativeDiagnosticsSpec.NAME, reactContext)
    assertTrue(module is NativeDiagnosticsModule)
    assertNull(pkg.getModule("UnknownModule", reactContext))

    val moduleInfo =
        pkg.getReactModuleInfoProvider().getReactModuleInfos()[NativeDiagnosticsSpec.NAME]
    assertNotNull(moduleInfo)
    assertEquals(BuildConfig.IS_NEW_ARCHITECTURE_ENABLED, moduleInfo?.isTurboModule)

    val viewManagers = pkg.createViewManagers(reactContext)
    assertEquals(1, viewManagers.size)
    assertTrue(viewManagers.first() is ShutterlyCameraPreviewManager)
  }
}
