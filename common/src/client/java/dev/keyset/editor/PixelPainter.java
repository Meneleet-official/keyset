package dev.keyset.editor;

import dev.keyset.editor.KeycapPainter.Canvas;
import dev.keyset.profile.AppearancePalette;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

/**
 * Fill-only recipes for the pixel widgets, shared by the real controls and the appearance previews.
 * Every rectangle is given as x, y, width, height. Text stays with the caller: recipes that carry a
 * label return its color and vertical offset.
 */
public final class PixelPainter {
    /** Width and height of the small icons used inside rows. */
    public static final int ICON_SIZE = 7;
    /** Offset of a section header chevron from the left edge of the row. */
    public static final int SECTION_ICON_INSET = 6;
    /** Offset of a section header label from the left edge of the row. */
    public static final int SECTION_LABEL_INSET = 16;
    public static final int BADGE_HEIGHT = 12;
    /** Offset of the badge text from the left edge of the badge. */
    public static final int BADGE_TEXT_INSET = 4;
    private static final int TEXT_HEIGHT = 9;
    /** Thickness of the selected tab's bottom bar and the selected row's left bar. */
    private static final int BAR = 2;
    private static final int FLAT_BEVEL_BELOW = 16;
    private static final int NO_BEVEL_BELOW = 10;

    /** Button recipes. ROW zebra-fills like an even list row; LIST stays clear while idle. */
    public enum Kind { ACTION, QUIET, PRIMARY, DANGER, TAB, ROW, LIST }

    public enum Zebra { NONE, EVEN, ODD }

    /** Label color (ARGB) and the text's y offset from the top of the widget. */
    public record Label(int color, int dy) {}

    /** Interface icons, hand drawn as white-on-transparent PNGs in {@code textures/gui/icon}. */
    public enum Icon {
        CLOSE("close"), PENCIL("edit"), TRASH("delete"), PLUS("add"), MINUS("minus"), UNDO("undo"),
        RESET("reset"), CHEVRON_DOWN("arrow_down"), CHEVRON_RIGHT("arrow_right"), WARN("warning"), GLOBE("auto"),
        EXPORT("export"), SETTINGS("settings");

        private final int width, height;
        private final boolean[] pixels;

        Icon(String name) {
            String path = "/assets/keyset/textures/gui/icon/" + name + ".png";
            try (InputStream stream = PixelPainter.class.getResourceAsStream(path)) {
                if (stream == null) throw new IllegalStateException("Missing icon " + path);
                BufferedImage image = ImageIO.read(stream);
                if (image == null) throw new IllegalStateException("Not a PNG image: " + path);
                width = image.getWidth();
                height = image.getHeight();
                pixels = new boolean[width * height];
                for (int row = 0; row < height; row++) {
                    for (int column = 0; column < width; column++) {
                        pixels[row * width + column] = image.getRGB(column, row) >>> 24 >= 128;
                    }
                }
            } catch (IOException failure) {
                throw new UncheckedIOException("Cannot read icon " + path, failure);
            }
        }

        public int width() { return width; }

        public int height() { return height; }

        /** Whether the bitmap pixel at the given column and row is on. */
        public boolean pixel(int column, int row) { return pixels[row * width + column]; }
    }

    private PixelPainter() {}

    /** One-pixel outline inside the rectangle. */
    public static void outline4(Canvas canvas, int x, int y, int width, int height, int color) {
        rect(canvas, x, y, width, 1, color);
        if (height > 1) rect(canvas, x, y + height - 1, width, 1, color);
        rect(canvas, x, y + 1, 1, height - 2, color);
        if (width > 1) rect(canvas, x + width - 1, y + 1, 1, height - 2, color);
    }

    /**
     * Opaque face with a pixel bevel; {@code raised == false} swaps light and dark. Faces under 16 pixels
     * high keep only a dark bottom row, and faces under 10 pixels high have no bevel at all.
     */
    public static void bevelBox(Canvas canvas, int x, int y, int width, int height,
                                AppearancePalette palette, int face, boolean raised) {
        rect(canvas, x, y, width, height, face);
        if (height < NO_BEVEL_BELOW) return;
        if (height < FLAT_BEVEL_BELOW) {
            rect(canvas, x, y + height - 1, width, 1, palette.bevelDark(face));
            return;
        }
        int topLeft = raised ? palette.bevelLight(face) : palette.bevelDark(face);
        int bottomRight = raised ? palette.bevelDark(face) : palette.bevelLight(face);
        rect(canvas, x, y, width - 1, 1, topLeft);
        rect(canvas, x, y, 1, height - 1, topLeft);
        rect(canvas, x + 1, y + height - 1, width - 1, 1, bottomRight);
        rect(canvas, x + width - 1, y + 1, 1, height - 1, bottomRight);
    }

