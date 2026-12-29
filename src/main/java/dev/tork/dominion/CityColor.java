package dev.tork.dominion;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Stable save ids: the first four positions retain their meaning in pre-0.5 saves. */
public enum CityColor {
    CYAN(DyeColor.CYAN,"Бирюзовый",0x50D7D1),
    BLUE(DyeColor.BLUE,"Синий",0x82A2FF),
    ORANGE(DyeColor.ORANGE,"Оранжевый",0xFFAA56),
    PURPLE(DyeColor.PURPLE,"Фиолетовый",0xCF95FC),
    WHITE(DyeColor.WHITE,"Белый",0xF5F7F9),
    LIGHT_GRAY(DyeColor.LIGHT_GRAY,"Светло-серый",0xC6C9C1),
    GRAY(DyeColor.GRAY,"Серый",0xA7B0B5),
    BLACK(DyeColor.BLACK,"Чёрный",0x9E9DAA),
    BROWN(DyeColor.BROWN,"Коричневый",0xCD9965),
    RED(DyeColor.RED,"Красный",0xFF7667),
    YELLOW(DyeColor.YELLOW,"Жёлтый",0xFFE05C),
    LIME(DyeColor.LIME,"Лаймовый",0xBAF169),
    GREEN(DyeColor.GREEN,"Зелёный",0x8DCF77),
    LIGHT_BLUE(DyeColor.LIGHT_BLUE,"Голубой",0x74D1FC),
    MAGENTA(DyeColor.MAGENTA,"Пурпурный",0xED85E2),
    PINK(DyeColor.PINK,"Розовый",0xFDAFC9);

    public final DyeColor dye;
    public final String title;
    public final int ink;
    CityColor(DyeColor dye,String label,int ink){this.dye=dye;title=label;this.ink=ink|0xFF000000;}
    public Block wool(){return Blocks.WOOL.pick(dye);}
    public static CityColor at(int index){return values()[index&15];}
    public static int encode(int turn,int color,int tempo){
        return (turn&3) | ((color&3)<<2) | ((tempo&3)<<4) | ((color&12)<<4);
    }
    public static int decode(int flags){return (flags>>2 & 3) | (flags>>4 & 12);}
}
