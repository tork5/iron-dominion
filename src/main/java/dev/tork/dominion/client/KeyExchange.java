package dev.tork.dominion.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import java.io.*;
import java.nio.file.*;

final class KeyExchange extends Desk {
    private static int pending;
    private final Screen parent;
    private int start;
    private PackKeys.Preview plan;
    private String source="";
    private boolean undo;
    KeyExchange(Screen parent){this.parent=parent;}
    static void request(boolean paste){pending=paste?2:1;}
    static void tick(Minecraft mc){
        if(pending==0)return;
        boolean paste=pending==2;pending=0;
        var ui=new KeyExchange(null);
        mc.gui.setScreen(ui);
        if(paste)ui.read("Код друга");
    }
    void read(String type) {
        source=type;start=0;plan=null;
        undo=type.equals("Резервная копия");
        try{
            var mc=Minecraft.getInstance();
            var data=switch(type){
                case "Резервная копия"->PackKeys.previous(mc);
                case "Профиль сборки"->PackKeys.preset();
                default->KeyCode.decode(mc.keyboardHandler.getClipboard());
            };
            plan=PackKeys.preview(mc,data);
            until=0;
            if(plan.common()==0){plan=null;toast("Нет общих клавиш. Проверь версии модов.",true);}
        }catch(IOException|RuntimeException e){
            toast(undo?"Копии ещё нет. Она появится при первом применении.":"Скопируй полностью код IDK1-… и повтори вставку.",true);
        }
    }
    private void copy(){
        try{
            toast(PackKeys.copy(Minecraft.getInstance()),false);until=ticks+110;
        }catch(IOException|RuntimeException e){toast("Не удалось скопировать управление. Проверь буфер обмена.",true);}
    }
    void apply(){
        if(plan==null)return;
        try{
            toast(PackKeys.commit(Minecraft.getInstance(),plan,undo),false);
            until=ticks+110;plan=null;
        }catch(IOException|RuntimeException e){toast("Не удалось сохранить клавиши. Проверь доступ к options.txt.",true);}
    }
    @Override public boolean keyPressed(KeyEvent key){
        if(key.isPaste()){read("Код друга");return true;}
        if(key.isCopy()){copy();return true;}
        return super.keyPressed(key);
    }
    @Override public void onClose(){Minecraft.getInstance().gui.setScreen(parent);}
    @Override void paint(){
        crest(12,8,MINT);
        txt(40,13,"Обмен клавишами",PAPER,w-156);
        btn(w-90,8,78,"Назад",this::onClose);
        int part=(w-31)/2;
        tile(11,45,part,77);tile(20+part,45,part,77);
        txt(21,54,"Моё управление",GOLD,part-18);
        txt(21,72,"Скопируй код и отправь его другу.",SOFT,part-18);
        gold(21,93,part-20,"Скопировать   Ctrl+C",this::copy);
        txt(30+part,54,"Управление друга",MINT,part-18);
        txt(30+part,72,"Скопируй весь код из сообщения.",SOFT,part-18);
        on(30+part,93,part-20,"Вставить   Ctrl+V",true,()->read("Код друга"));
        if(plan==null){
            tile(11,133,w-22,end-169);
            txt(23,146,"Что переносится",PAPER,w-46);
            txt(23,165,"Клавиатура и кнопки мыши во всех общих модах и в Minecraft.",SOFT,w-46);
            txt(23,181,"Графика, звук, язык и чувствительность мыши сохранятся.",SOFT,w-46);
            txt(23,205,"До применения ты увидишь список изменений.",MINT,w-46);
            btn(11,end-24,part,"Профиль сборки",()->read("Профиль сборки"));
            btn(20+part,end-24,part,"Вернуть прежние",Files.isRegularFile(PackKeys.backup(Minecraft.getInstance()))?()->read("Резервная копия"):null);
        }else{
            int n=plan.changes().size();
            int rows=Math.max(1,(end-192)/17);
            txt(13,135,source+"   ·   Изменений "+n+"   ·   Совпадений по действиям "+plan.common()+
                (plan.missing()>0?"   ·   Пропущено "+plan.missing():""),PAPER,w-25);
            int off=w*55/100, dest=w*77/100;
            txt(17,154,"Действие",MUTED,off-24);
            txt(off,154,"Сейчас",MUTED,dest-off-7);
            txt(dest,154,"Будет",MINT,w-dest-14);
            start=Math.clamp(start,0,Math.max(0,n-rows));
            if(n==0)txt(17,178,"Все доступные клавиши уже совпадают.",MINT,w-33);
            if(n>rows)scroller=step->start+=step;
            for(int i=start;i<Math.min(n,start+rows);i++){
                var ch=plan.changes().get(i);
                int y=168+(i-start)*17;
                box(11,y,w-22,16,i%2==0?ROW:PANEL);
                txt(17,y+4,Component.translatable(ch.key().getName()).getString(),SOFT,off-24);
                txt(off,y+4,ch.before().getDisplayName().getString(),PAPER,dest-off-7);
                txt(dest,y+4,ch.after().getDisplayName().getString(),MINT,w-dest-14);
            }
            if(n>rows){
                btn(11,end-22,25,"‹",start>0?()->start=Math.max(0,start-rows):null);
                mid(37,end-16,77,(start+1)+"–"+Math.min(n,start+rows)+" / "+n,SOFT);
                btn(116,end-22,25,"›",start+rows<n?()->start+=rows:null);
            }
            btn(w-285,end-22,116,"Отмена",()->plan=null);
            gold(w-161,end-22,150,undo?"Восстановить":"Применить",n>0?this::apply:null);
        }
        txt(13,h-16,"Меняются только клавиши. Для отката доступен последний набор замен.",MUTED,w-26);
    }
}
