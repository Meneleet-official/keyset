package dev.keyset.profile;

/** Pure color palette calculations for the action editor's translucent appearance settings. */
public final class AppearancePalette {
    private static final int DARK_BACKDROP = 0x202020;
    private static final double MIN_TEXT_CONTRAST = 4.5;

    private final UiAppearance appearance;
    private final int effectiveSurface;
    private final int text;
    private final int muted;
    private final int red;
    private final int panelLight;
    private final int conflictSurface;
    private final int conflictHover;
    private final int control;
    private final int hover;
    private final int selected;
    private final int row;
    private final int rowAlternate;
    private final int keyShadow;
    private final int keyFace;
    private final int keyEdge;
    private final KeyColors boundKeys;
    private final KeyColors conflictKeys;
    private final KeyColors unboundKeys;
    private final KeyColors neutralKeys;
    private final int accentText;
    private final int controlSurface;
    private final int face;
    private final int faceHover;
    private final int faceSelected;
    private final int faceDisabled;
    private final int accentBar;
    private final int rule;
    private final int sink;
    private final int disabledText;
    private final int primaryFace;
    private final int primaryHover;
    private final int primaryText;
    private final int dangerFace;
    private final boolean lightPanel;

    private AppearancePalette(UiAppearance appearance) {
        this.appearance = appearance;
        effectiveSurface = composite(DARK_BACKDROP, appearance.panelColor(), appearance.panelOpacity() / 100.0);
        text = contrastText(effectiveSurface);
        muted = readableForeground(effectiveSurface, text, 5.0);
        red = readableRed(effectiveSurface, text);

        panelLight = readableOverlay(effectiveSurface,
                mix(effectiveSurface, appearance.accentColor(), 0.08), text, 0x78);
        conflictSurface = readableOverlay(effectiveSurface,
                mix(effectiveSurface, red & 0xFFFFFF, 0.18), red, 0x60);
        conflictHover = readableOverlay(effectiveSurface,
                mix(effectiveSurface, red & 0xFFFFFF, 0.26), red, 0xA0);
        control = readableOverlay(effectiveSurface,
                mix(effectiveSurface, appearance.accentColor(), 0.10), text, 0x90);
        hover = readableOverlay(effectiveSurface,
                mix(effectiveSurface, appearance.accentColor(), 0.18), text, 0xE0);
        selected = readableOverlay(effectiveSurface,
                mix(effectiveSurface, appearance.accentColor(), 0.28), text, 0xA0);
        row = readableOverlay(effectiveSurface,
                mix(effectiveSurface, appearance.accentColor(), 0.08), text, 0x30);
        rowAlternate = readableOverlay(effectiveSurface,
                mix(effectiveSurface, appearance.accentColor(), 0.05), text, 0x1A);
        // A light panel colour must stay light on screen, even when low opacity calls for white text.
        lightPanel = (contrastText(appearance.panelColor()) & 0xFFFFFF) == 0x000000;
        keyShadow = argb(lightPanel ? 0x60 : 0xD6, mix(effectiveSurface, 0x000000, 0.72));
        keyFace = readableOverlay(effectiveSurface,
                mix(effectiveSurface, appearance.accentColor(), 0.12), text, 0xE0);
        keyEdge = opaque(mix(effectiveSurface, appearance.accentColor(), 0.64));
        boundKeys = coloredKeys(appearance.boundKeyColor());
        conflictKeys = coloredKeys(appearance.conflictKeyColor());
        KeyColors free = coloredKeys(appearance.unboundKeyColor());
        unboundKeys = new KeyColors(free.face(), free.edge(), idleKeyText(free.face()));
        int neutralFace = opaque(mix(keySurface(), appearance.accentColor(), .12));
        neutralKeys = new KeyColors(neutralFace, keyEdge, idleKeyText(neutralFace));

        int selectedSurface = composite(effectiveSurface, selected & 0xFFFFFF, alpha(selected) / 255.0);
        accentText = contrastText(selectedSurface);

        controlSurface = keycapSurface(control);
        face = ensure(mix(controlSurface, text, .07), text, MIN_TEXT_CONTRAST);
        faceHover = ensure(mix(face, appearance.accentColor(), .14), text, MIN_TEXT_CONTRAST);
        faceSelected = opaque(selectedSurface);
        // On a light panel a disabled key is a faded light key, not a dark block.
        faceDisabled = lightPanel ? opaque(mix(neutralKeys.face(), effectiveSurface, .40))
                : opaque(mix(effectiveSurface, face, .50));
        accentBar = ensureVs(appearance.accentColor(), effectiveSurface, text, 3.0);
        rule = opaque(mix(effectiveSurface, text, .22));
        // There an opaque dark field reads as a black hole, so only shade whatever the panel shows.
        sink = lightPanel && (text & 0xFFFFFF) == 0xFFFFFF ? argb(0x40, 0x000000)
                : ensure(mix(effectiveSurface, inverse(text), .35), text, MIN_TEXT_CONTRAST);
        disabledText = lightPanel ? opaque(mix(faceDisabled, contrastText(faceDisabled), .55))
                : opaque(mix(effectiveSurface, text, .50));
        // There the main action takes the accent itself, so it does not read as one more disabled key.
        primaryFace = lightPanel ? ensure(appearance.accentColor(), contrastText(appearance.accentColor()),
                MIN_TEXT_CONTRAST) : opaque(mix(face, accentBar, .40));
        primaryText = contrastText(primaryFace);
        primaryHover = ensure(mix(primaryFace, lightPanel ? primaryText : text, .10), primaryText,
                MIN_TEXT_CONTRAST);
        dangerFace = keycapSurface(conflictHover);
    }