    /**
     * Draws a button: the same keycap as the keyboard diagram. Selected keys are pressed and carry the
     * accent strip. {@code hover} and {@code focused} are ignored while inactive. ROW and LIST are list rows.
     */
    public static Label button(Canvas canvas, int x, int y, int width, int height, AppearancePalette palette,
                               Kind kind, boolean hover, boolean selected, boolean active, boolean focused) {
        // The white edge belongs to the pointer alone: keyboard focus left behind by a click does not light a key.
        boolean focus = false;
        boolean lit = active && hover;
        if (kind == Kind.ROW || kind == Kind.LIST) {
            Zebra zebra = kind == Kind.ROW ? Zebra.EVEN : Zebra.NONE;
            Label label = listRow(canvas, x, y, width, height, palette, zebra,
                    active && hover, active && selected, focus);
            if (!active) return label(palette.disabledText(), height);
            return kind == Kind.ROW && !selected && !lit ? label(palette.muted(), height) : label;
        }
        if (!active) return disabledKey(canvas, x, y, width, height, palette);
        if (kind == Kind.PRIMARY) {
            int face = lit ? palette.primaryHover() : palette.primaryFace();
            key(canvas, x, y, width, height, palette, face, lit ? palette.text() : palette.accentBar(),
                    palette.accentBar(), 0, false);
            return label(palette.primaryText(), height);
        }
        if (kind == Kind.DANGER && lit) {
            return styledKey(canvas, x, y, width, height, palette, true, false, true, false, focus);
        }
        boolean pressed = selected && kind != Kind.DANGER;
        // An unselected tab is an unlit key; everything else is a plain one.
        boolean unlit = kind == Kind.TAB && !pressed;
        return styledKey(canvas, x, y, width, height, palette, false, unlit, lit, pressed, focus);
    }

    /** Binding cell: a keycap showing a free, conflicting or ordinary binding. */
    public static Label binding(Canvas canvas, int x, int y, int width, int height, AppearancePalette palette,
                                boolean hover, boolean selected, boolean active, boolean focused,
                                boolean free, boolean conflict) {
        if (!active) return disabledKey(canvas, x, y, width, height, palette);
        return styledKey(canvas, x, y, width, height, palette, conflict, free && !conflict,
                hover, selected, false);
    }

    /** Width of the painted key: small square buttons are one pixel narrower so odd icons sit centered. */
    public static int keyWidth(int width) {
        return width <= 24 && width % 2 == 0 && width > 6 ? width - 1 : width;
    }

    private static Label styledKey(Canvas canvas, int x, int y, int width, int height, AppearancePalette palette,
                                   boolean conflict, boolean unlit, boolean lit, boolean pressed, boolean focus) {
        var colors = palette.keyColors(false, conflict, unlit);
        int edge = lit ? palette.text() : colors.edge();
        int strip = pressed ? palette.accentStrip(colors.face()) : conflict ? colors.edge() : 0;
        key(canvas, x, y, width, height, palette, colors.face(), edge, strip,
                conflict ? colors.edge() : 0, pressed);
        // Unlit keys keep their quiet legend until the pointer or the selection reaches them.
        return label(palette.keyLegendColor(false, conflict, unlit, !unlit || lit || pressed), height);
    }

    private static Label disabledKey(Canvas canvas, int x, int y, int width, int height, AppearancePalette palette) {
        int face = palette.faceDisabled();
        key(canvas, x, y, width, height, palette, face, mix(face, palette.text(), .12), 0, 0, false);
        return label(palette.disabledText(), height);
    }

    private static void key(Canvas canvas, int x, int y, int width, int height, AppearancePalette palette,
                            int face, int edge, int strip, int notch, boolean pressed) {
        KeycapPainter.cap(canvas, x, y, keyWidth(width), height, face, edge, palette.keyShadow(),
                mix(face, palette.text(), .16), strip, notch, pressed);
    }

    /**
     * List row (actions, categories, profiles, themes): zebra while idle, a highlight on hover, a left accent
     * bar when selected and an accent outline for the keyboard cursor.
     */
    public static Label listRow(Canvas canvas, int x, int y, int width, int height, AppearancePalette palette,
                                Zebra zebra, boolean hover, boolean selected, boolean cursor) {
        if (selected) {
            rect(canvas, x, y, width, height, palette.faceSelected());
            rect(canvas, x, y, Math.min(BAR, width), height, palette.accentBar());
        } else if (hover) {
            rect(canvas, x, y, width, height, palette.panelLight());
        } else if (zebra != Zebra.NONE) {
            rect(canvas, x, y, width, height, zebra == Zebra.EVEN ? palette.row() : palette.rowAlternate());
        }
        if (cursor) outline4(canvas, x, y, width, height, palette.accentBar());
        return label(selected ? palette.accentText() : palette.text(), height);
    }

    /** Category section header spanning the whole row, including its chevron. */
    public static Label section(Canvas canvas, int x, int y, int width, int height, AppearancePalette palette,
                                boolean hover, boolean selected, boolean hidden, boolean expanded) {
        Label label = sectionLabel(palette, height, hover, selected, hidden);
        if (hover) rect(canvas, x, y, width, height, palette.panelLight());
        rect(canvas, x + SECTION_ICON_INSET, y + height - 1, width - 2 * SECTION_ICON_INSET, 1, palette.rule());
        if (selected) rect(canvas, x, y, Math.min(BAR, width), height, palette.accentBar());
        if (width >= SECTION_ICON_INSET + ICON_SIZE && height >= ICON_SIZE) {
            icon(canvas, expanded ? Icon.CHEVRON_DOWN : Icon.CHEVRON_RIGHT, x + SECTION_ICON_INSET,
                    y + (height - ICON_SIZE) / 2, label.color());
        }
        return label;
    }

