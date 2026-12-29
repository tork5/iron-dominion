package dev.tork.dominion;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

final class PersonalTraining {
    private PersonalTraining() {}

    static void apply(ServerPlayer p, java.util.List<Colony> cities) {
        set(
                p.getAttribute(Attributes.MAX_HEALTH),
                "training_health",
                2,
                cities.stream().anyMatch(c -> c.civic.has(p.getUUID(), Civic.Upgrade.HEART)));
        set(
                p.getAttribute(Attributes.ATTACK_DAMAGE),
                "training_damage",
                1,
                cities.stream().anyMatch(c -> c.civic.has(p.getUUID(), Civic.Upgrade.POWER)));
        set(
                p.getAttribute(Attributes.ARMOR),
                "training_armor",
                2,
                cities.stream().anyMatch(c -> c.civic.has(p.getUUID(), Civic.Upgrade.RESILIENCE)));
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    private static void set(AttributeInstance attr, String key, double amount, boolean enabled) {
        if (attr == null) return;
        var id = Dominion.id(key);
        if (enabled && !attr.hasModifier(id))
            attr.addTransientModifier(
                    new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
        if (!enabled) attr.removeModifier(id);
    }
}