    public static AppearancePalette from(UiAppearance appearance) {
        if (appearance == null) throw new IllegalArgumentException("appearance is required");
        return new AppearancePalette(appearance);
    }

    public int panel() {
        return argb(Math.round(appearance.panelOpacity() * 2.55f), appearance.panelColor());
    }

    public int panelLight() { return panelLight; }
    /** Same color as {@link #rule()}. */
    public int border() { return rule; }
    public int text() { return text; }
    public int muted() { return muted; }
    public int accent() { return opaque(appearance.accentColor()); }
    /** Opaque mouse shell color, kept exact so custom colors survive the palette conversion. */
    public int mouseBodyColor() { return opaque(appearance.mouseBodyColor()); }
    public int red() { return red; }
    public int conflictSurface() { return conflictSurface; }
    public int conflictHover() { return conflictHover; }
    public int accentText() { return accentText; }
    public int control() { return control; }
    public int hover() { return hover; }
    public int selected() { return selected; }
    public int row() { return row; }
    public int rowAlternate() { return rowAlternate; }
    public int keyShadow() { return keyShadow; }
    public int keyFace() { return keyFace; }
    public int keyEdge() { return keyEdge; }
    public int effectiveSurface() { return effectiveSurface; }

    /** Opaque base that button faces are derived from. */
    public int controlSurface() { return controlSurface; }
    /** Opaque idle button face. */
    public int face() { return face; }
    public int faceHover() { return faceHover; }
    /** Selected tab and row fill. */
    public int faceSelected() { return faceSelected; }
    public int faceDisabled() { return faceDisabled; }
    /** Accent adjusted to stay visible on the panel: selection bars, field focus rings, hot scroll thumb. */
    public int accentBar() { return accentBar; }
    /** Whether the chosen panel colour is light, whatever its opacity. */
    public boolean lightPanel() { return lightPanel; }
    /** The accent as a strip across the darker front of a key with this top face. */
    public int accentStrip(int face) {
        int front = opaque(mix(face, 0x000000, .28));
        return ensureVs(appearance.accentColor(), front, contrastText(front), 2.5);
    }
    /** One-pixel separators. */
    public int rule() { return rule; }
    /** Text-field well, scrollbar track and diagram backing. */
    public int sink() { return sink; }
    public int disabledText() { return disabledText; }
    public int primaryFace() { return primaryFace; }
    public int primaryHover() { return primaryHover; }
    /** Label color on both {@link #primaryFace()} and {@link #primaryHover()}. */
    public int primaryText() { return primaryText; }
    public int dangerFace() { return dangerFace; }
    /** Top/left pixel bevel of a face. */
    public int bevelLight(int faceColor) { return opaque(mix(faceColor, 0xFFFFFF, .24)); }
    /** Bottom/right pixel bevel of a face. */
    public int bevelDark(int faceColor) { return opaque(mix(faceColor, 0x000000, .55)); }

    /** Black or white, whichever reads better on the given background. */
    public static int textOn(int background) { return contrastText(background); }

    /** Conflicts always retain their own type color, including keys with several bindings. */
    public KeyColors keyColors(boolean assigned, boolean conflict, boolean unbound) {
        return conflict ? conflictKeys : assigned ? boundKeys : unbound ? unboundKeys : neutralKeys;
    }

    public record KeyColors(int face, int edge, int text) {}

    private KeyColors coloredKeys(int color) {
        int surface = keySurface();
        int face = opaque(composite(surface, mix(surface, color, .50), 232 / 255.0));
        return new KeyColors(face, opaque(color), contrastText(face));
    }

    /** Light themes keep light physical keycaps even when their panel is translucent. */
    private int keySurface() {
        return contrastText(appearance.panelColor()) == 0xFF000000 ? appearance.panelColor() : effectiveSurface;
    }

    public int keyLegendColor(boolean assigned, boolean conflict, boolean unbound, boolean emphasized) {
        KeyColors colors = keyColors(assigned, conflict, unbound);
        return emphasized ? contrastText(colors.face()) : colors.text();
    }

    /** Idle legends are neutral gray; custom key faces still get readable text. */
    private int idleKeyText(int surface) {
        int foreground = contrastText(surface);
        if (foreground == 0xFF000000) return foreground;
        int gray = foreground == 0xFFFFFFFF ? 0xB8B8B8 : 0x4A4A4A;
        int endpoint = foreground & 0xFFFFFF;
        for (int step = 0; step <= 100; step++) {
            int candidate = mix(gray, endpoint, step / 100.0);
            if (contrastRatio(candidate, surface) >= MIN_TEXT_CONTRAST) return opaque(candidate);
        }
        return foreground;
    }

