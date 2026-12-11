package app.zaxor.extension.zalo.navigation.liquidglass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

public class ZaloPrismGlassTest {

    @Test
    public void samplingPaddingIs16PxAlignedWithMinimum32Px() {
        assertEquals(32, LiquidGlassView.computeSamplingPaddingPx(0f));
        assertEquals(32, LiquidGlassView.computeSamplingPaddingPx(8f));
        assertEquals(48, LiquidGlassView.computeSamplingPaddingPx(12f));
        assertEquals(80, LiquidGlassView.computeSamplingPaddingPx(24f));
    }

    @Test
    public void backdropVerticalClampGuardsTopAndNearestEdges() {
        assertEquals(0f, LiquidGlassView.computeBackdropOffsetY(-40f, true, false, 1000, 120), 0.001f);
        assertEquals(880f, LiquidGlassView.computeBackdropOffsetY(950f, true, false, 1000, 120), 0.001f);
        assertEquals(300f, LiquidGlassView.computeBackdropOffsetY(300f, true, false, 1000, 120), 0.001f);
        assertEquals(0f, LiquidGlassView.computeBackdropOffsetY(-25f, false, true, 1000, 120), 0.001f);
        assertEquals(-25f, LiquidGlassView.computeBackdropOffsetY(-25f, false, false, 1000, 120), 0.001f);
    }

    @Test
    public void prismShaderDefinesKazeXorUniformsAndThermalQualityTiers() {
        assertTrue(PrismOpticsRenderer.KAZEXOR_PRISM_AGSL.contains("uniform shader uBackdrop;"));
        assertTrue(PrismOpticsRenderer.KAZEXOR_PRISM_AGSL.contains("uniform float  uCauchySplit;"));
        assertTrue(PrismOpticsRenderer.KAZEXOR_PRISM_AGSL.contains("uniform float  uQualityTier;"));
        assertTrue(PrismOpticsRenderer.KAZEXOR_PRISM_AGSL.contains("uniform float  uFallbackBlur;"));
        assertTrue(PrismOpticsRenderer.KAZEXOR_PRISM_AGSL.contains("mirrorUv("));
        assertEquals(1f, PrismOpticsRenderer.resolveQualityTier(false), 0.001f);
        assertEquals(0f, PrismOpticsRenderer.resolveQualityTier(true), 0.001f);
        assertEquals(12.5f, LiquidGlassView.snapStep(12.48f, 2f), 0.001f);
        assertFalse(PrismOpticsRenderer.KAZEXOR_PRISM_AGSL.contains("shape1L"));

        PrismOpticsRenderer.OpticalFrame hwOn = new PrismOpticsRenderer.OpticalFrame();
        PrismOpticsRenderer.OpticalFrame hwOff = new PrismOpticsRenderer.OpticalFrame();
        hwOn.blurPx = 12f;
        hwOff.blurPx = 12f;
        hwOn.hwBlurActive = 1f;
        hwOff.hwBlurActive = 0f;
        assertFalse(Arrays.equals(hwOn.fingerprint(), hwOff.fingerprint()));
    }
}
