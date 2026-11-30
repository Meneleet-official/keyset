package dev.keyset.editor;

import dev.keyset.editor.MouseContours.Shape;
import dev.keyset.editor.MouseDiagramLayout.Control;
import dev.keyset.editor.MouseDiagramLayout.Rect;
import dev.keyset.profile.AppearancePalette;

/** Stepped pixel mouse artwork; all colors and hit regions remain configurable. */
public final class MouseDiagramPainter {
    @FunctionalInterface
    public interface Canvas { void fill(int left, int top, int right, int bottom, int color); }
    public record State(boolean hovered, boolean selected, boolean assigned, boolean conflict, boolean focused,
                        boolean free) {
        public State(boolean hovered, boolean selected, boolean assigned, boolean conflict, boolean focused) {
            this(hovered, selected, assigned, conflict, focused, false);
        }
    }

    private MouseDiagramPainter() {}

    public static void shell(Canvas canvas, MouseDiagramLayout layout, AppearancePalette palette) {
        shell(canvas, layout.body(), palette);
        Rect side = layout.sideBody();
        if (side.width() < 1 || side.height() < 1) return;
        shellSurface(canvas, Shape.SIDE_BODY, side, palette);
        // A short inset seam marks the primary button at the nose without a protruding overlay.
        int frontX = side.x() + Math.max(2, side.width() / 24);
        int frontY = side.y() + Math.max(3, side.height() / 5);
        int frontEnd = side.x() + Math.max(3, side.width() / 3);
        if (frontEnd > frontX && frontY < side.bottom()) {
            canvas.fill(frontX, frontY, frontEnd, frontY + 1,
                opaque(mix(shellFace(palette), shellInk(palette), .30)));
        }
        // A straight seam gives the rectangular side panel a shallow base.
        int seamColor = opaque(mix(shellFace(palette), shellInk(palette), .16));
        int seamY = side.y() + side.height() * 88 / 100;
        int seamStart = side.x() + side.width() * 4 / 100;
        int seamEnd = side.x() + side.width() * 96 / 100;
        canvas.fill(seamStart, seamY, seamEnd, seamY + Math.max(1, side.height() / 28), seamColor);
    }

    public static void shell(Canvas canvas, Rect body, AppearancePalette palette) {
        if (body.width() < 1 || body.height() < 1) return;
        shellSurface(canvas, Shape.BODY, body, palette);
    }

    private static void shellSurface(Canvas canvas, Shape shape, Rect body, AppearancePalette palette) {
        int face = shellFace(palette);
        int edge = opaque(mix(face, shellInk(palette), .30));
        MouseContours.fill(canvas, shape, translated(body, 0, 1), palette.keyShadow());
        MouseContours.fill(canvas, shape, body, edge);
        // The same layers as a keycap: outline, darker front and a top face that stops short of the bottom.
        MouseContours.fill(canvas, shape, inset(body, 1), opaque(mix(face, 0x000000, .28)));
        MouseContours.fill(canvas, shape, top(body, 4), face);
    }

