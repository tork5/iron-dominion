package dev.tork.dominion;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;

/**
 * A common service weapon. Ammunition comes from the shooter's own colony, never a client count.
 */
public final class Iskra extends Item {
    public static final Cargo PRICE = Cargo.supplies(0, 0, 5).add(Good.COIN, 3);

    public Iskra(Item.Properties settings) {
        super(settings);
    }

    static String issue(ServerPlayer p, Colony c) {
        if (c.traditional || !p.level().getGameRules().get(WorldConflict.Options.MODERN))
            return "Огнестрел отключён";
        if (!c.office(p.getUUID()).army()) return "Нет доступа к оружейной";
        if (!c.tech.contains(Tech.SMALL_ARMS)) return "Изучи стрелковое дело";
        if (c.level(Kind.ARMORY) == 0 || !c.powered) return "Запусти оружейный завод";
        if (c.count(Job.ENGINEER) == 0) return "Назначь инженера";
        if (p.level() != p.level().getServer().overworld()
                || new Point(p.blockPosition()).distance(c.hall().origin) > c.radius())
            return "Для получения оружия вернись в город";
        if (p.getInventory().getFreeSlot() < 0) return "Освободи слот в инвентаре";
        if (!c.stock.spend(PRICE)) return "Не хватает · " + c.stock.shortage(PRICE);
        if (!p.addItem(new ItemStack(Dominion.ISKRA))) {
            c.stock.add(PRICE);
            return "Нет места в инвентаре";
        }
        c.log(p.getPlainTextName() + " получает карабин «Искра».");
        return "";
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isPassenger() || player.getCooldowns().isOnCooldown(stack))
            return InteractionResult.FAIL;
        if (player instanceof ServerPlayer p && !fire(p, stack, hand))
            return InteractionResult.FAIL;
        if (!stack.isEmpty()) player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity actor) {
        return 72000;
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        // The model supplies the firing cycle. Vanilla bow use twists the stock into the camera.
        return ItemUseAnimation.NONE;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (user instanceof ServerPlayer p && remaining < 72000 && remaining % 12 == 0) {
            if (p.isPassenger() || !fire(p, stack, p.getUsedItemHand())) user.stopUsingItem();
        }
    }

    private static boolean fire(ServerPlayer shooter, ItemStack stack, InteractionHand hand) {
        ServerLevel w = shooter.level();
        if (!w.getGameRules().get(WorldConflict.Options.MODERN)) return false;
        var data = DominionData.get(w.getServer());
        var town = data.local(shooter);
        var c = town == null ? data.member(shooter.getUUID()) : town;
        if (shooter.getCooldowns().isOnCooldown(stack)) return false;
        if (c == null
                || !c.office(shooter.getUUID()).army()
                || !c.tech.contains(Tech.SMALL_ARMS)
                || shooter.isSpectator()) {
            shooter.sendOverlayMessage(
                    Component.literal("Нужны допуск к оружейной и стрелковое дело"));
            return false;
        }
        if (c.stock.get(Good.AMMO) == 0) {
            shooter.sendOverlayMessage(Component.literal("Боезапас на складе исчерпан"));
            return false;
        }
        c.stock.add(Good.AMMO, -1);
        data.setDirty();
        shooter.getCooldowns().addCooldown(stack, 10);
        Vec3 start = shooter.getEyePosition(), forward = shooter.getViewVector(1);
        var ray =
                w.clip(
                        new ClipContext(
                                start,
                                start.add(forward.scale(48)),
                                ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE,
                                shooter));
        Vec3 end = ray.getLocation();
        Entity target = null;
        for (var entity :
                w.getEntities(
                        shooter,
                        new AABB(start, end).inflate(1.0),
                        e -> e.isPickable() && !e.isSpectator() && e.isAlive())) {
            var impact = entity.getBoundingBox().inflate(.12).clip(start, end);
            if (impact.isPresent()) {
                target = entity;
                end = impact.get();
            }
        }
        Combat.trail(w, start.add(forward.scale(.65)).add(0, -.16, 0), end, false);
        w.playSound(
                null, shooter, Dominion.SHOT, net.minecraft.sounds.SoundSource.PLAYERS, .8f, 1.0f);
        if (target != null && Combat.opponent(target, c, false))
            target.hurtServer(
                    w,
                    shooter.damageSources().playerAttack(shooter),
                    target instanceof Machine ? 4f : 8f);
        stack.hurtAndBreak(1, shooter, hand);
        if (c.stock.get(Good.AMMO) <= 10)
            shooter.sendOverlayMessage(
                    Component.literal("Общий боезапас · " + c.stock.get(Good.AMMO)));
        return true;
    }
}
