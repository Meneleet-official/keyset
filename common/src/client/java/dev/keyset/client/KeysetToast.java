package dev.keyset.client;

import dev.keyset.editor.PixelPainter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * A small flat plate that says what just happened: a thin edge in the colour of the outcome, an icon for problems and a
 * short line. A plate fades out after its hold time; a hold of 0 keeps it until the caller stops drawing it.
 * Only {@code graphics.fill} and {@link KeysetWidgets#drawText} are used, so every port draws it the same way.
 */
final class KeysetToast {
    enum Kind { OK, INFO, ERROR }

    static final int HEIGHT = 15;
    /** How long a plate takes to fade away after its hold time. */
    static final int FADE_MILLIS = 400;
    static final int HOLD_MILLIS = 4000;

    private KeysetToast() {}

    /** Whether a plate of this age is still on screen. */
    static boolean visible(long ageMillis, long holdMillis) {
        return holdMillis <= 0 || ageMillis < holdMillis + FADE_MILLIS;
    }

    /** Opacity (0-1) of a plate of this age: 1 until the hold time is over, then falling to 0. */
    static double opacity(long ageMillis, long holdMillis) {
        if (holdMillis <= 0 || ageMillis <= holdMillis) return 1;
        return Math.max(0, 1 - (ageMillis - holdMillis) / (double) FADE_MILLIS);
    }

    /** Draws the plate with its top-left corner at x, y and returns false when it has already faded out. */
    static boolean draw(GuiGraphicsExtractor graphics, Font font, Component text, Kind kind,
                        long ageMillis, long holdMillis, int x, int y, int maxWidth) {
        if (!visible(ageMillis, holdMillis)) return false;
        double opacity = opacity(ageMillis, holdMillis);
        PixelPainter.Icon icon = kind == Kind.ERROR ? PixelPainter.Icon.WARN : null;
        int iconRoom = icon == null ? 0 : icon.width() + 4;
        int width = Math.max(HEIGHT, Math.min(maxWidth, font.width(text.getString()) + 14 + iconRoom));
        int edge = kind == Kind.ERROR ? UiTheme.red() : kind == Kind.OK ? UiTheme.accentText() : UiTheme.muted();
        graphics.fill(x, y, x + width, y + HEIGHT, fade(UiTheme.panelLight(), opacity));
        graphics.fill(x, y, x + width, y + 1, fade(UiTheme.border(), opacity));
        graphics.fill(x, y + HEIGHT - 1, x + width, y + HEIGHT, fade(UiTheme.border(), opacity));
        graphics.fill(x + width - 1, y, x + width, y + HEIGHT, fade(UiTheme.border(), opacity));
        graphics.fill(x, y, x + 2, y + HEIGHT, fade(edge, opacity));
        int textX = x + 7;
        if (icon != null) {
            int color = fade(edge, opacity);
            PixelPainter.icon((left, top, right, bottom, shade) -> graphics.fill(left, top, right, bottom, shade),
                    icon, textX, y + (HEIGHT - icon.height()) / 2, color);
            textX += iconRoom;
        }
        KeysetWidgets.drawText(graphics, font, text, textX, y + 4, x + width - 5 - textX,
                fade(kind == Kind.ERROR ? UiTheme.text() : UiTheme.text(), opacity));
        return true;
    }

    private static int fade(int color, double opacity) {
        int alpha = (int) Math.round((color >>> 24 == 0 ? 255 : color >>> 24) * opacity);
        return alpha << 24 | color & 0xFFFFFF;
    }
}
