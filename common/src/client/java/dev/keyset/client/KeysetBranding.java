package dev.keyset.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class KeysetBranding {
    public static final String VERSION = "1.5.0";
    public static final Identifier LOGO_TEXTURE = Identifier.fromNamespaceAndPath("keyset", "textures/gui/logo.png");
    private static final Identifier LIGHT_LOGO_TEXTURE =
        Identifier.fromNamespaceAndPath("keyset", "textures/gui/logo_light.png");

    private static final int LOGO_TEXTURE_WIDTH = 17;
    private static final int LOGO_TEXTURE_HEIGHT = 17;

    private KeysetBranding() {
    }

    public static void drawLogo(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        Identifier texture = UiTheme.currentPalette().lightPanel() ? LIGHT_LOGO_TEXTURE : LOGO_TEXTURE;
        // Pixel art only grows by whole steps, centred in the box the screen reserves for it.
        int scale = Math.max(1, Math.min(width / LOGO_TEXTURE_WIDTH, height / LOGO_TEXTURE_HEIGHT));
        int drawnWidth = LOGO_TEXTURE_WIDTH * scale, drawnHeight = LOGO_TEXTURE_HEIGHT * scale;
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture,
            x + (width - drawnWidth) / 2, y + (height - drawnHeight) / 2, 0.0F, 0.0F,
            drawnWidth, drawnHeight, LOGO_TEXTURE_WIDTH, LOGO_TEXTURE_HEIGHT, LOGO_TEXTURE_WIDTH, LOGO_TEXTURE_HEIGHT);
    }
}
