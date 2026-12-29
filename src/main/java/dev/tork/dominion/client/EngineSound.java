package dev.tork.dominion.client;

import dev.tork.dominion.Dominion;
import dev.tork.dominion.Machine;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

import java.util.IdentityHashMap;
import java.util.Map;

/** One spatial, smoothly fading motor per moving vehicle. Parked vehicles use no sound channels. */
final class EngineSound extends AbstractTickableSoundInstance {
    private final Machine vehicle;
    private static final Map<Machine, EngineSound> visible = new IdentityHashMap<>();

    private EngineSound(Machine machine) {
        super(
                machine.airborne() ? Dominion.ROTOR : Dominion.ENGINE,
                SoundSource.NEUTRAL,
                SoundInstance.createUnseededRandom());
        vehicle = machine;
        looping = true;
        delay = 0;
        volume = .025f;
        pitch = .86f;
        position();
    }

    static void register() {
        ClientEntityEvents.ENTITY_LOAD.register(
                (entity, level) -> {
                    if (entity instanceof Machine m) visible.put(m, null);
                });
        ClientEntityEvents.ENTITY_UNLOAD.register(
                (entity, level) -> {
                    if (entity instanceof Machine m) {
                        var old = visible.remove(m);
                        if (old != null) old.stop();
                    }
                });
        ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, mc) -> {
                    for (var s : visible.values()) if (s != null) s.stop();
                    visible.clear();
                });
        ClientTickEvents.END_CLIENT_TICK.register(
                mc -> {
                    if (mc.player == null || mc.level == null || mc.isPaused()) return;
                    var manager = mc.getSoundManager();
                    for (var entry : visible.entrySet()) {
                        var m = entry.getKey();
                        if (m.tickCount % 5 != 0
                                || m.isRemoved()
                                || m.isSilent()
                                || !m.running()
                                || m.level() != mc.level
                                || mc.player.distanceToSqr(m) > 22 * 22) continue;
                        var current = entry.getValue();
                        if (current == null || current.isStopped() || !manager.isActive(current)) {
                            var s = new EngineSound(m);
                            entry.setValue(s);
                            manager.play(s);
                        }
                    }
                });
    }

    private void position() {
        x = vehicle.getX();
        y = vehicle.getY() + .8;
        z = vehicle.getZ();
    }

    @Override
    public void tick() {
        var mc = Minecraft.getInstance();
        if (vehicle.isRemoved()
                || vehicle.level() != mc.level
                || mc.player == null
                || vehicle.isSilent()
                || mc.player.distanceToSqr(vehicle) > 26 * 26) {
            stop();
            return;
        }
        position();
        float speed = (float) Math.min(1, vehicle.getDeltaMovement().length() * 2.9);
        float target = vehicle.running() ? (vehicle.airborne() ? .30f : .34f) : 0;
        volume += (target - volume) * .13f;
        pitch +=
                ((vehicle.airborne() ? .97f : .86f)
                                + speed * (vehicle.airborne() ? .1f : .27f)
                                - pitch)
                        * .11f;
        if (volume < .008f) stop();
    }
}
