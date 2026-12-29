package dev.tork.dominion.client;

import com.mojang.blaze3d.platform.InputConstants;

import dev.tork.dominion.Point;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * Move the preview without moving the crosshair. Only the normal confirmation places a building.
 */
final class SiteCoordinates extends Screen {
    private static final String[] AXES = {"X", "Y", "Z"};
    private final EditBox[] fields = new EditBox[3];
    private final Point previous;
    private Point current;
    private int step = 1, x, y;
    private boolean loading, valid = true;
    private Button keep;

    SiteCoordinates(Point last, Point start) {
        super(Component.literal("Координаты чертежа"));
        previous = last;
        current = start;
    }

    private Button button(int dx, int dy, int width, String label, Runnable press) {
        return addRenderableWidget(
                Button.builder(Component.literal(label), b -> press.run())
                        .bounds(x + dx, y + dy, width, 19)
                        .build());
    }

    @Override
    protected void init() {
        x = 6;
        y = Math.max(4, (height - 210) / 2);
        loading = true;
        int[] values = {current.x(), current.y(), current.z()};
        for (int i = 0; i < 3; i++) {
            int top = 33 + 24 * i, axis = i;
            var field =
                    new EditBox(
                            font,
                            x + 20,
                            y + top,
                            78,
                            19,
                            Component.literal("Координата " + AXES[i]));
            field.setMaxLength(9);
            field.setValue(Integer.toString(values[i]));
            field.setResponder(s -> read());
            fields[i] = addRenderableWidget(field);
            button(102, top, 24, "−", () -> move(axis, -step));
            button(128, top, 24, "+", () -> move(axis, step));
        }
        addRenderableWidget(
                Button.builder(
                                Component.literal("Шаг " + step),
                                b -> {
                                    step = step == 1 ? 5 : step == 5 ? 10 : 1;
                                    b.setMessage(Component.literal("Шаг " + step));
                                })
                        .bounds(x + 8, y + 106, 65, 19)
                        .build());
        button(76, 106, 76, "Повернуть", DominionClient::turnSite);
        button(8, 161, 144, "К прицелу", () -> closeWith(null));
        keep =
                button(
                        8,
                        183,
                        144,
                        "Зафиксировать",
                        () -> {
                            if (valid) closeWith(current);
                        });
        loading = false;
        read();
    }

    private void read() {
        if (loading) return;
        try {
            int[] coord = new int[3];
            for (int i = 0; i < 3; i++) {
                coord[i] = Integer.parseInt(fields[i].getValue().trim());
                if (Math.abs(coord[i]) > 30000000) throw new NumberFormatException();
            }
            current = new Point(coord[0], coord[1], coord[2]);
            DominionClient.anchor(current);
            valid = true;
        } catch (NumberFormatException ignored) {
            valid = false;
        }
        keep.active = valid;
    }

    private void move(int axis, int delta) {
        int value =
                switch (axis) {
                    case 0 -> current.x();
                    case 1 -> current.y();
                    default -> current.z();
                };
        fields[axis].setValue(Integer.toString(value + delta));
        setFocused(null);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_RETURN
                || event.key() == InputConstants.KEY_NUMPADENTER) {
            if (valid) closeWith(current);
            return true;
        }
        int mask = BlueprintKeys.forEvent(event);
        if (mask != 0 && !(getFocused() instanceof EditBox)) {
            Point moved = BlueprintKeys.shift(current, mask, step);
            loading = true;
            fields[0].setValue(Integer.toString(moved.x()));
            fields[1].setValue(Integer.toString(moved.y()));
            fields[2].setValue(Integer.toString(moved.z()));
            loading = false;
            read();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor draw) {}

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(x, y, x + 160, y + 210, 0xF312232A);
        g.fill(x, y, x + 2, y + 210, 0xFF81E4C2);
        g.text(font, "Центр фундамента", x + 8, y + 7, 0xFFFFCF84, false);
        g.text(
                font,
                font.plainSubstrByWidth(
                        BlueprintKeys.horizontal() + " по взгляду  ·  " + BlueprintKeys.vertical(),
                        144),
                x + 8,
                y + 20,
                0xFFB6C7C4,
                false);
        for (int i = 0; i < 3; i++)
            g.text(font, AXES[i], x + 8, y + 39 + i * 24, 0xFF8AEBBF, false);
        String msg = valid ? DominionClient.placementStatus() : "Нужны целые координаты";
        if (msg.isEmpty())
            msg =
                    "Участок свободен. После фиксации "
                            + DominionClient.label(DominionClient.tablet)
                            + " ставит здание.";
        int color = valid && DominionClient.placementStatus().isEmpty() ? 0xFF8AEBBF : 0xFFFFA18C;
        int yy = y + 129;
        for (var line : font.split(Component.literal(msg), 144)) {
            if (yy > y + 151) break;
            g.text(font, line, x + 8, yy, color, false);
            yy += 10;
        }
        super.extractRenderState(g);
    }

    private void closeWith(Point point) {
        DominionClient.anchor(point);
        minecraft.gui.setScreen(null);
    }

    @Override
    public void onClose() {
        closeWith(previous);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
