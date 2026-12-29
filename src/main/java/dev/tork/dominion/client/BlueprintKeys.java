package dev.tork.dominion.client;

import com.mojang.blaze3d.platform.InputConstants;

import dev.tork.dominion.Point;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.Direction;

/** Arrows are relative to the camera. The numeric X/Y/Z buttons always edit world axes. */
final class BlueprintKeys {
    private static final String[] ACTIONS = {"right", "left", "raise", "lower", "forward", "back"};
    private static final String[] DEFAULTS = {
        "right", "left", "keypad.add", "keypad.subtract", "up", "down"
    };
    private static final String[] SHORT = {"→", "←", "Num +", "Num −", "↑", "↓"};
    private static final KeyMapping[] keys = new KeyMapping[6];

    private BlueprintKeys() {}

    static void register(KeyMapping.Category category) {
        for (int i = 0; i < keys.length; i++)
            keys[i] =
                    DominionClient.key(
                            "shift_" + ACTIONS[i],
                            InputConstants.getKey("key.keyboard." + DEFAULTS[i]).getValue(),
                            category);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK
                .register(
                        mc -> {
                            if (!DominionClient.placing() || mc.gui.screen() != null) return;
                            // The previous pack bound Xaero's quick waypoint to Num +.
                            // Suppress that one shortcut only during placement, without rewriting
                            // the profile.
                            var waypoint = KeyMapping.get("gui.xaero_instant_waypoint");
                            if (waypoint == null || waypoint.isUnbound()) return;
                            for (var key : keys)
                                if (key.same(waypoint)) {
                                    while (waypoint.consumeClick()) {}
                                    waypoint.setDown(false);
                                    break;
                                }
                        });
    }

    static String label(int i) {
        return keys[i].isDefault() ? SHORT[i] : DominionClient.label(keys[i]);
    }

    static String horizontal() {
        return label(1) + " " + label(4) + " " + label(5) + " " + label(0);
    }

    static String vertical() {
        return label(2) + " / " + label(3);
    }

    static int pressed() {
        int mask = 0;
        for (int i = 0; i < keys.length; i++) {
            boolean active = keys[i].isDown();
            while (keys[i].consumeClick()) active = true;
            if (active) mask |= 1 << i;
        }
        return mask;
    }

    static int forEvent(KeyEvent event) {
        for (int i = 0; i < keys.length; i++)
            if (!keys[i].isUnbound() && keys[i].matches(event)) return 1 << i;
        return 0;
    }

    static Point shift(Point from, int mask, int step) {
        return shift(from, mask, step, Minecraft.getInstance().gameRenderer.mainCamera().yRot());
    }

    static Point shift(Point from, int mask, int step, float yaw) {
        var front = Direction.fromYRot(yaw);
        var right = front.getClockWise();
        int horizontal = step * ((mask & 1) - ((mask >> 1) & 1)),
                vertical = step * (((mask >> 2) & 1) - ((mask >> 3) & 1)),
                forward = step * (((mask >> 4) & 1) - ((mask >> 5) & 1));
        return from.plus(
                horizontal * right.getStepX() + forward * front.getStepX(),
                vertical,
                horizontal * right.getStepZ() + forward * front.getStepZ());
    }
}
