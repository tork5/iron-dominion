package dev.tork.dominion.client;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer.MultiplayerScope;
import net.minecraft.util.HttpUtil;
import java.io.IOException;
import java.util.*;

final class LanCoop extends Desk {
    private final Screen parent;
    private final IntegratedServer host;
    private List<LanAddress> ips=List.of();
    private int selected, selectedWorld, confirmStop;
    private final LanServerDetection.LanServerList nearby=new LanServerDetection.LanServerList();
    private LanServerDetection.LanServerDetector listener;
    private List<LanServer> worlds=List.of();
    private String destination="";
    private boolean failed;

    static void register(){
        ScreenEvents.AFTER_INIT.register((mc,screen,width,height)->{
            boolean host=screen instanceof PauseScreen pause && pause.showsPauseMenu() && mc.hasSingleplayerServer();
            if(!host && !(screen instanceof JoinMultiplayerScreen))return;
            int widthAvailable=Math.min(96,width/2-64);
            if(widthAvailable<36)return;
            var button=Button.builder(Component.literal(widthAvailable>=78?"Кооп · Wi-Fi":"Wi-Fi"),
                b->mc.gui.setScreen(new LanCoop(screen,host?mc.getSingleplayerServer():null)))
                .bounds(6,6,widthAvailable,20).build();
            button.active=mc.allowsMultiplayer() && !mc.isDemo();
            Screens.getWidgets(screen).add(button);
        });
    }