    public static void button(Canvas canvas, Control control, Rect bounds, AppearancePalette palette, State state) {
        var colors = palette.keyColors(state.assigned(), state.conflict(), state.free());
        if (control.ordinal() >= Control.EXTRA6.ordinal()) {
            KeycapPainter.draw(canvas::fill, bounds.x(), bounds.y(), bounds.width(), bounds.height(), palette,
                new KeycapPainter.State(state.hovered(), state.selected(), state.assigned(), state.conflict(),
                    state.focused(), state.free()));
            return;
        }
        Shape shape = switch (control) {
            case LEFT -> Shape.LEFT;
            case RIGHT -> Shape.RIGHT;
            case MIDDLE -> Shape.WHEEL;
            case SIDE5 -> Shape.SIDE_FRONT;
            case SIDE4 -> Shape.SIDE_REAR;
            default -> throw new IllegalStateException("Unexpected control");
        };
        int edge = state.selected() || state.focused() ? palette.text()
            : state.hovered() ? opaque(mix(colors.edge(), palette.text(), .45)) : colors.edge();
        int base = opaque(mix(colors.face(), 0x000000, .28));
        MouseContours.fill(canvas, shape, translated(bounds, 0, 1), palette.keyShadow());
        MouseContours.fill(canvas, shape, bounds, edge);
        MouseContours.fill(canvas, shape, inset(bounds, 1), base);
        boolean small = bounds.height() < 14 || control == Control.MIDDLE;
        Rect face = top(bounds, small ? 3 : 4);
        if (state.selected() && bounds.height() >= 12) {
            // A pressed plate loses its top row, exactly like a pressed key.
            face = new Rect(face.x(), face.y() + 1, face.width(), Math.max(1, face.height() - 1));
        }
        MouseContours.fill(canvas, shape, face, colors.face());
        if (face.width() >= 6 && face.height() >= 6) {
            canvas.fill(face.x() + 1, face.y(), face.right() - 1, face.y() + 1,
                opaque(mix(colors.face(), palette.text(), .16)));
        }
        if ((state.assigned() || state.conflict() || state.selected()) && bounds.width() > 6 && bounds.height() > 8) {
            canvas.fill(bounds.x() + 3, bounds.bottom() - 3, bounds.right() - 3, bounds.bottom() - 2, colors.edge());
        }
        if (control == Control.MIDDLE) {
            int rib = opaque(mix(colors.face(), labelColor(control, palette, state), .32));
            ribs(canvas, face, rib, true);
        }
    }

    /** The full recessed wheel is clickable; its small caption sits on the wheel itself. */
    public static int wheelHeight(Rect bounds) { return bounds.height(); }

    public static int labelColor(Control control, AppearancePalette palette, State state) {
        return palette.keyLegendColor(state.assigned(), state.conflict(), state.free(),
            state.hovered() || state.selected() || state.focused());
    }

    private static void ribs(Canvas canvas, Rect wheel, int color, boolean caption) {
        int inset = Math.max(1, wheel.width() / 5);
        int gap = Math.max(2, wheel.height() / 12);
        int center = wheel.y() + wheel.height() / 2;
        int captionHalfHeight = Math.max(4, Math.min(10, wheel.height() / 5));
        for (int y = wheel.y() + 3; y < wheel.bottom() - 2; y += gap) {
            if (caption && y >= center - captionHalfHeight && y <= center + captionHalfHeight) continue;
            int left = wheel.x() + inset, right = wheel.right() - inset;
            if (right > left && MouseContours.contains(Shape.WHEEL, wheel, left + .5, y + .5)
                    && MouseContours.contains(Shape.WHEEL, wheel, right - .5, y + .5))
                canvas.fill(left, y, right, y + 1, color);
        }
    }

    private static int shellFace(AppearancePalette palette) {
        return palette.mouseBodyColor();
    }

    private static int shellInk(AppearancePalette palette) {
        return AppearancePalette.contrastRatio(shellFace(palette), 0xFFFFFF)
            >= AppearancePalette.contrastRatio(shellFace(palette), 0) ? 0xFFFFFF : 0;
    }

    private static Rect inset(Rect rect, int amount) {
        if (rect.width() <= amount * 2 || rect.height() <= amount * 2) return rect;
        return new Rect(rect.x() + amount, rect.y() + amount, rect.width() - amount * 2, rect.height() - amount * 2);
    }
    /** The top face of a shape: inset two pixels, with {@code depth} extra pixels of front left below. */
    private static Rect top(Rect rect, int depth) {
        Rect face = inset(rect, 2);
        int lower = depth - 2;
        if (face.height() <= lower) return face;
        return new Rect(face.x(), face.y(), face.width(), face.height() - lower);
    }
    private static Rect translated(Rect rect, int x, int y) {
        return new Rect(rect.x() + x, rect.y() + y, rect.width(), rect.height());
    }
    private static int mix(int a, int b, double amount) { return AppearancePalette.composite(a, b, amount); }
    private static int opaque(int color) { return 0xFF000000 | color & 0xFFFFFF; }
}

