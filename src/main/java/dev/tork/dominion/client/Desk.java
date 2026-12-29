package dev.tork.dominion.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** Small, pixel-aligned drawing vocabulary shared by the tablet pages. */
abstract class Desk extends Screen {
    static final int PAPER = 0xFFEBF0E7,
            SOFT = 0xFFB6C7C4,
            MUTED = 0xFF91A9A7,
            GOLD = 0xFFF9C174,
            MINT = 0xFF7DE6BF,
            CORAL = 0xFFFF9583,
            INK = 0xFF101A20,
            BACK = 0xFF14232A,
            PANEL = 0xFF1C3037,
            ROW = 0xFF223A40,
            RULE = 0xFF335055,
            PRESS = 0xFF355659,
            SELECT = 0xFF26504C,
            WIN = 0xFF16433C,
            RED = 0xFF532F2F,
            BLUE = 0xFF8FCAEE,
            DISABLED = 0xFF253237;
    static final int[] THREAD =
            java.util.Arrays.stream(dev.tork.dominion.CityColor.values())
                    .mapToInt(t -> t.ink)
                    .toArray();
    static final int LEFT = 110, TOP = 47;
    protected int w, h, end, cw, mx, my, hoverFrames, frame, ticks;
    private int x0, y0;
    private float scale;
    protected GuiGraphicsExtractor g;

