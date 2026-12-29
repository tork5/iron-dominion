package dev.tork.dominion;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Creative & JEI catalogue. A drawing opens the normal planner, never bypasses its checks. */
public final class Blueprints {
    public static String path(Kind kind) {return "plan_"+kind.name().toLowerCase(Locale.ROOT);}
    static Map<Kind,Item> register(){
        var available=new EnumMap<Kind,Item>(Kind.class);
        for(Kind kind:Kind.values()){
            if(kind.enemy())continue;
            var key=ResourceKey.create(Registries.ITEM,Dominion.id(path(kind)));
            var item=Registry.register(BuiltInRegistries.ITEM,key,new Item(new Item.Properties().setId(key).stacksTo(1)) {
                @Override public InteractionResult use(Level world, Player player,InteractionHand hand){
                    if(player instanceof ServerPlayer server){
                        var c=DominionData.get(server.level().getServer()).member(server.getUUID());
                        if(c!=null && c.traditional && kind.modern()){
                            server.sendOverlayMessage(Component.literal("Современные здания отключены правилами мира"));
                        }else if(c==null && kind!=Kind.HALL){
                            server.sendOverlayMessage(Component.literal("Сначала выбери место для ратуши"));
                        }else Control.view(server,"","plan:"+kind.name());
                    }
                    return InteractionResult.SUCCESS;
                }
            });
            available.put(kind,item);
        }
        return java.util.Collections.unmodifiableMap(available);
    }
}