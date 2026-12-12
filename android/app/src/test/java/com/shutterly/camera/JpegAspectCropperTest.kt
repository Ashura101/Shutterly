package com.shutterly.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class JpegAspectCropperTest {

  @Test
  fun `computeCenterCropRect returns 1 to 1 centered square for 4 to 3 landscape and portrait`() {
    val landscape = AspectRatioCropCalculator.computeCenterCropRect(4080, 3060, "1:1")
    assertNotNull(landscape)
    assertEquals(AspectCropRect(left = 510, top = 0, width = 3060, height = 3060), landscape)

    val portrait = AspectRatioCropCalculator.computeCenterCropRect(3060, 4080, "1:1")
    assertNotNull(portrait)
    assertEquals(AspectCropRect(left = 0, top = 510, width = 3060, height = 3060), portrait)
  }

  @Test
  fun `computeCenterCropRect crops 4 to 3 into 16 to 9 and skips matching aspect ratios`() {
    val crop16x9 = AspectRatioCropCalculator.computeCenterCropRect(4080, 3060, "16:9")
    assertNotNull(crop16x9)
    assertEquals(4080, crop16x9!!.width)
    assertEquals(2295, crop16x9.height)
    assertEquals(0, crop16x9.left)
    assertEquals(382, crop16x9.top)

    assertNull(AspectRatioCropCalculator.computeCenterCropRect(4080, 3060, "4:3"))
    assertNull(AspectRatioCropCalculator.computeCenterCropRect(4080, 2295, "16:9"))
    assertNull(AspectRatioCropCalculator.computeCenterCropRect(4080, 3060, "full"))
    assertNull(AspectRatioCropCalculator.computeCenterCropRect(0, 0, "1:1"))
  }
}