    private record Hit(int x, int y, int w, int h, Runnable fn) {
        boolean inside(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private String tooltip = "", lastTip = "";
    protected IntConsumer scroller;
    protected boolean editing, replace;
    protected String field = "";
    protected String notice = "";
    protected int until;
    private boolean error;

    Desk() {
        super(Component.literal("Железная держава"));
    }

    abstract void paint();

    // Pictures in picture use screen coordinates in 26.4, independent of the current UI transform.
    final void portrait(
            int x, int y, int width, int height, net.minecraft.world.entity.Entity model) {
        int left = Math.round(x0 + x * scale), top = Math.round(y0 + y * scale);
        var renderer = minecraft.getEntityRenderDispatcher().getRenderer(model);
        var state = renderer.createRenderState(model, 1f);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        float turn = over(x, y, width, height) ? (mx - x - width * .5f) * 340 / width : 14;
        if (state
                instanceof
                net.minecraft.client.renderer.entity.state.LivingEntityRenderState living) {
            living.bodyRot = 180 + turn;
            living.yRot = 0;
            living.xRot = 0;
        }
        var slope = new org.joml.Quaternionf().rotateX(-.068f);
        g.entity(
                state,
                Math.min(width * .52f, height * .364f) * scale,
                new org.joml.Vector3f(0, 1.083f, 0),
                new org.joml.Quaternionf().rotateZ((float) Math.PI).mul(slope),
                slope,
                left,
                top,
                Math.round(x0 + (x + width) * scale),
                Math.round(y0 + (y + height) * scale));
    }

    void toast(String text, boolean bad) {
        notice = text;
        error = bad;
        until = ticks + (bad ? 95 : 45);
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor draw) {
        if (width < 32 || height < 32) return;
        frame++;
        g = draw;
        scale = Math.min(1f, Math.min((width - 10) / 502f, (height - 10) / 312f));
        w = Math.min(664, (int) ((width - 10) / scale));
        h = Math.min(424, (int) ((height - 10) / scale));
        x0 = (int) ((width - w * scale) / 2);
        y0 = (int) ((height - h * scale) / 2);
        end = h - 31;
        cw = w - LEFT - 11;
        mx = (int) ((g.mouseX() - x0) / scale);
        my = (int) ((g.mouseY() - y0) / scale);
        hits.clear();
        tooltip = "";
        scroller = null;
        g.fill(0, 0, width, height, 0x9910181C);
        g.pose().pushMatrix().translate(x0, y0).scale(scale);
        box(-2, -2, w + 4, h + 4, 0xA9080E11);
        box(0, 0, w, h, INK);
        edge(0, 0, w, h, RULE);
        box(1, 1, w - 2, 34, BACK);
        line(1, 35, w - 2, 1, RULE);
        line(1, h - 25, w - 2, 1, RULE);
        paint();
        if (ticks < until) {
            box(2, h - 24, w - 4, 22, error ? RED : WIN);
            txt(10, h - 17, notice, error ? CORAL : MINT, w - 20);
        }
        if (!tooltip.equals(lastTip)) {
            hoverFrames = 0;
            lastTip = tooltip;
        }
        if (!tooltip.isEmpty() && ++hoverFrames >= 10) {
            g.nextStratum();
            int tw = Math.min(258, font.width(tooltip) + 14);
            var lines = font.split(Component.literal(tooltip), tw - 12);
            int th = 10 + lines.size() * 11;
            int x = Math.clamp(mx + 8, 3, w - tw - 3),
                    y = my + th + 15 < h ? my + 11 : Math.max(3, my - th - 5);
            box(x, y, tw, th, 0xFF102126);
            edge(x, y, tw, th, 0xFF537373);
            for (var s : lines) {
                g.text(font, s, x + 6, y + 6, PAPER, false);
                y += 11;
            }
        }
        g.pose().popMatrix();
        g = null;
    }

    void line(int x, int y, int width, int height, int color) {
        if (width > 0 && height > 0) g.fill(x, y, x + width, y + height, color);
    }

    void box(int x, int y, int width, int height, int color) {
        line(x, y, width, height, color);
    }

    void edge(int x, int y, int width, int height, int color) {
        line(x, y, width, 1, color);
        line(x, y + height - 1, width, 1, color);
        line(x, y, 1, height, color);
        line(x + width - 1, y, 1, height, color);
    }

    void tile(int x, int y, int width, int height) {
        box(x, y, width, height, PANEL);
        line(x, y, width, 1, RULE);
    }

    boolean over(int x, int y, int width, int height) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    void hit(int x, int y, int width, int height, Runnable action) {
        if (action != null) hits.add(new Hit(x, y, width, height, action));
    }

    void tip(int x, int y, int width, int height, String msg) {
        if (over(x, y, width, height) && !msg.isEmpty()) tooltip = msg;
    }

    String trim(String s, int width) {
        return font.width(s) <= width
                ? s
                : font.plainSubstrByWidth(s, Math.max(0, width - font.width("…"))) + "…";
    }

    void txt(int x, int y, String s, int color, int limit) {
        if (s == null || s.isEmpty() || limit <= 0) return;
        String t = trim(s, limit);
        if (!s.equals(t)) tip(x, y - 2, limit, 13, s);
        g.text(font, t, x, y, color, false);
    }

    void right(int right, int y, String s, int color, int limit) {
        String t = trim(s, limit);
        txt(right - font.width(t), y, t, color, limit);
        if (!t.equals(s)) tip(right - limit, y - 1, limit, 11, s);
    }

    void mid(int x, int y, int width, String s, int color) {
        String t = trim(s, width);
        if (!s.equals(t)) tip(x, y - 2, width, 12, s);
        txt(x + (width - font.width(t)) / 2, y, t, color, width);
    }

    int wrap(int x, int y, int width, String s, int color, int max) {
        var lines = font.split(Component.literal(s), width);
        int n = Math.min(max, lines.size());
        for (int i = 0; i < n; i++) g.text(font, lines.get(i), x, y + i * 11, color, false);
        if (n < lines.size()) tip(x, y - 1, width, n * 11 + 2, s);
        return y + n * 11;
    }

    void bar(int x, int y, int width, int value, int max, int color) {
        line(x, y, width, 4, INK);
        int filled = Math.clamp((int) ((long) width * value / Math.max(1, max)), 0, width);
        line(x, y, filled, 4, color);
    }

    void btn(int x, int y, int width, String s, Runnable run) {
        button(x, y, width, s, 0, run);
    }

    void gold(int x, int y, int width, String s, Runnable run) {
        button(x, y, width, s, 1, run);
    }

    void on(int x, int y, int width, String s, boolean current, Runnable run) {
        button(x, y, width, s, current ? 2 : 0, run);
    }

    void danger(int x, int y, int width, String s, Runnable run) {
        button(x, y, width, s, 3, run);
    }

    void button(int x, int y, int width, String s, int style, Runnable run) {
        boolean hot = run != null && over(x, y, width, 19);
        int bg =
                run == null
                        ? DISABLED
                        : style == 1
                                ? (hot ? 0xFFFFD499 : GOLD)
                                : style == 2
                                        ? (hot ? 0xFF30605B : SELECT)
                                        : style == 3
                                                ? (hot ? 0xFF78403B : RED)
                                                : (hot ? PRESS : ROW);
        int fg =
                run == null
                        ? MUTED
                        : style == 1 ? INK : style == 2 ? MINT : style == 3 ? CORAL : PAPER;
        box(x, y, width, 19, bg);
        if (style != 1)
            edge(
                    x,
                    y,
                    width,
                    19,
                    hot ? SOFT : style == 2 ? 0xFF47877B : style == 3 ? 0xFF79413E : RULE);
        mid(x + 4, y + 6, width - 8, s, fg);
        hit(x, y, width, 19, run);
    }

    void editField(int x, int y, int width, String placeholder) {
        box(x, y, width, 20, INK);
        edge(x, y, width, 20, editing ? GOLD : RULE);
        if (editing)
            net.minecraft.client.Minecraft.getInstance()
                    .textInputManager()
                    .setTextInputArea(
                            x0 + Math.round((x + 5) * scale),
                            y0 + Math.round((y + 3) * scale),
                            x0 + Math.round((x + width - 5) * scale),
                            y0 + Math.round((y + 18) * scale));
        if (replace && editing)
            box(x + 4, y + 4, Math.min(width - 8, font.width(field) + 3), 12, SELECT);
        txt(
                x + 6,
                y + 6,
                field.isEmpty() && !editing
                        ? placeholder
                        : field + (editing && (ticks / 9) % 2 == 0 ? "_" : ""),
                field.isEmpty() && !editing ? MUTED : PAPER,
                width - 11);
        hit(
                x,
                y,
                width,
                20,
                () -> {
                    focusName(true);
                    replace = !field.isEmpty();
                });
        tip(x, y, width, 20, "До 24 знаков. Ctrl+A выделить, Ctrl+V вставить.");
    }

    void crest(int x, int y, int color) {
        line(x + 1, y, 17, 13, color);
        line(x + 3, y + 13, 13, 2, color);
        line(x + 5, y + 15, 9, 2, color);
        line(x + 7, y + 17, 5, 2, color);
        line(x + 3, y + 2, 13, 9, INK);
        line(x + 5, y + 10, 9, 3, INK);
        line(x + 7, y + 13, 5, 2, INK);
        line(x + 8, y + 3, 3, 10, color);
        line(x + 5, y + 5, 9, 2, color);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
    }

    @Override
    public void removed() {
        focusName(false);
        // DominionClient.tick handles transitions between the tablet, dossier and the world.
        super.removed();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (!e.isLeftMouse() || scale == 0) return false;
        int x = (int) ((e.x() - x0) / scale), y = (int) ((e.y() - y0) / scale);
        mx = x;
        my = y;
        focusName(false);
        for (var item : hits.reversed())
            if (item.inside(x, y)) {
                net.minecraft.client.Minecraft.getInstance()
                        .getSoundManager()
                        .play(
                                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK,
                                        .92f,
                                        .4f));
                item.fn.run();
                return true;
            }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (scroller != null && dy != 0) {
            scroller.accept(dy > 0 ? -1 : 1);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent key) {
        if (editing) {
            var keyboard = net.minecraft.client.Minecraft.getInstance().keyboardHandler;
            if (key.isSelectAll()) {
                replace = true;
                return true;
            }
            if (key.isCopy() || key.isCut()) {
                if (replace) {
                    keyboard.setClipboard(field);
                    if (key.isCut()) {
                        field = "";
                        replace = false;
                    }
                }
                return true;
            }
            if (key.isPaste()) {
                keyboard.getClipboard()
                        .codePoints()
                        .limit(256)
                        .forEach(cp -> charTyped(new CharacterEvent(cp)));
                return true;
            }
            switch (key.key()) {
                case InputConstants.KEY_ESCAPE,
                        InputConstants.KEY_RETURN,
                        InputConstants.KEY_NUMPADENTER ->
                        focusName(false);
                case InputConstants.KEY_BACKSPACE, InputConstants.KEY_DELETE -> {
                    if (replace) field = "";
                    else if (!field.isEmpty())
                        field = field.substring(0, field.offsetByCodePoints(field.length(), -1));
                    replace = false;
                }
            }
            return true;
        }
        if (DominionClient.tablet.matches(key)) {
            onClose();
            return true;
        }
        if (scroller != null
                && (key.key() == InputConstants.KEY_UP || key.key() == InputConstants.KEY_DOWN)) {
            scroller.accept(key.key() == InputConstants.KEY_UP ? -1 : 1);
            return true;
        }
        return super.keyPressed(key);
    }

    final void focusName(boolean enabled) {
        if (editing == enabled) return;
        editing = enabled;
        if (!enabled) replace = false;
        net.minecraft.client.Minecraft.getInstance().onTextInputFocusChange(this, enabled);
    }

    @Override
    public boolean isInputCaptured() {
        return editing || super.isInputCaptured();
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        if (!editing) return false;
        if (e.isAllowedChatCharacter()
                && (Character.isLetterOrDigit(e.codepoint())
                        || " ._-".contains(e.codepointAsString()))) {
            if (replace) {
                field = "";
                replace = false;
            }
            if (field.codePointCount(0, field.length()) < 24) field += e.codepointAsString();
        }
        return true;
    }
}
