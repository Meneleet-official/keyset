package dev.keyset.editor;

import dev.keyset.profile.AppearancePalette;

/** Square pixel keycaps shared by the editor and its live appearance preview. */
public final class KeycapPainter {
    @FunctionalInterface
    public interface Canvas { void fill(int left, int top, int right, int bottom, int color); }

    /** Visible top-face rectangle, excluding the shadow and front bevel. */
    public record Bounds(int x, int y, int width, int height) {
        public Bounds {
            if (width < 1 || height < 1) throw new IllegalArgumentException("Keycap face dimensions must be positive");
        }
    }

    public record State(boolean hovered, boolean selected, boolean assigned, boolean conflict,
                        boolean focused, boolean free) {}

    private KeycapPainter() {}

    public static void draw(Canvas canvas, int x, int y, int width, int height,
                            AppearancePalette palette, State state) {
        if (width < 1 || height < 1) return;
        var colors = palette.keyColors(state.assigned(), state.conflict(), state.free());
        boolean lit = state.hovered() || state.selected() || state.focused();
        int edge = state.selected() || state.focused() ? palette.text()
                : lit ? mix(colors.edge(), palette.text(), .32) : colors.edge();
        cap(canvas, x, y, width, height, colors.face(), edge, palette.keyShadow(),
            mix(colors.face(), palette.text(), .16),
            state.assigned() || state.conflict() || state.selected() ? colors.edge() : 0,
            state.conflict() ? colors.edge() : 0, state.selected());
    }

    /**
     * The one keycap shape used by the keyboard diagram and every interface button. {@code strip} is the
     * indicator line on the front of the key and {@code notch} the conflict corner; 0 leaves either out.
     */
    static void cap(Canvas canvas, int x, int y, int width, int height, int top, int edge, int shadow,
                    int rim, int strip, int notch, boolean pressed) {
        if (width < 1 || height < 1) return;
        Bounds face = faceBounds(x, y, width, height, pressed);
        // Keep the base and sloping front inside the hitbox, even on tiny previews.
        block(canvas, x, y + 1, width, height - 1, shadow);
        if (width <= 4 || height <= 5) {
            block(canvas, face.x(), face.y(), face.width(), face.height(), top);
            return;
        }
        int base = mix(top, 0x000000, .28);
        block(canvas, x, y, width, height - 1, edge);
        block(canvas, x + 1, y + 1, width - 2, height - 2, base);
        // A smaller top face and darker front bevel make the physical key shape visible.
        block(canvas, face.x(), face.y(), face.width(), face.height(), top);
        canvas.fill(face.x(), face.y(), face.x() + face.width(), face.y() + 1, rim);
        canvas.fill(face.x(), face.y(), face.x() + 1, face.y() + face.height(), rim);
        if (notch != 0 && face.width() >= 10 && face.height() >= 8) {
            // Staircase notch so conflicts read by shape, not only by hue.
            int right = face.x() + face.width();
            for (int row = 0; row < 3; row++) {
                canvas.fill(right - 3 + row, face.y() + row, right, face.y() + row + 1, notch);
            }
        }
        canvas.fill(x + 1, y + height - 2, x + width - 1, y + height - 1, base);
        if (strip != 0) canvas.fill(x + 2, y + height - 3, x + width - 2, y + height - 2, strip);
    }

    /** Returns the top-face rectangle of an unpressed key. */
    public static Bounds faceBounds(int x, int y, int width, int height) {
        return faceBounds(x, y, width, height, false);
    }

    /**
     * Returns the same top-face rectangle filled by {@link #draw}. Pass {@code state.selected()} as
     * {@code pressed}: keys at least 12 pixels high then lose their top face row, so legends move with it.
     */
    public static Bounds faceBounds(int x, int y, int width, int height, boolean pressed) {
        int safeWidth = Math.max(1, width);
        int safeHeight = Math.max(1, height);
        if (safeWidth <= 4 || safeHeight <= 5) {
            return new Bounds(x, y, safeWidth, Math.max(1, safeHeight - 1));
        }
        int depth = safeHeight >= 14 ? 3 : 2;
        int inset = safeWidth >= 18 && safeHeight >= 16 ? 2 : 1;
        int drop = pressed && safeHeight >= 12 ? 1 : 0;
        return new Bounds(x + inset, y + 1 + drop, safeWidth - inset * 2, safeHeight - depth - 2 - drop);
    }

    public static int labelColor(AppearancePalette palette, State state) {
        return palette.keyLegendColor(state.assigned(), state.conflict(), state.free(),
            state.hovered() || state.selected() || state.focused());
    }

    private static void block(Canvas canvas, int x, int y, int width, int height, int color) {
        if (width > 0 && height > 0) canvas.fill(x, y, x + width, y + height, color);
    }

    private static int mix(int a, int b, double amount) {
        return 0xFF000000 | AppearancePalette.composite(a, b, amount);
    }
}
