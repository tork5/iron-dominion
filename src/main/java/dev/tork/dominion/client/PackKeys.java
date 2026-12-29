package dev.tork.dominion.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.network.chat.Component;
import java.io.*;
import java.nio.file.*;
import java.util.*;

final class PackKeys {
    private PackKeys() {}

    static void register(){
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(KeyExchange::tick);
        ScreenEvents.AFTER_INIT.register((mc,screen,width,height)->{
            if(screen instanceof ControlsScreen)
                for(var entry:screen.children()) if(entry instanceof OptionsList list){
                    list.addBig(Button.builder(Component.literal("Iron Dominion · Обмен клавишами"),
                        btn->mc.gui.setScreen(new KeyExchange(screen))).width(310).build());
                    break;
                }
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher,registry)-> {
            var root=LiteralArgumentBuilder.<FabricClientCommandSource>literal("idkeys").executes(ctx->run("menu"));
            for(var key:List.of("copy","paste","undo","preset"))
                root.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal(key).executes(ctx->run(key)));
            dispatcher.register(root);
        });
    }

    private static int run(String action) {
        Minecraft mc=Minecraft.getInstance();
        if(action.equals("menu") || action.equals("paste")){
            // Chat closes after executing a local command. Open on the next client tick.
            KeyExchange.request(action.equals("paste"));
            return 1;
        }
        try {
            String message=action.equals("copy")?copy(mc):apply(mc,action.equals("undo"));
            if(mc.player!=null)mc.player.sendSystemMessage(Component.literal("§6Iron Dominion §f· "+message));
            return 1;
        }catch(IOException|RuntimeException ex){
            if(mc.player!=null)mc.player.sendSystemMessage(Component.literal("Не удалось скопировать управление. Проверь буфер обмена."));
            return 0;
        }
    }

    static Map<String,String> snapshot(Minecraft mc){
        var result=new TreeMap<String,String>();
        for(var mapping:mc.options.keyMappings)result.put(mapping.getName(),mapping.saveString());
        return result;
    }

    static String copy(Minecraft mc) throws IOException {
        var binds=snapshot(mc);
        String code=KeyCode.encode(binds);
        mc.keyboardHandler.setClipboard(code);
        if(!code.equals(mc.keyboardHandler.getClipboard()))throw new IOException("clipboard unavailable");
        return "Скопировано назначений · "+binds.size()+"   Отправь код другу ("+code.length()+" знаков)";
    }

    static Path backup(Minecraft mc){
        return mc.gameDirectory.toPath().resolve("config").resolve("iron-dominion-keys-backup.properties");
    }

    static SortedMap<String,String> preset()throws IOException{return KeyCode.resource("bindings");}

    static Map<String,String> previous(Minecraft mc) throws IOException {
        var props=new Properties();
        try(var in=Files.newInputStream(backup(mc))){props.load(in);}
        var old=new TreeMap<String,String>();
        for(var k:props.stringPropertyNames())old.put(k,props.getProperty(k));
        return old;
    }

    record Change(KeyMapping key, InputConstants.Key before, InputConstants.Key after) {}
    record Preview(List<Change> changes,int missing,int common) {}

    static InputConstants.Key input(String name)throws IOException{
        if(name==null || name.length()>80 || !name.matches("key\\.(keyboard|mouse)\\.[a-z0-9._]+"))
            throw new IOException("invalid key");
        if(name.matches("key\\.(keyboard|mouse)\\.[0-9]{2,}") && Integer.parseInt(name.substring(name.lastIndexOf('.')+1))>511)
            throw new IOException("out of range");
        var key=InputConstants.getKey(name);
        if(!key.getName().equals(name) || key.getValue()<0 ||
            key.getValue()>(key.getType()==InputConstants.Type.MOUSE?32:511))throw new IOException("invalid key");
        return key;
    }

    static Preview preview(Minecraft mc,Map<String,String> desired)throws IOException{
        var changes=new ArrayList<Change>();
        var common=new HashSet<String>();
        for(var key:mc.options.keyMappings){
            String name=key.getName(),target=desired.get(name);
            if(target==null)continue;
            common.add(name);
            if(!target.equals(key.saveString()))changes.add(new Change(key,input(key.saveString()),input(target)));
        }
        return new Preview(List.copyOf(changes),desired.size()-common.size(),common.size());
    }

    private static void saveBackup(Minecraft mc,Preview plan)throws IOException{
        Path path=backup(mc);
        var props=new Properties();
        for(var change:plan.changes())props.setProperty(change.key().getName(),change.before().getName());
        Files.createDirectories(path.getParent());
        var temp=Files.createTempFile(path.getParent(),"iron-dominion-keys-",".tmp");
        try{
            try(var out=Files.newOutputStream(temp)){props.store(out,"Iron Dominion - /idkeys undo");}
            try{Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException fallback){Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);}
        } finally {Files.deleteIfExists(temp);}
    }

    static String commit(Minecraft mc,Preview plan,boolean undo)throws IOException{
        if(plan.common()==0)throw new IOException("no common mappings");
        if(plan.changes().isEmpty())return "Клавиши уже совпадают";
        for(var change:plan.changes())if(!change.key().saveString().equals(change.before().getName()))
            throw new IOException("stale preview");
        if(!undo)saveBackup(mc,plan);
        try{
            KeyMapping.releaseAll();
            for(var change:plan.changes())change.key().setKey(change.after());
            KeyMapping.resetMapping();
            mc.options.save();
            var options=mc.gameDirectory.toPath().resolve("options.txt");
            var saved=new HashSet<>(Files.readAllLines(options));
            for(var change:plan.changes())
                if(!saved.contains("key_"+change.key().getName()+":"+change.after().getName()))
                    throw new IOException("options.txt was not saved");
        }catch(IOException|RuntimeException e){
            for(var change:plan.changes())change.key().setKey(change.before());
            KeyMapping.resetMapping();mc.options.save();throw e;
        }
        return (undo?"Прежние клавиши восстановлены":"Клавиши применены")+" · "+plan.changes().size()+
                (undo?"":"   Откат через /idkeys undo");
    }

    static String apply(Minecraft mc,boolean undo){
        try {
            return commit(mc,preview(mc,undo?previous(mc):preset()),undo);
        }catch(NoSuchFileException e){return "Резервная копия ещё не создана";}
        catch(IOException|RuntimeException e){return "Не удалось записать клавиши. Проверь доступ к options.txt.";}
    }
}
