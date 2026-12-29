package dev.tork.dominion;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;

/** The journal must also be readable on a dedicated server running with English assets. */
final class Casualties {
    private Casualties() {}

    static String reason(DamageSource source) {
        var attacker = source.getEntity();
        String why =
                switch (source.getMsgId()) {
                    case "fall", "flyIntoWall", "stalagmite" -> "падение с высоты";
                    case "fallingStalactite" -> "падение сталактита";
                    case "inFire", "onFire", "campfire", "hotFloor", "fireworks" -> "ожоги";
                    case "lava" -> "лава";
                    case "drown" -> "утопление";
                    case "freeze" -> "переохлаждение";
                    case "inWall" -> "удушье внутри блока";
                    case "cramming" -> "давка";
                    case "explosion", "explosion.player", "badRespawnPoint" -> "взрыв";
                    case "starve" -> "голод";
                    case "outOfWorld" -> "падение в пустоту";
                    case "lightningBolt" -> "удар молнии";
                    case "wither" -> "иссушение";
                    case "magic", "indirectMagic", "dragonBreath" -> "магия";
                    case "anvil", "fallingBlock" -> "падающий блок";
                    case "cactus", "sweetBerryBush", "thorns" -> "шипы";
                    case "arrow", "trident", "thrown", "fireball", "witherSkull", "mobProjectile" ->
                            "попадание снаряда";
                    case "player", "mob", "mob.item", "sting" -> "атака";
                    case "genericKill" -> "команда уничтожения";
                    case "generic" -> "смертельный урон";
                    default -> "урон (" + source.getMsgId() + ")";
                };
        if (attacker == null) return why;
        if (attacker instanceof Player player) return why + " · игрок " + player.getPlainTextName();
        if (attacker.hasCustomName()) return why + " · " + attacker.getCustomName().getString();
        String name =
                switch (attacker.getType().getDescriptionId()) {
                    case "entity.minecraft.zombie" -> "зомби";
                    case "entity.minecraft.husk" -> "кадавр";
                    case "entity.minecraft.zombie_villager" -> "зомби-житель";
                    case "entity.minecraft.drowned" -> "утопленник";
                    case "entity.minecraft.skeleton" -> "скелет";
                    case "entity.minecraft.stray" -> "зимогор";
                    case "entity.minecraft.creeper" -> "крипер";
                    case "entity.minecraft.spider" -> "паук";
                    case "entity.minecraft.cave_spider" -> "пещерный паук";
                    case "entity.minecraft.pillager" -> "разбойник";
                    case "entity.minecraft.vindicator" -> "поборник";
                    case "entity.minecraft.witch" -> "ведьма";
                    case "entity.minecraft.ravager" -> "разоритель";
                    case "entity.minecraft.enderman" -> "странник Края";
                    default -> attacker.getName().getString();
                };
        return why + " · " + name;
    }
}
