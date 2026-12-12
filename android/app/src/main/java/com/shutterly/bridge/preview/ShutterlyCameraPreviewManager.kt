package com.shutterly.bridge.preview

import com.facebook.react.module.annotations.ReactModule
import com.facebook.react.uimanager.ThemedReactContext
import com.facebook.react.uimanager.ViewGroupManager
import com.facebook.react.uimanager.ViewManagerDelegate
import com.facebook.react.uimanager.annotations.ReactProp
import com.facebook.react.viewmanagers.ShutterlyCameraPreviewManagerDelegate
import com.facebook.react.viewmanagers.ShutterlyCameraPreviewManagerInterface
import com.shutterly.camera.CameraSessionManager

/** Fabric ViewManager exposing [ShutterlyCameraPreviewView] to React Native. */
@ReactModule(name = ShutterlyCameraPreviewManager.REACT_CLASS)
class ShutterlyCameraPreviewManager :
    ViewGroupManager<ShutterlyCameraPreviewView>(),
    ShutterlyCameraPreviewManagerInterface<ShutterlyCameraPreviewView> {

  private val delegate: ViewManagerDelegate<ShutterlyCameraPreviewView> =
      ShutterlyCameraPreviewManagerDelegate(this)

  override fun getName(): String = REACT_CLASS

  override fun getDelegate(): ViewManagerDelegate<ShutterlyCameraPreviewView> = delegate

  override fun createViewInstance(reactContext: ThemedReactContext): ShutterlyCameraPreviewView =
      ShutterlyCameraPreviewView(reactContext, CameraSessionManager.getInstance(reactContext))

  @ReactProp(name = "overlayLabel")
  override fun setOverlayLabel(view: ShutterlyCameraPreviewView, value: String?) {
    view.setOverlayLabel(value)
  }

  @ReactProp(name = "isActive")
  override fun setIsActive(view: ShutterlyCameraPreviewView, value: Boolean) {
    view.setPreviewActive(value)
  }

  @ReactProp(name = "resizeMode")
  override fun setResizeMode(view: ShutterlyCameraPreviewView, value: String?) {
    view.setPreviewResizeMode(value)
  }

  @ReactProp(name = "implementationMode")
  override fun setImplementationMode(view: ShutterlyCameraPreviewView, value: String?) {
    view.setImplementationMode(value)
  }

  @ReactProp(name = "aspectRatio")
  override fun setAspectRatio(view: ShutterlyCameraPreviewView, value: String?) {
    view.setPreviewAspectRatio(value)
  }

  companion object {
    const val REACT_CLASS = "ShutterlyCameraPreview"
  }
}
