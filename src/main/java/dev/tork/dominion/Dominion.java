package dev.tork.dominion;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public final class Dominion implements ModInitializer {
    public static final String MODID = "iron_dominion";

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }

    private static SoundEvent sound(String path) {
        var key = id(path);
        return Registry.register(
                BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(key));
    }

    private static SoundEvent closeSound(String path) {
        var key = id(path);
        return Registry.register(
                BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createFixedRangeEvent(key, 8f));
    }

    public static final SoundEvent HELLO = closeSound("hello"),
            THANKS = closeSound("thanks"),
            FEAR = closeSound("fear");
    public static final SoundEvent ENGINE = sound("engine"),
            ROTOR = sound("rotor"),
            IMPACT = sound("impact"),
            SHOT = sound("iskra");
    public static final net.minecraft.world.level.block.Block SITE_FENCE = SiteFence.register();
    public static final net.minecraft.world.level.block.Block SITE_GATE = SiteFence.registerGate();
    public static final SiteBoard SITE_BOARD = SiteBoard.register();
    public static final ProvisionCrate PROVISIONS = ProvisionCrate.register();
    public static final SupplyShelf SHELF = SupplyShelf.register();
    public static final Item SHELF_ITEM = fenceItem("supply_shelf", SHELF);
    private static final ResourceKey<Item> ISKRA_KEY =
            ResourceKey.create(Registries.ITEM, id("iskra"));
    public static final Iskra ISKRA =
            Registry.register(
                    BuiltInRegistries.ITEM,
                    ISKRA_KEY,
                    new Iskra(
                            new Item.Properties()
                                    .setId(ISKRA_KEY)
                                    .durability(320)
                                    .rarity(Rarity.RARE)));

    private static Item commodity(String name) {
        var key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(
                BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)));
    }

    private static final ResourceKey<Item> SCOOP_KEY =
            ResourceKey.create(Registries.ITEM, id("feed_scoop"));
    public static final Item SCOOP =
            Registry.register(
                    BuiltInRegistries.ITEM,
                    SCOOP_KEY,
                    new Item(new Item.Properties().setId(SCOOP_KEY).durability(180)));
    public static final Item COIN = commodity("coin"),
            STEEL_INGOT = commodity("steel_ingot"),
            FUEL_CAN = commodity("fuel_can"),
            CARTRIDGE = commodity("cartridge");

    private static Item fenceItem(String name, net.minecraft.world.level.block.Block block) {
        var key = ResourceKey.create(Registries.ITEM, id(name));
        var it =
                Registry.register(
                        BuiltInRegistries.ITEM,
                        key,
                        new net.minecraft.world.item.BlockItem(
                                block,
                                new Item.Properties().setId(key).useBlockDescriptionPrefix()));
        it.registerBlocks(Item.BY_BLOCK, it);
        return it;
    }

    public static final Item BARRIER = fenceItem("site_fence", SITE_FENCE);
    public static final Item GATE = fenceItem("site_gate", SITE_GATE);
    private static final ResourceKey<Item> LEDGER_KEY =
            ResourceKey.create(Registries.ITEM, id("ledger"));
    public static final Item LEDGER =
            Registry.register(
                    BuiltInRegistries.ITEM,
                    LEDGER_KEY,
                    new Item(new Item.Properties().setId(LEDGER_KEY).stacksTo(1)) {
                        @Override
                        public net.minecraft.world.InteractionResult use(
                                net.minecraft.world.level.Level world,
                                net.minecraft.world.entity.player.Player player,
                                net.minecraft.world.InteractionHand hand) {
                            if (player instanceof net.minecraft.server.level.ServerPlayer server)
                                Control.view(server, "", "open");
                            return net.minecraft.world.InteractionResult.SUCCESS;
                        }
                    });
    public static final java.util.List<Item> EQUIPMENT = Armaments.register(),
            UNIFORMS = Wardrobe.register();
    public static final java.util.Map<Kind, Item> DRAWINGS = Blueprints.register();
    // A unit is serialized once in the colony ledger, including when its chunk is unloaded.
    public static final EntityType<Citizen> CITIZEN =
            entity(
                    "citizen",
                    EntityType.Builder.<Citizen>of(Citizen::new, MobCategory.MISC)
                            .sized(.61f, 1.88f)
                            .eyeHeight(1.63f)
                            .noSave());
    public static final EntityType<Machine> TANK =
            entity(
                    "bastion",
                    EntityType.Builder.<Machine>of(Machine::new, MobCategory.MISC)
                            .sized(2.6f, 1.6f)
                            .eyeHeight(1.47f));
    public static final EntityType<Machine> HELICOPTER =
            entity(
                    "swift",
                    EntityType.Builder.<Machine>of(Machine::new, MobCategory.MISC)
                            .sized(2.35f, 2.38f)
                            .eyeHeight(1.4f));

    static <T extends Entity> EntityType<T> entity(String id, EntityType.Builder<T> builder) {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(id));
        return Registry.register(
                BuiltInRegistries.ENTITY_TYPE,
                key,
                builder.noSummon()
                        .noLootTable()
                        .clientTrackingRange(9)
                        .updateInterval(2)
                        .build(key));
    }

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(CITIZEN, Citizen.attributes());
        Registry.register(
                BuiltInRegistries.CREATIVE_MODE_TAB,
                id("colony"),
                net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab.builder()
                        .title(Component.translatable("itemGroup.iron_dominion"))
                        .icon(() -> new net.minecraft.world.item.ItemStack(LEDGER))
                        .displayItems(
                                (ctx, out) -> {
                                    out.accept(LEDGER);
                                    out.accept(SCOOP);
                                    out.accept(net.minecraft.world.item.Items.FISHING_ROD);
                                    out.accept(net.minecraft.world.item.Items.SHEARS);
                                    out.accept(net.minecraft.world.item.Items.BUCKET);
                                    out.accept(COIN);
                                    out.accept(STEEL_INGOT);
                                    out.accept(FUEL_CAN);
                                    out.accept(CARTRIDGE);
                                    out.accept(ISKRA);
                                    out.accept(net.minecraft.world.item.Items.BARREL);
                                    out.accept(net.minecraft.world.item.Items.BREAD);
                                    out.accept(net.minecraft.world.item.Items.WHEAT);
                                    for (var species : Timber.values())
                                        if (species != Timber.CLASSIC)
                                            out.accept(Materials.item(species.seed()));
                                    for (String material :
                                            java.util.List.of(
                                                    "wooden",
                                                    "stone",
                                                    "copper",
                                                    "iron",
                                                    "golden",
                                                    "diamond",
                                                    "netherite"))
                                        for (String type :
                                                java.util.List.of("axe", "pickaxe", "hoe")) {
                                            var item =
                                                    Materials.item(
                                                            "minecraft:" + material + "_" + type);
                                            if (item != net.minecraft.world.item.Items.AIR)
                                                out.accept(item);
                                        }
                                })
                        .build());
        Registry.register(
                BuiltInRegistries.CREATIVE_MODE_TAB,
                id("construction"),
                net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab.builder()
                        .title(Component.translatable("itemGroup.iron_dominion.construction"))
                        .icon(() -> new net.minecraft.world.item.ItemStack(SHELF_ITEM))
                        .displayItems(
                                (ctx, out) -> {
                                    out.accept(SHELF_ITEM);
                                    out.accept(BARRIER);
                                    out.accept(GATE);
                                    DRAWINGS.values().forEach(out::accept);
                                })
                        .build());
        Registry.register(
                BuiltInRegistries.CREATIVE_MODE_TAB,
                id("equipment"),
                net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab.builder()
                        .title(Component.translatable("itemGroup.iron_dominion.equipment"))
                        .icon(() -> new net.minecraft.world.item.ItemStack(Armaments.KITE))
                        .displayItems(
                                (ctx, out) -> {
                                    EQUIPMENT.forEach(out::accept);
                                    UNIFORMS.forEach(out::accept);
                                })
                        .build());
        Wire.register();
        java.util.Objects.requireNonNull(CommandView.TOP);
        java.util.Objects.requireNonNull(CityNetwork.Options.EXPANSION);
        java.util.Objects.requireNonNull(WorldConflict.Options.RIVAL);
        java.util.Objects.requireNonNull(WorldConflict.Options.THREAT);
        java.util.Objects.requireNonNull(WorldConflict.Options.MODERN);
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register(Warehouse::interact);
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register(Construction::assist);
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register(
                (world, player, at, state, entity) -> {
                    if (world instanceof net.minecraft.server.level.ServerLevel sw)
                        PlacedBlocks.remove(sw, at);
                });
        ServerTickEvents.END_SERVER_TICK.register(Simulation::tick);
        ServerPlayNetworking.registerGlobalReceiver(
                Wire.Intent.TYPE, (packet, ctx) -> Control.receive(ctx.player(), packet));
        ServerPlayConnectionEvents.JOIN.register(
                (handler, sender, server) -> {
                    var p = handler.player;
                    var data = DominionData.get(server);
                    var city = data.member(p.getUUID());
                    data.viewers.put(p.getUUID(), server.getTickCount() + 60);
                    if (city != null) CommandView.join(p, city);
                    if (ServerPlayNetworking.canSend(p, Wire.Snapshot.TYPE))
                        p.sendSystemMessage(
                                Component.literal("§6Железная держава  §f·  Планшет лидера  ")
                                        .append(Component.keybind("key.iron_dominion.tablet")));
                });
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> {
                    var d = DominionData.get(server);
                    var id = handler.player.getUUID();
                    Plans.cancel(handler.player, d);
                    d.viewers.remove(id);
                    d.pinned.remove(id);
                    d.lastWorks.remove(id);
                    d.lastCommand.remove(id);
                    d.invitations.remove(id);
                });
    }
}
