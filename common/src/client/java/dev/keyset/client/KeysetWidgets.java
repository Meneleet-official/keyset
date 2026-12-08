package dev.keyset.client;

import dev.keyset.editor.KeycapPainter;
import dev.keyset.editor.PixelPainter;
import dev.keyset.profile.AppearancePalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Shared flat widgets and colors for Keyset's profile screens. */
public final class KeysetWidgets {
    public static final int PANEL = 0x58000000;
    public static final int PANEL_LIGHT = 0x78000000;
    public static final int BORDER = 0x40FFFFFF;
    public static final int TEXT = 0xFFFFFFFF;
    public static final int MUTED = 0xFFB2B7B5;
    public static final int TEAL = 0xFF94E4D3;
    public static final int RED = 0xFFFF8A8A;
    public static final int CONTROL = 0x90000000;
    public static final int HOVER = 0xE0000000;
    public static final int SELECTED = 0xA0152622;
    public static final int ROW = 0x30000000;
    public static final int ROW_ALTERNATE = 0x18000000;
    public static final int KEY_SHADOW = 0xD0080A09;
    public static final int KEY_FACE = 0xE0181B1A;
    public static final int KEY_EDGE = 0xFF5C6561;

    private KeysetWidgets() {}

    public static FlatButton flatButton(int x, int y, int width, int height, Component message,
                                        Button.OnPress onPress, ButtonStyle style) {
        return new FlatButton(x, y, width, height, message, onPress, style);
    }

    public static void drawCard(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        graphics.fill(x, y, x + width, y + height, UiTheme.panel());
    }

    public static void drawText(GuiGraphicsExtractor graphics, Font font, Component text,
                                int x, int y, int maxWidth, int color) {
        String value = text.getString();
        if (font.width(value) > maxWidth) {
            value = font.plainSubstrByWidth(value, Math.max(1, maxWidth - font.width("…"))) + "…";
        }
        graphics.text(font, value, x, y, color, false);
    }

    public enum ButtonStyle { ACTION, PRIMARY, TAB, QUIET, ROW, BINDING, LIST, DANGER }

    private static final int SWATCH_SIZE = 7;
    private static final int SWATCH_GAP = 2;

    public static final class FlatButton extends Button {
        private final ButtonStyle style;
        private boolean selected;
        private PixelPainter.Icon icon;
        private int[] swatches;

        private FlatButton(int x, int y, int width, int height, Component message,
                           OnPress onPress, ButtonStyle style) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
            this.style = style;
        }

        public void setSelected(boolean selected) {
            this.selected = selected;
        }

        /** Draws the icon instead of the message, which still serves narration and tooltips. */
        public void setIcon(PixelPainter.Icon icon) {
            this.icon = icon;
        }

        /** Data colors shown at the right end; the label then moves to the left. */
        public void setSwatches(int... rgb) {
            this.swatches = rgb == null ? null : rgb.clone();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics) {
            int mouseX = graphics.mouseX();
            int mouseY = graphics.mouseY();
            float partialTick = graphics.partialTicks();
            int x = getX(), y = getY(), width = getWidth(), height = getHeight();
            AppearancePalette palette = UiTheme.currentPalette();
            PixelPainter.Label look = paint(graphics::fill, palette, x, y, width, height);
            if (icon != null) {
                PixelPainter.iconCentered(graphics::fill, icon, x, y, width, height, look.color());
                return;
            }
            int swatchesWidth = swatches == null || swatches.length == 0 ? 0
                : swatches.length * (SWATCH_SIZE + SWATCH_GAP) - SWATCH_GAP;
            for (int i = 0; swatchesWidth > 0 && i < swatches.length; i++) {
                PixelPainter.swatch(graphics::fill, x + width - 6 - swatchesWidth + i * (SWATCH_SIZE + SWATCH_GAP),
                    y + (height - SWATCH_SIZE) / 2, SWATCH_SIZE, swatches[i], palette);
            }

            Font font = Minecraft.getInstance().font;
            int available = Math.max(1, swatchesWidth > 0 ? width - swatchesWidth - 16 : width - 10);
            String label = getMessage().getString();
            if (font.width(label) > available) {
                label = font.plainSubstrByWidth(label, Math.max(1, available - font.width("…"))) + "…";
            }
            int textX = style == ButtonStyle.ROW || swatchesWidth > 0 ? x + 6 : x + (width - font.width(label)) / 2;
            graphics.text(font, label, textX, y + look.dy(), look.color(), false);
        }

        private PixelPainter.Label paint(KeycapPainter.Canvas canvas, AppearancePalette palette,
                                         int x, int y, int width, int height) {
            boolean hover = isHovered(), focused = isFocused();
            if (style == ButtonStyle.BINDING) {
                return PixelPainter.binding(canvas, x, y, width, height, palette,
                    hover, selected, active, focused, false, false);
            }
            if (style == ButtonStyle.ROW) {
                // No zebra here: the screen behind a ROW button already draws the row stripe.
                PixelPainter.Label row = PixelPainter.listRow(canvas, x, y, width, height, palette,
                    PixelPainter.Zebra.NONE, active && (hover || focused), active && selected, active && focused);
                int color = !active ? palette.disabledText()
                    : selected || hover || focused ? row.color() : palette.muted();
                return new PixelPainter.Label(color, row.dy());
            }
            // Every remaining style shares its name with a painter recipe.
            return PixelPainter.button(canvas, x, y, width, height, palette,
                PixelPainter.Kind.valueOf(style.name()), hover, selected, active, focused);
        }
    }
}
