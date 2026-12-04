package dev.keyset.client;

import dev.keyset.KeysetClient;
import dev.keyset.editor.BindingIndex;
import dev.keyset.editor.KeycapPainter;
import dev.keyset.editor.KeyboardDiagramLayout;
import dev.keyset.editor.KeyboardLayouts;
import dev.keyset.editor.MouseDiagramLayout;
import dev.keyset.editor.MouseDiagramPainter;
import dev.keyset.editor.PixelPainter;
import dev.keyset.profile.AppearancePalette;
import dev.keyset.profile.KeyboardFormFactor;
import dev.keyset.profile.UiAppearance;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** A read-only miniature of the current inputs, using the same geometry and colors as the editor. */
public final class AppearancePreviewRenderer implements AutoCloseable {
    private final MouseTextureCache mouseArtwork = new MouseTextureCache();
    /** The "after" mouse of the color editor needs its own textures, or both halves would show the same color. */
    private final MouseTextureCache afterArtwork = new MouseTextureCache();
    private long revision = Long.MIN_VALUE;
    private BindingIndex<KeyMapping> allInputs;
    private BindingIndex<KeyMapping> visibleInputs;
    private UiAppearance cachedAppearance;
    private AppearancePalette cachedPalette;
    private KeyboardDiagramLayout clickableKeyboard;
    public void clearHitTest() { clickableKeyboard = null; }

    private int[] visibleArea;

    public String keyAt(double x, double y) {
        if (clickableKeyboard == null) return null;
        if (visibleArea != null && (x < visibleArea[0] || x >= visibleArea[2] || y < visibleArea[1] || y >= visibleArea[3])) {
            return null;
        }
        return clickableKeyboard.keys().stream().filter(cell -> {
            var rect = cell.bounds();
            return x >= rect.x() && x < rect.x() + rect.width() && y >= rect.y() && y < rect.y() + rect.height();
        }).map(KeyboardDiagramLayout.Cell::input).findFirst().orElse(null);
    }

    private AppearancePalette palette(UiAppearance appearance) {
        refreshBindings();
        if (!appearance.equals(cachedAppearance)) {
            cachedAppearance = appearance;
            cachedPalette = AppearancePalette.from(appearance);
        }
        return cachedPalette;
    }

    /** What the settings under the cursor change; the preview shows only that. */
    public enum Focus { LAYOUT, ROWS, KEYBOARD, MOUSE, ALL, PANEL, ACCENT, BOUND, CONFLICT, FREE }

    private static final int SCHEMATIC_HEIGHT = 62;
    private static final int MOUSE_HEIGHT = 110;

    private static int keyboardHeight(int width) {
        return Math.max(42, Math.min(140, width * 2 / 5));
    }

    /** Height of the full (tall) preview content, so callers can scroll it inside a smaller pane. */
    public static int contentHeight(int width) {
        return 22 + SCHEMATIC_HEIGHT + 6 + 12 + keyboardHeight(width) + 12 + 12 + MOUSE_HEIGHT + 8;
    }

