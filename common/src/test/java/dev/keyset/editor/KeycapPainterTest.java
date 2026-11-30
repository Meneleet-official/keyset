package dev.keyset.editor;

import dev.keyset.profile.AppearancePalette;
import dev.keyset.profile.AppearancePreset;
import dev.keyset.profile.UiAppearance;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class KeycapPainterTest {
    @Test
    void keycapsUseHardSquarePixelCornersAndKeepASeparateFrontBevel() {
        var palette = AppearancePalette.from(UiAppearance.defaults());
        Map<String, Integer> pixels = new HashMap<>();
        KeycapPainter.draw((left, top, right, bottom, color) -> {
            for (int y = top; y < bottom; y++) {
                for (int x = left; x < right; x++) pixels.put(x + ":" + y, color);
            }
        }, 0, 0, 24, 20, palette, new KeycapPainter.State(false, true, false, false, false, true));

        assertEquals(palette.text(), pixels.get("0:0"), "The upper corner is a crisp pixel, not a rounded cutout");
        assertEquals(palette.text(), pixels.get("23:0"));
        assertNotEquals(pixels.get("12:8"), pixels.get("12:18"), "The physical front bevel remains visible");
    }

    @Test
    void everySizeStaysInsideItsHitboxIncludingTinyPreviewsAndWideKeys() {
        var palette = AppearancePalette.from(UiAppearance.defaults());
        for (int width : new int[] {1, 2, 4, 5, 9, 16, 30, 64}) {
            for (int height : new int[] {1, 2, 5, 6, 12, 18, 32}) {
                KeycapPainter.draw((left, top, right, bottom, color) -> {
                    assertTrue(right > left && bottom > top);
                    assertTrue(left >= 10 && top >= 20);
                    assertTrue(right <= 10 + width && bottom <= 20 + height);
                }, 10, 20, width, height, palette, state(false, false, false));
            }
        }
    }

    @Test
    void topFaceRetainsItsTypeColorAndReadableLegendAboveTheSlopingFront() {
        for (var preset : AppearancePreset.values()) {
            var palette = AppearancePalette.from(preset.applyTo(UiAppearance.defaults()));
            for (var state : new KeycapPainter.State[] {state(false, false, true),
                    state(false, true, false), state(true, false, false)}) {
                Map<String, Integer> pixels = new HashMap<>();
                KeycapPainter.draw((left, top, right, bottom, color) -> {
                    for (int y = top; y < bottom; y++) {
                        for (int x = left; x < right; x++) pixels.put(x + ":" + y, color);
                    }
                }, 0, 0, 24, 20, palette, state);
                int face = pixels.get("12:9");
                assertEquals(palette.keyColors(state.assigned(), state.conflict(), state.free()).face(), face);
                assertTrue(AppearancePalette.contrastRatio(KeycapPainter.labelColor(palette, state), face) >= 4.5);
                assertNotEquals(face, pixels.get("12:18"), "The front bevel must be visible");
            }
        }
    }

    @Test
    void idleLegendsAreGrayAndHoverOrSelectionRestoresTheActiveLegend() {
        var palette = AppearancePalette.from(UiAppearance.defaults());
        var idle = state(false, false, true);
        int muted = KeycapPainter.labelColor(palette, idle);
        assertNotEquals(palette.text(), muted);
        assertEquals((muted >>> 16) & 255, (muted >>> 8) & 255);
        assertEquals(muted & 255, (muted >>> 8) & 255);
        assertEquals(palette.text(), KeycapPainter.labelColor(palette,
                new KeycapPainter.State(true, false, false, false, false, true)));
        assertEquals(palette.text(), KeycapPainter.labelColor(palette,
                new KeycapPainter.State(false, true, false, false, false, true)));
        assertEquals(palette.text(), KeycapPainter.labelColor(palette,
                new KeycapPainter.State(false, false, false, false, true, true)));
    }

    @Test
    void onlyConflictKeysCarryTheStaircaseNotch() {
        var palette = AppearancePalette.from(UiAppearance.defaults());
        int edge = palette.keyColors(false, true, false).edge();
        // A 24x20 face spans x 2..22 and starts at y 1.
        var conflict = pixels(24, 20, palette, state(false, true, false));
        for (String pixel : new String[] {"19:1", "20:1", "21:1", "20:2", "21:2", "21:3"}) {
            assertEquals(edge, conflict.get(pixel), pixel);
        }
        assertNotEquals(edge, conflict.get("19:2"));
        assertNotEquals(edge, conflict.get("20:3"));
        for (var other : new KeycapPainter.State[] {state(true, false, false), state(false, false, true)}) {
            var drawn = pixels(24, 20, palette, other);
            assertEquals(drawn.get("12:8"), drawn.get("20:2"), "No notch without a conflict");
        }
        var tiny = pixels(11, 20, palette, state(false, true, false));
        assertEquals(tiny.get("5:6"), tiny.get("8:2"), "A face under 10 pixels wide has no notch");
    }

    @Test
    void theFaceHasALeftRimMatchingItsTopRim() {
        var palette = AppearancePalette.from(UiAppearance.defaults());
        var drawn = pixels(24, 20, palette, state(true, false, false));
        assertEquals(drawn.get("12:1"), drawn.get("2:8"));
        assertNotEquals(drawn.get("12:8"), drawn.get("2:8"));
    }

    @Test
    void selectedKeysAreDrawnPressedOnlyWhenTallEnough() {
        assertEquals(new KeycapPainter.Bounds(2, 2, 20, 14), KeycapPainter.faceBounds(0, 0, 24, 20, true) );
        assertEquals(new KeycapPainter.Bounds(2, 1, 20, 15), KeycapPainter.faceBounds(0, 0, 24, 20, false));
        assertEquals(KeycapPainter.faceBounds(0, 0, 24, 20, false), KeycapPainter.faceBounds(0, 0, 24, 20));
        assertEquals(2, KeycapPainter.faceBounds(0, 0, 16, 12, true).y());
        assertEquals(KeycapPainter.faceBounds(0, 0, 16, 11), KeycapPainter.faceBounds(0, 0, 16, 11, true));
        var palette = AppearancePalette.from(UiAppearance.defaults());
        var pressed = pixels(24, 20, palette, new KeycapPainter.State(false, true, true, false, false, false));
        assertNotEquals(pressed.get("12:8"), pressed.get("12:1"), "The vacated row shows the key base");
        for (int width : new int[] {1, 4, 5, 9, 16, 64}) {
            for (int height : new int[] {1, 5, 6, 11, 12, 13, 32}) {
                KeycapPainter.draw((left, top, right, bottom, color) -> {
                    assertTrue(right > left && bottom > top);
                    assertTrue(left >= 0 && top >= 0 && right <= width && bottom <= height);
                }, 0, 0, width, height, palette, new KeycapPainter.State(false, true, true, true, false, false));
            }
        }
    }

    private static Map<String, Integer> pixels(int width, int height, AppearancePalette palette,
                                               KeycapPainter.State state) {
        Map<String, Integer> pixels = new HashMap<>();
        KeycapPainter.draw((left, top, right, bottom, color) -> {
            for (int y = top; y < bottom; y++) {
                for (int x = left; x < right; x++) pixels.put(x + ":" + y, color);
            }
        }, 0, 0, width, height, palette, state);
        return pixels;
    }

    private static KeycapPainter.State state(boolean assigned, boolean conflict, boolean free) {
        return new KeycapPainter.State(false, false, assigned, conflict, false, free);
    }
}
