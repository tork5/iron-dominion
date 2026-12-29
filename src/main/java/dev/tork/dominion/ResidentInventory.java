package dev.tork.dominion;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import java.util.*;

/** One live inventory per resident. Players and work AI transact against the same slots. */
final class ResidentInventory extends SimpleContainer {
    private final Person person;
    private final ServerLevel level;
    private final Set<ContainerUser> viewers=new HashSet<>();
    private boolean loading=true;

    static ResidentInventory of(ServerLevel level,Person person){
        if(person.pack==null || person.pack.level!=level)person.pack=new ResidentInventory(level,person);
        return person.pack;
    }

    private ResidentInventory(ServerLevel world,Person owner){
        super(27);
        person=owner;level=world;
        var ops=level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        if(owner.slots.isEmpty() && !owner.bag.isEmpty()){
            // A save from the early preview may only have counts for unmodified drops.
            for(var e:new LinkedHashMap<>(owner.bag).entrySet()){
                int remaining=e.getValue();
                var item=Materials.item(e.getKey());
                while(remaining>0 && item!=net.minecraft.world.item.Items.AIR){
                    ItemStack stack=new ItemStack(item);
                    int n=Math.min(remaining,stack.getMaxStackSize());stack.setCount(n);
                    Materials.insert(this,stack);
                    if(!stack.isEmpty())Block.popResource(world,owner.pos.pos(),stack);
                    remaining-=n;
                }
            }
        } else {
            for(var e:owner.slots.entrySet()){
                int i=e.getKey();
                if(i<0 || i>=getContainerSize())continue;
                try{
                    var stack=ItemStack.CODEC.parse(ops,JsonParser.parseString(e.getValue())).getOrThrow();
                    super.setItem(i,stack);
                }catch(RuntimeException invalid){
                    // Preserve modded slots when their providing mod is temporarily absent.
                    blocked.add(i);
                }
            }
        }
        loading=false;
        sync();
    }
    private final Set<Integer> blocked=new HashSet<>();
    @Override public boolean canPlaceItem(int slot,ItemStack stack){return !blocked.contains(slot);}
    private void sync(){
        var ops=level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        person.bag.clear();
        for(int i=0;i<getContainerSize();i++) {
            if(blocked.contains(i))continue;
            var stack=getItem(i);
            if(stack.isEmpty()){person.slots.remove(i);continue;}
            person.slots.put(i,ItemStack.CODEC.encodeStart(ops,stack).getOrThrow().toString());
            person.bag.merge(Materials.id(stack.getItem()),stack.getCount(),Integer::sum);
        }
        if(person.bag.isEmpty())person.returning=false;
    }
    @Override public void setChanged(){
        super.setChanged();
        if(!loading){
            sync();
            DominionData.get(level.getServer()).setDirty();
        }
    }
    @Override public void startOpen(ContainerUser user){viewers.add(user);}
    @Override public void stopOpen(ContainerUser user){viewers.remove(user);setChanged();}
    static boolean browsing(Person p){return p.pack!=null && !p.pack.viewers.isEmpty();}
    private static boolean allowed(ServerPlayer player,Colony town,Person p){
        if(p==null || town==null || !town.members.containsKey(player.getUUID())
            || !town.office(player.getUUID()).manage() || p.entity==null || p.deployed || p.convoy>0
            || player.isSpectator() || player.gameMode()==net.minecraft.world.level.GameType.ADVENTURE)return false;
        return player.level().getEntity(p.entity) instanceof Citizen resident && resident.isAlive()
            && resident.city==town && resident.worker==p && town.person(p.id)==p && player.distanceToSqr(resident)<=36;
    }
    @Override public boolean stillValid(Player player){
        return player instanceof ServerPlayer sp && sp.level()==level && person.entity!=null
            && level.getEntity(person.entity) instanceof Citizen resident && allowed(sp,resident.city,person);
    }
    static String open(ServerPlayer player,Colony town,Person p){
        if(!town.office(player.getUUID()).manage())return "Инвентарь доступен главе и управляющему";
        if(!allowed(player,town,p))return "Подойди к жителю на расстояние до 6 блоков";
        var pack=of(player.level(),p);
        if(!pack.blocked.isEmpty())return "В инвентаре есть вещи из отсутствующего мода. Верни его, чтобы открыть рюкзак";
        if(player.openMenu(new SimpleMenuProvider((id,inventory,owner)->ChestMenu.threeRows(id,inventory,pack),
                Component.literal(p.name+" · Вещи"))).isEmpty())return "Не удалось открыть инвентарь";
        return "";
    }
    int room(ItemStack stack){
        if(stack.isEmpty())return 0;
        int n=0;
        for(int i=0;i<getContainerSize();i++){
            if(!canPlaceItem(i,stack))continue;
            var other=getItem(i);
            if(other.isEmpty())n+=getMaxStackSize(stack);
            else if(ItemStack.isSameItemSameComponents(stack,other))n+=getMaxStackSize(stack)-other.getCount();
        }
        return n;
    }
    int plainCount(Item item){
        int n=0;
        for(int i=0;i<getContainerSize();i++)
            if(getItem(i).is(item)&&Materials.plain(getItem(i)))n+=getItem(i).getCount();
        return n;
    }
    boolean use(Item item){
        for(int i=0;i<getContainerSize();i++){
            if(!getItem(i).is(item) || !Materials.plain(getItem(i)))continue;
            return !removeItem(i,1).isEmpty();
        }
        return false;
    }
    static void collect(ServerLevel w,Person p,ItemStack original){
        if(original.isEmpty())return;
        var stack=original.copy();
        Materials.insert(of(w,p),stack);
        if(!stack.isEmpty())Block.popResource(w,p.pos.pos(),stack);
    }
    void unload(Container dest){
        for(int i=0;i<getContainerSize();i++){
            var stack=getItem(i);
            if(stack.isEmpty())continue;
            int n=stack.getCount();
            Materials.insert(dest,stack);
            if(n!=stack.getCount())setChanged();
        }
    }
    void spill(net.minecraft.core.BlockPos at){
        for(int i=0;i<getContainerSize();i++){
            var stack=removeItemNoUpdate(i);
            if(!stack.isEmpty())Block.popResource(level,at,stack);
        }
        setChanged();
    }
}