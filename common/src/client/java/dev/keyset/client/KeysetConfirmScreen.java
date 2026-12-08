package dev.keyset.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * A yes/no question in the Keyset style, used where the game's own confirmation screen used to appear.
 * Like that screen it only reports the answer: the callback decides which screen comes next.
 */
public final class KeysetConfirmScreen extends ScaledScreen {
    private static final int LINE_HEIGHT = 11;

    private final Consumer<Boolean> answer;
    private final Component message, yes, no;
    private List<String> lines = List.of();
    private int panelX, panelY, panelWidth, panelHeight;

    public KeysetConfirmScreen(Consumer<Boolean> answer, Component title, Component message, Component yes, Component no) {
        super(title);
        this.answer = Objects.requireNonNull(answer, "answer");
        this.message = message;
        this.yes = yes;
        this.no = no;
    }

    @Override
    protected void init() {
        InterfaceScale.apply(this);
        clearWidgets();
        panelWidth = Math.max(1, Math.min(330, width - 20));
        lines = wrap(message.getString(), panelWidth - 28);
        panelHeight = 12 + 16 + lines.size() * LINE_HEIGHT + 12 + 22 + 12;
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        int buttonY = panelY + panelHeight - 34;
        int half = Math.max(1, (panelWidth - 28) / 2);
        addRenderableWidget(KeysetWidgets.flatButton(panelX + 12, buttonY, half, 22, no,
                ignored -> answer.accept(false), KeysetWidgets.ButtonStyle.ACTION));
        addRenderableWidget(KeysetWidgets.flatButton(panelX + panelWidth - 12 - half, buttonY, half, 22, yes,
                ignored -> answer.accept(true), KeysetWidgets.ButtonStyle.PRIMARY));
    }

    @Override
    public void onClose() {
        answer.accept(false);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    private List<String> wrap(String text, int maxWidth) {
        List<String> result = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.length() == 0 ? word : line + " " + word;
            if (font.width(next) > maxWidth && line.length() > 0) {
                result.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (line.length() > 0) result.add(line.toString());
        return result;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partialTick = graphics.partialTicks();
        KeysetWidgets.drawCard(graphics, panelX, panelY, panelWidth, panelHeight);
        KeysetWidgets.drawText(graphics, font, title, panelX + 14, panelY + 13, panelWidth - 28, UiTheme.text());
        graphics.fill(panelX + 12, panelY + 29, panelX + panelWidth - 12, panelY + 30, UiTheme.border());
        for (int i = 0; i < lines.size(); i++) {
            KeysetWidgets.drawText(graphics, font, Component.literal(lines.get(i)), panelX + 14,
                    panelY + 36 + i * LINE_HEIGHT, panelWidth - 28, UiTheme.muted());
        }
        super.extractRenderState(graphics);
    }
}