    LanCoop(Screen parent,IntegratedServer host){
        this.parent=parent;this.host=host;
    }
    @Override public boolean isPauseScreen(){return host!=null && !host.isPublished();}
    @Override public void added(){
        super.added();
        if(host!=null)ips=LanAddress.adapters();
        else if(listener==null)try{
            listener=new LanServerDetection.LanServerDetector(nearby);
            listener.start();
        }catch(IOException|RuntimeException ex){failed=true;}
    }
    @Override public void tick(){
        super.tick();
        if(host!=null){
            if(Minecraft.getInstance().getSingleplayerServer()!=host)Minecraft.getInstance().gui.setScreen(null);
            return;
        }
        var entries=nearby.takeDirtyServers();
        if(entries!=null){
            worlds=entries.stream().filter(s->!LanAddress.parse(s.getAddress()).isEmpty()).toList();
            selectedWorld=Math.clamp(selectedWorld,0,Math.max(0,worlds.size()-1));
        }
    }
    @Override public void removed(){
        if(listener!=null){listener.interrupt();listener=null;}
        super.removed();
    }
    @Override public void onClose(){Minecraft.getInstance().gui.setScreen(parent);}
    void publish(){
        var mc=Minecraft.getInstance();
        if(host==null || mc.getSingleplayerServer()!=host || host.isPublished() || !mc.allowsMultiplayer()||mc.isDemo())return;
        try{
            int port=HttpUtil.getAvailablePort();
            if(port<=0 || !host.publishServer(MultiplayerScope.LAN,false,port)){
                toast("Порт занят. Нажми ещё раз для выбора нового порта.",true);return;
            }
            ips=LanAddress.adapters();selected=0;
            toast("Мир открыт для локальной сети. Гостевые команды выключены.",false);
        }catch(RuntimeException e){toast("Не удалось открыть мир. Проверь настройки сети Minecraft.",true);}
    }
    private void stop(){
        if(confirmStop<=ticks){confirmStop=ticks+80;toast("Все гости отключатся. Подтверди закрытие LAN.",true);return;}
        if(host!=null && Minecraft.getInstance().getSingleplayerServer()==host && host.unpublishServer())
            toast("Сетевая игра остановлена.",false);
        confirmStop=0;
    }
    private void copy(){
        if(ips.isEmpty() || host==null || !host.isPublished())return;
        String address=ips.get(selected).address(host.getPort());
        var kb=Minecraft.getInstance().keyboardHandler;
        kb.setClipboard(address);
        boolean ok=address.equals(kb.getClipboard());
        toast(ok?"Адрес скопирован. Отправь другу в личном сообщении.":"Передай другу адрес с экрана.",!ok);
        until=ticks+100;
    }
    private void paste(){
        destination=LanAddress.parse(Minecraft.getInstance().keyboardHandler.getClipboard());
        if(destination.isBlank())toast("Скопируй локальный IPv4 вместе с портом, например 192.168.1.23:51342",true);
        else until=0;
    }
    void join(String address){
        var mc=Minecraft.getInstance();
        if(!(parent instanceof JoinMultiplayerScreen list) || host!=null || mc.level!=null ||
           !mc.allowsMultiplayer() || mc.isDemo() || LanAddress.parse(address).isEmpty())return;
        list.join(new ServerData("Железная держава · LAN",address,ServerData.Type.LAN));
    }
    @Override public boolean keyPressed(KeyEvent key){
        if(host==null && key.isPaste()){paste();return true;}
        if(host!=null && key.isCopy()){copy();return true;}
        return super.keyPressed(key);
    }
    @Override void paint(){
        crest(12,8,MINT);
        txt(40,13,"Кооп по Wi-Fi    /    "+(host==null?"Подключение":"Мой мир"),PAPER,w-156);
        btn(w-90,8,78,"Назад",this::onClose);
        if(host!=null)own();else guest();
        txt(13,h-16,"Одна домашняя сеть  ·  Minecraft 26.4  ·  одинаковые версии сборки",MUTED,w-24);
    }
    private void own(){
        boolean open=host.isPublished();
        tile(12,47,w-24,88);
        txt(24,60,open?"Мир открыт для локальной сети":"Мир пока закрыт",open?MINT:GOLD,w-48);
        txt(24,78,open?"Порт "+host.getPort()+"   ·   "+(host.getGuestCommandAccess()?"Команды гостям разрешены":"Команды гостям выключены"):
            "Войти сможет любой игрок из вашей сети. Используй домашний Wi-Fi.",SOFT,w-48);
        if(!open)gold(24,103,198,"Открыть для друзей",this::publish);
        else button(24,103,198,confirmStop>ticks?"Подтвердить закрытие":"Закрыть доступ",3,this::stop);
        tile(12,145,w-24,88);
        if(ips.isEmpty()){
            txt(24,158,"Активный домашний IPv4 не найден",GOLD,w-48);
            txt(24,176,"Проверь Wi-Fi или передай IPv4 адаптера и порт из игры.",SOFT,w-48);
            btn(24,201,158,"Обновить",()->{ips=LanAddress.adapters();selected=0;});
        }else{
            var link=ips.get(selected);
            txt(24,158,open?link.address(host.getPort()):"Адрес для друга появится после открытия",PAPER,w-48);
            txt(24,176,link.label(),link.rank()>1?GOLD:SOFT,w-48);
            gold(24,201,198,"Скопировать адрес",open?this::copy:null);
            if(ips.size()>1)btn(231,201,w-256,"Сменить сеть   "+(selected+1)+" / "+ips.size(),
                ()->selected=(selected+1)%ips.size());
        }
        txt(16,246,"Друг открывает «Сетевая игра» → «Кооп · Wi-Fi» и выбирает мир.",PAPER,w-32);
        txt(16,262,"Если мир не появился, отправь другу адрес. Порт меняется при перезапуске.",SOFT,w-32);
    }
    private void guest(){
        tile(12,47,w-24,88);
        txt(24,60,failed?"Автопоиск недоступен":worlds.isEmpty()?"Поиск миров в домашней сети…":"Миры рядом   ·   "+worlds.size(),MINT,w-48);
        if(worlds.isEmpty()){
            txt(24,79,"Попроси друга открыть мир через Esc → «Кооп · Wi-Fi».",SOFT,w-48);
            txt(24,101,"Если поиск не сработал, используй адрес ниже.",PAPER,w-48);
        }else{
            var server=worlds.get(selectedWorld);
            String address=server.getAddress();
            txt(24,79,address+"   ·   "+server.getMotd().replaceAll("§.","").replaceAll("\\p{Cntrl}"," "),PAPER,w-48);
            gold(24,103,185,"Войти в мир",()->join(address));
            if(worlds.size()>1)btn(220,103,160,"Другой мир",()->selectedWorld=(selectedWorld+1)%worlds.size());
        }
        tile(12,145,w-24,88);
        txt(24,158,"Подключение по адресу",GOLD,w-48);
        txt(24,177,destination.isBlank()?"Скопируй адрес из сообщения друга вместе с портом.":destination,PAPER,w-48);
        btn(24,201,185,"Вставить    Ctrl+V",this::paste);
        gold(220,201,160,"Подключиться",destination.isBlank()?null:()->join(destination));
        txt(16,246,"При тайм-ауте проверьте, что Wi-Fi домашний и устройства видят друг друга.",PAPER,w-32);
        txt(16,262,"Для ручного ввода нажми «Назад» → «По адресу».",SOFT,w-32);
    }
}