    public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                     UiAppearance appearance, KeyboardLayouts.Layout language, Focus focus, int scroll) {
        AppearancePalette palette = palette(appearance);
        visibleArea = new int[] {x, y, x + width, y + height};
        clickableKeyboard = null;
        graphics.fill(x, y, x + width, y + height, palette.panel());
        if (height <= 80) {
            int keyboardWidth = width * 3 / 5;
            keyboard(graphics, font, x + 2, y + 2, keyboardWidth - 4, height - 4, appearance, language, palette);
            mouse(graphics, font, x + keyboardWidth, y + 2, width - keyboardWidth - 2, height - 4,
                    appearance.mouseScale(), palette);
            return;
        }
        if (focus != Focus.ALL) {
            drawFocused(graphics, font, x, y, width, height, appearance, language, palette, focus);
            return;
        }
        int content = contentHeight(width);
        int offset = Math.max(0, Math.min(scroll, Math.max(0, content - height)));
        graphics.enableScissor(x, y, x + width, y + height);
        int top = y - offset;
        KeysetWidgets.drawText(graphics, font, Component.translatable("keyset.appearance_preview"),
                x + 6, top + 6, width - 12, palette.text());
        int schematicTop = top + 22;
        layoutSchematic(graphics, font, x + 4, schematicTop, width - 8, SCHEMATIC_HEIGHT, appearance, palette);
        int keyboardLabelY = schematicTop + SCHEMATIC_HEIGHT + 6;
        KeysetWidgets.drawText(graphics, font, Component.translatable("keyset.input_keyboard")
                        .append(" · ").append(appearance.keyboardFormFactor() == KeyboardFormFactor.AUTO
                                ? Component.translatable("keyset.appearance_auto")
                                : Component.literal(appearance.keyboardFormFactor().label())),
                x + 6, keyboardLabelY, width - 12, palette.muted());
        int keyboardHeight = keyboardHeight(width);
        keyboard(graphics, font, x + 4, keyboardLabelY + 12, width - 8, keyboardHeight, appearance, language, palette);
        int mouseTop = keyboardLabelY + 12 + keyboardHeight + 12;
        KeysetWidgets.drawText(graphics, font, Component.translatable("keyset.input_mouse"),
                x + 6, mouseTop, width - 12, palette.muted());
        mouse(graphics, font, x + 4, mouseTop + 12, width - 8, MOUSE_HEIGHT, appearance.mouseScale(), palette);
        graphics.disableScissor();
        if (content > height) {
            int thumb = Math.max(12, height * height / content);
            int thumbY = y + (height - thumb) * offset / Math.max(1, content - height);
            PixelPainter.scrollbar(graphics::fill, x + width - 3, y, 3, height, thumbY, thumb, palette, false);
        }
    }

    /** Just the element a color changes, for the color editor's before and after views. */
    public void drawSample(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                           UiAppearance appearance, Focus focus, boolean after) {
        drawSampleOne(graphics, font, x, y, width, height, appearance, focus, palette(appearance),
            after ? afterArtwork : mouseArtwork);
    }

    private void drawSampleOne(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                               UiAppearance appearance, Focus focus, AppearancePalette palette,
                               MouseTextureCache artwork) {
        if (width < 8 || height < 8) return;
        graphics.enableScissor(x, y, x + width, y + height);
        switch (focus) {
            case PANEL -> panelMock(graphics, font, x, y, width, height, palette);
            case ACCENT -> accentMock(graphics, font, x, y, width, height, palette);
            case BOUND, CONFLICT, FREE -> keysMock(graphics, font, x, y, width, height, appearance, focus, palette);
            default -> {
                graphics.fill(x, y, x + width, y + height, palette.panel());
                mouse(graphics, font, x + 4, y + 4, width - 8, height - 8, appearance.mouseScale(), palette, artwork);
            }
        }
        graphics.disableScissor();
    }

    /** The two editor panels over a checkered backdrop, so color and opacity both read clearly. */
    private void panelMock(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                           AppearancePalette palette) {
        for (int cy = 0; cy < height; cy += 8) {
            for (int cx = 0; cx < width; cx += 8) {
                graphics.fill(x + cx, y + cy, Math.min(x + cx + 8, x + width), Math.min(y + cy + 8, y + height),
                    ((cx / 8) + (cy / 8)) % 2 == 0 ? 0xFF2B2B2B : 0xFF4A4A4A);
            }
        }
        int pad = 4, gap = 6;
        int leftWidth = Math.max(8, (width - 2 * pad - gap) * 2 / 5);
        int rightWidth = Math.max(8, width - 2 * pad - gap - leftWidth);
        int top = y + pad, panelHeight = height - 2 * pad;
        graphics.fill(x + pad, top, x + pad + leftWidth, top + panelHeight, palette.panel());
        graphics.fill(x + pad, top, x + pad + leftWidth, top + 1, palette.border());
        KeysetWidgets.drawText(graphics, font, Component.translatable("keyset.input_keyboard"),
            x + pad + 6, top + 6, leftWidth - 12, palette.text());
        int keySize = Math.min(14, (leftWidth - 12) / 5 - 2);
        if (keySize >= 3 && top + 22 + 3 * (keySize + 2) <= top + panelHeight - 2) {
            int gridX = x + pad + (leftWidth - 5 * (keySize + 2) + 2) / 2;
            for (int i = 0; i < 15; i++) {
                KeycapPainter.draw(graphics::fill, gridX + (i % 5) * (keySize + 2), top + 22 + (i / 5) * (keySize + 2),
                    keySize, keySize, palette, new KeycapPainter.State(false, false, i % 3 == 0, false, false, false));
            }
        }
        int actionsX = x + pad + leftWidth + gap;
        graphics.fill(actionsX, top, actionsX + rightWidth, top + panelHeight, palette.panel());
        graphics.fill(actionsX, top, actionsX + rightWidth, top + 1, palette.border());
        KeysetWidgets.drawText(graphics, font, Component.translatable("keyset.bindings"),
            actionsX + 6, top + 6, rightWidth - 12, palette.text());
        for (int i = 0, rowY = top + 22; rowY + 12 <= top + panelHeight - 4; i++, rowY += 14) {
            graphics.fill(actionsX + 4, rowY, actionsX + rightWidth - 4, rowY + 12,
                i % 2 == 0 ? palette.row() : palette.rowAlternate());
            graphics.fill(actionsX + 8, rowY + 4, actionsX + 8 + rightWidth / 3, rowY + 8, palette.muted());
        }
    }

    /** The places the accent color shows up: selected tab, primary button, search field, badge, scroll thumb. */
    private void accentMock(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                            AppearancePalette palette) {
        graphics.fill(x, y, x + width, y + height, palette.panel());
        int pad = 8, innerWidth = width - 2 * pad, tabWidth = Math.max(10, (innerWidth - 4) / 2);
        // Tabs, button, search field and badge row; tall areas add a small list and three keys.
        boolean tall = height >= 200;
        int tabY = y + Math.max(4, (height - (tall ? 192 : 104)) / 2);
        var tab = PixelPainter.button(graphics::fill, x + pad, tabY, tabWidth, 18, palette,
            PixelPainter.Kind.TAB, false, true, true, false);
        centered(graphics, font, Component.translatable("keyset.input_keyboard"), x + pad, tabY + tab.dy(),
            tabWidth, tab.color());
        int otherX = x + pad + tabWidth + 4, otherWidth = Math.max(1, x + width - pad - otherX);
        var other = PixelPainter.button(graphics::fill, otherX, tabY, otherWidth, 18, palette,
            PixelPainter.Kind.TAB, false, false, true, false);
        centered(graphics, font, Component.translatable("keyset.input_mouse"), otherX, tabY + other.dy(),
            otherWidth, other.color());
        int buttonY = tabY + 26;
        var done = PixelPainter.button(graphics::fill, x + pad, buttonY, innerWidth, 20, palette,
            PixelPainter.Kind.PRIMARY, false, false, true, false);
        centered(graphics, font, Component.translatable("keyset.done"), x + pad, buttonY + done.dy(),
            innerWidth, done.color());
        int searchY = buttonY + 28;
        PixelPainter.textField(graphics::fill, x + pad, searchY, innerWidth, 18, palette, true);
        KeysetWidgets.drawText(graphics, font, Component.translatable("keyset.search_hint"), x + pad + 4, searchY + 5,
            innerWidth - 8, palette.muted());
        int badgeY = searchY + 26;
        String badge = Component.translatable("keyset.profile_active_badge").getString();
        graphics.text(font, badge, x + pad, badgeY + 2, palette.accentBar(), false);
        PixelPainter.scrollbar(graphics::fill, x + width - pad - 3, badgeY, 3, 24, badgeY + 4, 12, palette, true);
        if (!tall) return;
        int listY = badgeY + 32;
        for (int i = 0; i < 4; i++) {
            int rowY = listY + i * 12;
            var row = PixelPainter.listRow(graphics::fill, x + pad, rowY, innerWidth, 12, palette,
                i % 2 == 0 ? PixelPainter.Zebra.EVEN : PixelPainter.Zebra.ODD, false, i == 1, false);
            graphics.fill(x + pad + 6, rowY + 4, x + pad + 6 + innerWidth / 3, rowY + 8,
                i == 1 ? row.color() : palette.muted());
        }
        int keyY = listY + 56, keyX = x + (width - 80) / 2;
        for (int i = 0; i < 3; i++) {
            KeycapPainter.draw(graphics::fill, keyX + i * 28, keyY, 24, 24, palette,
                new KeycapPainter.State(false, i == 1, true, false, false, false));
        }
    }

    private static void centered(GuiGraphicsExtractor graphics, Font font, Component text,
                                 int x, int y, int width, int color) {
        int textWidth = Math.min(font.width(text), Math.max(1, width - 4));
        KeysetWidgets.drawText(graphics, font, text, x + (width - textWidth) / 2, y, textWidth, color);
    }

    /**
     * Twelve keys scattered in a fixed order across all three states, so the color being edited can be judged
     * against the others: four keys in its own state, four in each of the other two.
     */
    private void keysMock(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                          UiAppearance appearance, Focus focus, AppearancePalette palette) {
        graphics.fill(x, y, x + width, y + height, palette.panel());
        String[] letters = {"W", "A", "S", "D", "Q", "E", "R", "F", "Z", "X", "C", "V"};
        List<Focus> states = new ArrayList<>();
        for (Focus state : new Focus[] {Focus.BOUND, Focus.CONFLICT, Focus.FREE}) {
            for (int i = 0; i < 4; i++) states.add(state);
        }
        // Same shuffle every frame, and for the "before" and "after" views alike.
        Collections.shuffle(states, new Random(11));
        // Make sure the edited state is not hidden in a corner: it always owns the first key.
        int own = states.indexOf(focus);
        Collections.swap(states, 0, own);
        int columns = 4, rows = 3;
        int pitch = Math.max(8, Math.min(Math.min((width - 8) / columns, (height - 8) / rows), 56));
        int startX = x + (width - pitch * columns) / 2, startY = y + (height - pitch * rows) / 2;
        for (int i = 0; i < letters.length; i++) {
            Focus kind = states.get(i);
            var state = new KeycapPainter.State(false, false, kind == Focus.BOUND, kind == Focus.CONFLICT, false,
                kind == Focus.FREE);
            int keyX = startX + (i % columns) * pitch, keyY = startY + (i / columns) * pitch, size = pitch - 2;
            KeycapPainter.draw(graphics::fill, keyX, keyY, size, size, palette, state);
            KeycapRenderer.drawKey(graphics, font, "key.keyboard." + letters[i].toLowerCase(Locale.ROOT), letters[i],
                KeycapPainter.faceBounds(keyX, keyY, size, size, state.selected()),
                KeycapPainter.labelColor(palette, state), 0.3f,
                appearance.keyboardPresentation());
        }
    }

    private void drawFocused(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                             UiAppearance appearance, KeyboardLayouts.Layout language, AppearancePalette palette, Focus focus) {
        Component heading = switch (focus) {
            case LAYOUT -> Component.translatable("keyset.appearance_input_label");
            case ROWS -> Component.translatable("keyset.appearance_row_height_label");
            case MOUSE -> Component.translatable("keyset.input_mouse");
            case PANEL -> Component.translatable("keyset.appearance_panel_label");
            case ACCENT -> Component.translatable("keyset.appearance_accent_label");
            case BOUND -> Component.translatable("keyset.appearance_bound_color_label");
            case CONFLICT -> Component.translatable("keyset.appearance_conflict_color_label");
            case FREE -> Component.translatable("keyset.appearance_free_color_label");
            default -> {
                var form = appearance.keyboardFormFactor();
                var resolved = form.resolve(Math.max(1, width - 8), height);
                Component name = form == dev.keyset.profile.KeyboardFormFactor.AUTO
                    ? Component.translatable("keyset.appearance_auto").append(" · " + resolved.label())
                    : Component.literal(form.label());
                yield Component.translatable("keyset.input_keyboard").append(" · ").append(name);
            }
        };
        KeysetWidgets.drawText(graphics, font, heading, x + 6, y + 6, width - 12, palette.text());
        int top = y + 22, areaHeight = Math.max(1, height - 26);
        switch (focus) {
            case LAYOUT -> {
                // A 16:10 miniature window plus its caption line, centered in the area.
                int boxWidth = Math.max(1, Math.min(width - 8, (areaHeight - 14) * 16 / 10));
                int boxHeight = Math.max(1, boxWidth * 10 / 16);
                layoutSchematic(graphics, font, x + 4 + (width - 8 - boxWidth) / 2,
                    top + Math.max(0, (areaHeight - 14 - boxHeight) / 2), boxWidth, boxHeight + 14,
                    appearance, palette);
            }
            case ROWS -> rowsDemo(graphics, font, x + 4, top, width - 8, areaHeight, appearance, palette);
            case MOUSE -> mouse(graphics, font, x + 4, top, width - 8, areaHeight, appearance.mouseScale(), palette);
            case PANEL, ACCENT, BOUND, CONFLICT, FREE ->
                drawSampleOne(graphics, font, x + 4, top, width - 8, areaHeight, appearance, focus, palette, mouseArtwork);
            default -> keyboard(graphics, font, x + 4, top, width - 8, areaHeight, appearance, language, palette);
        }
    }

    /** Action rows at their real height, so the chosen row height can be judged as it will look. */
    private void rowsDemo(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                          UiAppearance appearance, AppearancePalette palette) {
        String[] names = {"key.jump", "key.sneak", "key.sprint", "key.inventory", "key.attack", "key.use", "key.drop", "key.chat"};
        String[] keys = {"SPACE", "SHIFT", "CTRL", "E", "LMB", "RMB", "Q", "T"};
        int rowPx = appearance.rowHeight();
        int chipWidth = Math.min(54, Math.max(30, width / 4));
        int rowY = y;
        for (int i = 0; i < names.length && rowY + rowPx - 2 <= y + height - 12; i++, rowY += rowPx) {
            PixelPainter.listRow(graphics::fill, x, rowY, width, rowPx - 2, palette,
                i % 2 == 0 ? PixelPainter.Zebra.EVEN : PixelPainter.Zebra.ODD, false, false, false);
            int textY = rowY + (rowPx - 2 - font.lineHeight) / 2;
            KeysetWidgets.drawText(graphics, font, Component.translatable(names[i]), x + 6, textY,
                Math.max(1, width - chipWidth - 20), palette.text());
            int chipHeight = Math.max(1, Math.min(19, rowPx - 4));
            PixelPainter.binding(graphics::fill, x + width - chipWidth - 6, rowY + (rowPx - 2 - chipHeight) / 2,
                chipWidth, chipHeight, palette, false, false, true, false, false, false);
            graphics.text(font, keys[i], x + width - 6 - chipWidth / 2 - font.width(keys[i]) / 2, textY, palette.text(), false);
        }
        KeysetWidgets.drawText(graphics, font, Component.translatable("keyset.appearance_pixels", Integer.toString(rowPx)),
            x, y + height - 10, width, palette.muted());
    }

    /** A miniature of the editor window: where the input panel sits and how tall one action row is. */
    private void layoutSchematic(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                                 UiAppearance appearance, AppearancePalette palette) {
        int gap = 4;
        int inputWidth = Math.max(8, (width - gap) * 2 / 5);
        int actionsWidth = Math.max(8, width - gap - inputWidth);
        boolean right = appearance.inputOnRight();
        int inputX = right ? x + width - inputWidth : x;
        int actionsX = right ? x : x + inputWidth + gap;
        int paneHeight = height - 14;
        graphics.fill(actionsX, y, actionsX + actionsWidth, y + paneHeight, palette.panel());
        int rowPx = appearance.rowHeight();
        int rowHeight = Math.max(3, Math.round(rowPx * paneHeight / 220f));
        int blockWidth = Math.max(2, actionsWidth / 4);
        int blockHeight = Math.max(1, rowHeight - 2);
        int blockX = actionsX + actionsWidth - 5 - blockWidth;
        int barHeight = Math.max(1, Math.min(3, rowHeight / 4));
        for (int row = 0, rowY = y + 3; rowY + rowHeight <= y + paneHeight - 2; row++, rowY += rowHeight + 1) {
            graphics.fill(actionsX + 3, rowY, actionsX + actionsWidth - 3, rowY + rowHeight,
                    row % 2 == 0 ? palette.control() : palette.rowAlternate());
            // A stand-in for the action name, of uneven length so the rows read as text.
            int barWidth = Math.min(blockX - actionsX - 10, actionsWidth * (30 + row * 13 % 25) / 100);
            int barY = rowY + (rowHeight - barHeight) / 2;
            if (barWidth > 0) {
                graphics.fill(actionsX + 6, barY, actionsX + 6 + barWidth, barY + barHeight, palette.muted());
            }
            int blockY = rowY + (rowHeight - blockHeight) / 2;
            graphics.fill(blockX, blockY, blockX + blockWidth, blockY + blockHeight, palette.keyFace());
            if (blockHeight >= 5) {
                PixelPainter.outline4(graphics::fill, blockX, blockY, blockWidth, blockHeight, palette.keyEdge());
                graphics.fill(blockX + blockWidth / 3, barY, blockX + blockWidth - blockWidth / 3, barY + barHeight,
                        palette.text());
            }
        }
        graphics.fill(inputX, y, inputX + inputWidth, y + paneHeight, palette.panelLight());
        PixelPainter.outline4(graphics::fill, inputX, y, inputWidth, paneHeight, palette.accentBar());
        int keySize = Math.max(2, Math.min(12, Math.min((inputWidth - 8) / 10 - 1, (paneHeight - 8) / 4 - 1)));
        int columns = Math.max(0, Math.min(10, (inputWidth - 7) / (keySize + 1)));
        int rows = Math.max(0, Math.min(6, (paneHeight - 7) / (keySize + 1)));
        int gridX = inputX + (inputWidth - columns * (keySize + 1) + 1) / 2;
        int gridY = y + (paneHeight - rows * (keySize + 1) + 1) / 2;
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < columns; col++) {
                KeycapPainter.draw(graphics::fill, gridX + col * (keySize + 1), gridY + row * (keySize + 1),
                        keySize, keySize, palette,
                        new KeycapPainter.State(false, false, (row + col) % 3 == 0, false, false, false));
            }
        }
        Component caption = Component.translatable("keyset.appearance_preview_layout",
                Component.translatable(right ? "keyset.appearance_input_right" : "keyset.appearance_input_left"),
                Integer.toString(rowPx));
        KeysetWidgets.drawText(graphics, font, caption, x, y + height - 10, width, palette.muted());
    }

    private void refreshBindings() {
        long current = KeysetClient.revision();
        if (allInputs != null && current == revision) return;
        var mappings = KeysetClient.mappings();
        allInputs = new BindingIndex<>(mappings, KeysetClient::binding, KeysetClient::bindingContextsConflict);
        visibleInputs = new BindingIndex<>(mappings.stream().filter(mapping ->
                !KeysetClient.isModHidden(KeysetClient.owner(mapping).id())
                && !KeysetClient.isCategoryHidden(mapping.getCategory().id().toString())).toList(),
                KeysetClient::binding, KeysetClient::bindingContextsConflict);
        revision = current;
    }

    private MouseDiagramPainter.State state(String input) {
        return new MouseDiagramPainter.State(false, false, !visibleInputs.forInput(input).isEmpty(),
                visibleInputs.keyConflicts(input), false, allInputs.forInput(input).isEmpty());
    }

    private void keyboard(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                          UiAppearance appearance, KeyboardLayouts.Layout language, AppearancePalette palette) {
        var layout = KeyboardDiagramLayout.forArea(x, y, Math.max(1, width), Math.max(1, height),
                appearance.keyboardScale(), appearance.keyboardFormFactor(), language, appearance.keyboardPresentation());
        clickableKeyboard = layout;
        for (var cell : layout.keys()) {
            var rect = cell.bounds();
            var state = state(cell.input());
            var keyState = new KeycapPainter.State(false, false, state.assigned(), state.conflict(), false, state.free());
            KeycapPainter.draw(graphics::fill, rect.x(), rect.y(), rect.width(), rect.height(), palette, keyState);
            KeycapRenderer.drawKey(graphics, font, cell.input(), cell.label(),
                    KeycapPainter.faceBounds(rect.x(), rect.y(), rect.width(), rect.height()),
                    KeycapPainter.labelColor(palette, keyState), 0.3f, appearance.keyboardPresentation());
        }
    }

    private void mouse(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                       int mouseScale, AppearancePalette palette) {
        mouse(graphics, font, x, y, width, height, mouseScale, palette, mouseArtwork);
    }

    private void mouse(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                       int mouseScale, AppearancePalette palette, MouseTextureCache artwork) {
        if (width < 1 || height < 1) return;
        final int virtualWidth = 280, virtualHeight = 148;
        float scale = Math.min(width / (float) virtualWidth, height / (float) virtualHeight);
        var layout = MouseDiagramLayout.forArea(0, 0, virtualWidth, virtualHeight, mouseScale);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + (width - virtualWidth * scale) / 2f,
                y + (height - virtualHeight * scale) / 2f);
        graphics.pose().scale(scale, scale);
        MouseDiagramRenderer.shell(graphics, layout, palette, artwork);
        for (var part : layout.buttons()) {
            String input = switch (part.control()) {
                case LEFT -> "key.mouse.left";
                case RIGHT -> "key.mouse.right";
                case MIDDLE -> "key.mouse.middle";
                case SIDE4 -> "key.mouse.4";
                case SIDE5 -> "key.mouse.5";
                case EXTRA6 -> "key.mouse.6";
                case EXTRA7 -> "key.mouse.7";
                case EXTRA8 -> "key.mouse.8";
            };
            var state = state(input);
            String label = switch (part.control()) {
                case LEFT -> Component.translatable("keyset.mouse_left").getString();
                case RIGHT -> Component.translatable("keyset.mouse_right").getString();
                case MIDDLE -> "M3";
                case SIDE4 -> "M4";
                case SIDE5 -> "M5";
                case EXTRA6 -> "M6";
                case EXTRA7 -> "M7";
                case EXTRA8 -> "M8";
            };
            var rect = part.bounds();
            if ((part.control() == MouseDiagramLayout.Control.LEFT || part.control() == MouseDiagramLayout.Control.RIGHT)
                    && font.width(label) > rect.width() - 6) {
                label = part.control() == MouseDiagramLayout.Control.LEFT ? "M1" : "M2";
            }
            MouseDiagramRenderer.button(graphics, font, Component.literal(label), part.control(), rect, state, palette, artwork);
        }
        graphics.pose().popMatrix();
    }

    @Override
    public void close() { mouseArtwork.close(); afterArtwork.close(); }

}