    /** Label of a section header, for widgets drawn on top of an already painted {@link #section} row. */
    public static Label sectionLabel(AppearancePalette palette, int height,
                                     boolean hover, boolean selected, boolean hidden) {
        int color = hidden ? palette.disabledText() : selected ? palette.accentText()
                : hover ? palette.text() : palette.muted();
        return label(color, height);
    }

    /** Flat card background. */
    public static void panel(Canvas canvas, int x, int y, int width, int height, AppearancePalette palette) {
        if (width <= 0 || height <= 0) return;
        rect(canvas, x, y, width, height, palette.panel());
    }

    public static void horizontalRule(Canvas canvas, int x, int y, int width, AppearancePalette palette) {
        rect(canvas, x, y, width, 1, palette.rule());
    }

    public static void verticalRule(Canvas canvas, int x, int y, int height, AppearancePalette palette) {
        rect(canvas, x, y, 1, height, palette.rule());
    }

    /** Text-field well for search, theme name and hex inputs. */
    public static void textField(Canvas canvas, int x, int y, int width, int height,
                                 AppearancePalette palette, boolean focused) {
        textField(canvas, x, y, width, height, palette, focused, false);
    }

    /** As above; an invalid value is underlined in the conflict red whether focused or not. */
    public static void textField(Canvas canvas, int x, int y, int width, int height,
                                 AppearancePalette palette, boolean focused, boolean invalid) {
        rect(canvas, x, y, width, height, palette.sink());
        rect(canvas, x, y + height - 1, width, 1,
                invalid ? palette.red() : focused ? palette.accentBar() : palette.rule());
    }

    /**
     * Scrollbar track and thumb. {@code thumbY} is an absolute coordinate; {@code hot} means the thumb is
     * hovered or being dragged.
     */
    public static void scrollbar(Canvas canvas, int x, int y, int width, int height, int thumbY, int thumbHeight,
                                 AppearancePalette palette, boolean hot) {
        rect(canvas, x, y, width, height, palette.sink());
        rect(canvas, x, thumbY, width, thumbHeight, hot ? palette.accentBar() : palette.muted());
        if (!hot && thumbHeight > 0) rect(canvas, x, thumbY, width, 1, palette.bevelLight(palette.muted()));
    }

    /** Badge width for a label of the given text width. */
    public static int badgeWidth(int textWidth) {
        return textWidth + 2 * BADGE_TEXT_INSET;
    }

    /** Badge of {@link #BADGE_HEIGHT}; draw its text at x + {@link #BADGE_TEXT_INSET}, y + the returned dy. */
    public static Label badge(Canvas canvas, int x, int y, int width, AppearancePalette palette) {
        rect(canvas, x, y, width, BADGE_HEIGHT, palette.faceSelected());
        outline4(canvas, x, y, width, BADGE_HEIGHT, palette.accentBar());
        return new Label(palette.accentText(), 2);
    }

    /** Square data-color sample. Any alpha in {@code rgb} is replaced with opaque. */
    public static void swatch(Canvas canvas, int x, int y, int size, int rgb, AppearancePalette palette) {
        rect(canvas, x, y, size, size, 0xFF000000 | rgb);
        outline4(canvas, x, y, size, size, palette.rule());
    }

    /** Draws an icon at its native size with the top-left corner at x, y; each horizontal run is one fill. */
    public static void icon(Canvas canvas, Icon icon, int x, int y, int color) {
        for (int row = 0; row < icon.height(); row++) {
            int column = 0;
            while (column < icon.width()) {
                if (!icon.pixel(column, row)) {
                    column++;
                    continue;
                }
                int start = column;
                while (column < icon.width() && icon.pixel(column, row)) column++;
                rect(canvas, x + start, y + row, column - start, 1, color);
            }
        }
    }

    /**
     * Draws an icon centered on the top face of a button of this size, one icon pixel per interface pixel.
     * Boxes smaller than the bitmap stay empty.
     */
    public static void iconCentered(Canvas canvas, Icon icon, int x, int y, int width, int height, int color) {
        if (width < icon.width() || height < icon.height()) return;
        int faceHeight = KeycapPainter.faceBounds(x, y, keyWidth(width), height).height();
        int top = faceHeight >= icon.height() ? y + 1 + (faceHeight - icon.height()) / 2
                : y + (height - icon.height()) / 2;
        icon(canvas, icon, x + (keyWidth(width) - icon.width()) / 2, top, color);
    }

    private static int mix(int a, int b, double amount) {
        return 0xFF000000 | AppearancePalette.composite(a, b, amount);
    }

    private static Label label(int color, int height) {
        return new Label(color, (height - TEXT_HEIGHT) / 2);
    }

    private static void rect(Canvas canvas, int x, int y, int width, int height, int color) {
        if (width > 0 && height > 0) canvas.fill(x, y, x + width, y + height, color);
    }
}
