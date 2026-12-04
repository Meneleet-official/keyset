package dev.keyset.editor;

import dev.keyset.editor.PixelPainter.Icon;
import dev.keyset.editor.PixelPainter.Kind;
import dev.keyset.editor.PixelPainter.Zebra;
import dev.keyset.profile.AppearancePalette;
import dev.keyset.profile.AppearancePreset;
import dev.keyset.profile.UiAppearance;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PixelPainterTest {
    private static final int FACE = 0xFF404040;
    private final AppearancePalette palette = AppearancePalette.from(UiAppearance.defaults());

    @Test
    void raisedBevelLightsTopLeftDarkensBottomRightAndKeepsTwoFaceCorners() {
        var pixels = new Pixels(20, 20);
        PixelPainter.bevelBox(pixels, 0, 0, 20, 20, palette, FACE, true);
        int light = palette.bevelLight(FACE), dark = palette.bevelDark(FACE);
        assertEquals(light, pixels.at(0, 0));
        assertEquals(FACE, pixels.at(19, 0));
        assertEquals(FACE, pixels.at(0, 19));
        assertEquals(dark, pixels.at(19, 19));
        assertEquals(light, pixels.at(10, 0));
        assertEquals(light, pixels.at(0, 10));
        assertEquals(dark, pixels.at(10, 19));
        assertEquals(dark, pixels.at(19, 10));
        assertEquals(FACE, pixels.at(10, 10));

        var sunken = new Pixels(20, 20);
        PixelPainter.bevelBox(sunken, 0, 0, 20, 20, palette, FACE, false);
        assertEquals(dark, sunken.at(0, 0));
        assertEquals(light, sunken.at(19, 19));
    }

    @Test
    void shortWidgetsKeepOnlyABottomRowAndVeryShortOnesNoBevel() {
        for (int height : new int[] {10, 14, 15}) {
            var pixels = new Pixels(20, height);
            PixelPainter.bevelBox(pixels, 0, 0, 20, height, palette, FACE, true);
            assertEquals(FACE, pixels.at(0, 0));
            assertEquals(FACE, pixels.at(0, height - 2));
            assertEquals(FACE, pixels.at(19, 5));
            assertEquals(palette.bevelDark(FACE), pixels.at(0, height - 1));
            assertEquals(palette.bevelDark(FACE), pixels.at(19, height - 1));
        }
        var flat = new Pixels(20, 9);
        PixelPainter.bevelBox(flat, 0, 0, 20, 9, palette, FACE, true);
        assertEquals(FACE, flat.at(0, 8));
        assertEquals(FACE, flat.at(19, 8));
        var full = new Pixels(20, 16);
        PixelPainter.bevelBox(full, 0, 0, 20, 16, palette, FACE, true);
        assertEquals(palette.bevelLight(FACE), full.at(0, 0));
    }

    @Test
    void everyIconLoadsAtItsDrawnSizeAndPaintsItsPixelsOneToOne() {
        Set<Icon> large = Set.of(Icon.PENCIL, Icon.TRASH, Icon.UNDO, Icon.GLOBE, Icon.EXPORT, Icon.SETTINGS);
        for (Icon icon : Icon.values()) {
            int size = large.contains(icon) ? 9 : PixelPainter.ICON_SIZE;
            assertEquals(size, icon.width(), icon.name());
            assertEquals(size, icon.height(), icon.name());
            var pixels = new Pixels(size, size);
            PixelPainter.icon(pixels, icon, 0, 0, FACE);
            assertFalse(pixels.map.isEmpty(), icon.name());
            for (int row = 0; row < size; row++) {
                for (int column = 0; column < size; column++) {
                    assertEquals(icon.pixel(column, row), pixels.map.containsKey(column + ":" + row), icon.name());
                }
            }
        }
    }

    @Test
    void iconsSitInTheMiddleOfAKeyFace() {
        // A 20px button paints a 19px key; the minus bar is centered on its 15px high face.
        assertEquals(19, PixelPainter.keyWidth(20));
        var pixels = new Pixels(20, 20);
        PixelPainter.iconCentered(pixels, Icon.MINUS, 0, 0, 20, 20, FACE);
        for (String key : pixels.map.keySet()) {
            int column = Integer.parseInt(key.split(":")[0]);
            int row = Integer.parseInt(key.split(":")[1]);
            assertTrue(column >= 6 && column <= 12 && row >= 5 && row <= 11, key);
        }
        var tiny = new Pixels(6, 6);
        PixelPainter.iconCentered(tiny, Icon.MINUS, 0, 0, 6, 6, FACE);
        assertTrue(tiny.map.isEmpty());
    }

    @Test
    void everyButtonKindIsTheSameKeycapShape() {
        for (Kind kind : new Kind[] {Kind.QUIET, Kind.ACTION, Kind.DANGER, Kind.PRIMARY, Kind.TAB}) {
            for (boolean active : new boolean[] {false, true}) {
                var pixels = new Pixels(40, 20);
                PixelPainter.button(pixels, 0, 0, 40, 20, palette, kind, false, false, active, false);
                assertEquals(palette.keyShadow(), pixels.at(0, 19), kind.name());
                assertNotEquals(palette.keyShadow(), pixels.at(20, 8), kind.name());
            }
        }
    }

    @Test
    void selectedKeysArePressedWithAnAccentStripAndUnselectedTabsAreUnlit() {
        var tab = new Pixels(40, 20);
        PixelPainter.button(tab, 0, 0, 40, 20, palette, Kind.TAB, false, true, true, false);
        assertEquals(palette.accentBar(), tab.at(20, 17));
        // The white edge appears only under the pointer, selected or not.
        assertNotEquals(palette.text(), tab.at(0, 0));
        var hovered = new Pixels(40, 20);
        PixelPainter.button(hovered, 0, 0, 40, 20, palette, Kind.TAB, true, true, true, false);
        assertEquals(palette.text(), hovered.at(0, 0));
        var focusedOnly = new Pixels(40, 20);
        PixelPainter.button(focusedOnly, 0, 0, 40, 20, palette, Kind.TAB, false, true, true, true);
        assertNotEquals(palette.text(), focusedOnly.at(0, 0));

        var idle = new Pixels(40, 20);
        var label = PixelPainter.button(idle, 0, 0, 40, 20, palette, Kind.TAB, false, false, true, false);
        assertEquals(palette.keyColors(false, false, true).face(), idle.at(20, 8));
        assertEquals(palette.keyColors(false, false, true).text(), label.color());

        var plain = new Pixels(40, 20);
        PixelPainter.button(plain, 0, 0, 40, 20, palette, Kind.QUIET, false, false, true, false);
        assertEquals(palette.keyColors(false, false, false).face(), plain.at(20, 8));

        var danger = new Pixels(40, 20);
        PixelPainter.button(danger, 0, 0, 40, 20, palette, Kind.DANGER, true, false, true, false);
        assertEquals(palette.keyColors(false, true, false).face(), danger.at(20, 8));

        var primary = new Pixels(40, 20);
        PixelPainter.button(primary, 0, 0, 40, 20, palette, Kind.PRIMARY, false, false, true, false);
        assertEquals(palette.primaryFace(), primary.at(20, 8));

        var conflict = new Pixels(40, 18);
        PixelPainter.binding(conflict, 0, 0, 40, 18, palette, false, false, true, false, false, true);
        assertEquals(palette.keyColors(false, true, false).face(), conflict.at(20, 8));
    }

    @Test
    void onlyRowsCarryALeftBar() {
        var row = new Pixels(40, 20);
        PixelPainter.listRow(row, 0, 0, 40, 20, palette, Zebra.ODD, false, true, false);
        assertEquals(palette.accentBar(), row.at(0, 10));
        assertEquals(palette.accentBar(), row.at(1, 19));
        assertEquals(palette.faceSelected(), row.at(2, 19));

        var clear = new Pixels(40, 20);
        var idle = PixelPainter.button(clear, 0, 0, 40, 20, palette, Kind.LIST, false, false, true, false);
        assertTrue(clear.map.isEmpty());
        assertEquals(palette.text(), idle.color());
        var zebra = new Pixels(40, 20);
        assertEquals(palette.muted(),
                PixelPainter.button(zebra, 0, 0, 40, 20, palette, Kind.ROW, false, false, true, false).color());
        assertEquals(palette.row(), zebra.at(20, 19));
    }

    @Test
    void sectionsFieldsBadgesSwatchesAndScrollbarsUseTheirTokens() {
        var section = new Pixels(60, 20);
        var label = PixelPainter.section(section, 0, 0, 60, 20, palette, false, true, false, true);
        assertEquals(palette.accentText(), label.color());
        assertEquals(palette.accentBar(), section.at(1, 5));
        assertEquals(palette.rule(), section.at(6, 19));
        assertEquals(palette.rule(), section.at(53, 19));
        assertNull(section.map.get("54:19"));
        assertEquals(palette.accentText(), section.at(PixelPainter.SECTION_ICON_INSET + 3, 9));
        assertEquals(palette.disabledText(), PixelPainter.sectionLabel(palette, 20, true, true, true).color());

        var field = new Pixels(30, 18);
        PixelPainter.textField(field, 0, 0, 30, 18, palette, true);
        assertEquals(palette.accentBar(), field.at(0, 17));
        assertEquals(palette.sink(), field.at(10, 8));
        var invalid = new Pixels(30, 18);
        PixelPainter.textField(invalid, 0, 0, 30, 18, palette, true, true);
        assertEquals(palette.red(), invalid.at(29, 17));

        var badge = new Pixels(30, 12);
        var text = PixelPainter.badge(badge, 0, 0, PixelPainter.badgeWidth(22), palette);
        assertEquals(30, PixelPainter.badgeWidth(22));
        assertEquals(2, text.dy());
        assertEquals(palette.accentBar(), badge.at(29, 11));
        assertEquals(palette.faceSelected(), badge.at(5, 5));

        var swatch = new Pixels(7, 7);
        PixelPainter.swatch(swatch, 0, 0, 7, 0x123456, palette);
        assertEquals(0xFF123456, swatch.at(3, 3));
        assertEquals(palette.rule(), swatch.at(0, 0));

        var bar = new Pixels(3, 40);
        PixelPainter.scrollbar(bar, 0, 0, 3, 40, 10, 12, palette, false);
        assertEquals(palette.sink(), bar.at(1, 9));
        assertEquals(palette.bevelLight(palette.muted()), bar.at(1, 10));
        assertEquals(palette.muted(), bar.at(1, 21));
        assertEquals(palette.sink(), bar.at(1, 22));
        var hot = new Pixels(3, 40);
        PixelPainter.scrollbar(hot, 0, 0, 3, 40, 10, 12, palette, true);
        assertEquals(palette.accentBar(), hot.at(1, 10));
    }

    @Test
    void everyRecipeStaysInsideItsRectangleAtAnySizeAndPreset() {
        for (AppearancePreset preset : AppearancePreset.values()) {
            var colors = AppearancePalette.from(preset.applyTo(UiAppearance.defaults()));
            for (int width : new int[] {1, 2, 5, 14, 40}) {
                for (int height : new int[] {1, 2, 9, 10, 15, 16, 24}) {
                    for (int flags = 0; flags < 16; flags++) {
                        boolean a = (flags & 1) != 0, b = (flags & 2) != 0;
                        boolean c = (flags & 4) != 0, d = (flags & 8) != 0;
                        var canvas = new Pixels(width, height);
                        for (Kind kind : Kind.values()) {
                            PixelPainter.button(canvas, 0, 0, width, height, colors, kind, a, b, c, d);
                        }
                        PixelPainter.binding(canvas, 0, 0, width, height, colors, a, b, c, d, a, b);
                        PixelPainter.listRow(canvas, 0, 0, width, height, colors, Zebra.EVEN, a, b, c);
                        PixelPainter.textField(canvas, 0, 0, width, height, colors, a, b);
                        PixelPainter.panel(canvas, 0, 0, width, height, colors);
                        PixelPainter.section(canvas, 0, 0, width, height, colors, a, b, c, d);
                        PixelPainter.iconCentered(canvas, Icon.GLOBE, 0, 0, width, height, FACE);
                        PixelPainter.scrollbar(canvas, 0, 0, width, height, 0, height, colors, a);
                    }
                }
            }
        }
    }

    /** Records painted pixels and rejects empty or out-of-bounds fills. */
    private static final class Pixels implements KeycapPainter.Canvas {
        final Map<String, Integer> map = new HashMap<>();
        private final int width, height;

        Pixels(int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override
        public void fill(int left, int top, int right, int bottom, int color) {
            assertTrue(right > left && bottom > top, "empty fill");
            assertTrue(left >= 0 && top >= 0 && right <= width && bottom <= height,
                    () -> "fill outside " + width + "x" + height + ": " + left + "," + top + "," + right + "," + bottom);
            for (int y = top; y < bottom; y++) {
                for (int x = left; x < right; x++) map.put(x + ":" + y, color);
            }
        }

        int at(int x, int y) {
            Integer color = map.get(x + ":" + y);
            assertNotNull(color, "unpainted " + x + ":" + y);
            return color;
        }
    }
}