    /** Keycaps have an opaque outline underneath; use the surface assumed by contrast checks. */
    public int keycapSurface(int overlay) {
        return opaque(composite(effectiveSurface, overlay, alpha(overlay) / 255.0));
    }

    /** Light buttons can also sit outside a card; retain their tested surface there. */
    public int widgetSurface(int overlay) {
        if (text != 0xFF000000) return overlay;
        return opaque(composite(effectiveSurface, overlay, alpha(overlay) / 255.0));
    }

    /** Composite an ARGB overlay on the opaque panel surface used for contrast calculations. */
    public static int composite(int base, int overlay, double opacity) {
        double amount = Math.max(0.0, Math.min(1.0, opacity));
        int red = channel(base, overlay, 16, amount);
        int green = channel(base, overlay, 8, amount);
        int blue = channel(base, overlay, 0, amount);
        return (red << 16) | (green << 8) | blue;
    }

    public static double contrastRatio(int first, int second) {
        double left = luminance(first);
        double right = luminance(second);
        return (Math.max(left, right) + 0.05) / (Math.min(left, right) + 0.05);
    }

    private static int readableOverlay(int surface, int color, int foreground, int opacity) {
        int amount = Math.max(0, Math.min(255, opacity));
        int visible = composite(surface, color, amount / 255.0);
        if (contrastRatio(visible, foreground) >= 4.5) return argb(amount, color);

        int endpoint = contrastRatio(0x000000, foreground) >= contrastRatio(0xFFFFFF, foreground)
                ? 0x000000 : 0xFFFFFF;
        for (int step = 1; step <= 100; step++) {
            int adjusted = mix(color, endpoint, step / 100.0);
            visible = composite(surface, adjusted, amount / 255.0);
            if (contrastRatio(visible, foreground) >= 4.5) return argb(amount, adjusted);
        }
        // If even a fully tinted overlay cannot meet contrast at this alpha, use the readable
        // endpoint directly rather than letting a custom hue make labels disappear.
        return opaque(endpoint);
    }

    private static int readableRed(int surface, int foreground) {
        int color = foreground == 0xFFFFFFFF ? 0xFF8A8A : 0xB00020;
        int endpoint = foreground == 0xFFFFFFFF ? 0xFFFFFF : 0x000000;
        for (int step = 0; step <= 100; step++) {
            int candidate = mix(color, endpoint, step / 100.0);
            if (contrastRatio(candidate, surface) >= 4.5) return opaque(candidate);
        }
        return opaque(endpoint);
    }

    private static int readableForeground(int surface, int foreground, double ratio) {
        int endpoint = foreground == 0xFFFFFFFF ? 0xFFFFFF : 0x000000;
        for (int step = 1; step <= 100; step++) {
            int candidate = mix(surface, endpoint, step / 100.0);
            if (contrastRatio(candidate, surface) >= ratio) return opaque(candidate);
        }
        return opaque(endpoint);
    }

    /** Mixes the color away from the foreground until the two reach the requested contrast. */
    private static int ensure(int color, int foreground, double ratio) {
        int endpoint = inverse(foreground);
        for (int step = 0; step <= 100; step++) {
            int candidate = mix(color, endpoint, step / 100.0);
            if (contrastRatio(candidate, foreground) >= ratio) return opaque(candidate);
        }
        return opaque(endpoint);
    }

    /** Mixes the color toward the text color until it stands out from the background. */
    private static int ensureVs(int color, int background, int foreground, double ratio) {
        for (int step = 0; step <= 100; step++) {
            int candidate = mix(color, foreground, step / 100.0);
            if (contrastRatio(candidate, background) >= ratio) return opaque(candidate);
        }
        return opaque(foreground);
    }

    private static int inverse(int foreground) {
        return (foreground & 0xFFFFFF) == 0xFFFFFF ? 0x000000 : 0xFFFFFF;
    }

    private static int contrastText(int background) {
        int black = 0x000000;
        int white = 0xFFFFFF;
        return opaque(contrastRatio(background, black) >= contrastRatio(background, white) ? black : white);
    }

    private static int mix(int first, int second, double amount) {
        double mix = Math.max(0.0, Math.min(1.0, amount));
        int red = channel(first, second, 16, mix);
        int green = channel(first, second, 8, mix);
        int blue = channel(first, second, 0, mix);
        return (red << 16) | (green << 8) | blue;
    }

    private static int channel(int first, int second, int shift, double amount) {
        int left = (first >>> shift) & 0xFF;
        int right = (second >>> shift) & 0xFF;
        return (int) Math.round(left + (right - left) * amount);
    }

    private static double luminance(int color) {
        double red = linear((color >>> 16) & 0xFF);
        double green = linear((color >>> 8) & 0xFF);
        double blue = linear(color & 0xFF);
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static int alpha(int color) { return (color >>> 24) & 0xFF; }
    private static int argb(int alpha, int color) { return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0xFFFFFF); }
    private static int opaque(int color) { return 0xFF000000 | (color & 0xFFFFFF); }
}
