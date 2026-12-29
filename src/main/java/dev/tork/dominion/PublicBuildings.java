package dev.tork.dominion;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.*;

import java.util.*;

/** Workshops, administration, education and services. Every service has a stable delivery point. */
final class PublicBuildings extends PlanBuilder {
    PublicBuildings(Architecture.Design d) {
        super(d);
    }

    @Override
    void draw() {
        if (!design.original()
                && tier == 1
                && (kind == Kind.LAB || kind == Kind.STAFF || kind == Kind.LIBRARY)) {
            firstStudy();
            if(tailored) street(2,4);
            return;
        }
        int a = kind.r - 1;
        int floors = tier >= (kind == Kind.LIBRARY || kind == Kind.STORE ? 3 : 4) ? 2 : 1;
        int height = 4 * floors;
        shell(a, a, floors, 0, false);
        roof(a, a, height);
        frontage(a, a, height, 0, false);
        if (tier >= 2 && !tailored) fittings(a, height);
        if (floors > 1) loft(a);
        switch (kind) {
            case WORKSHOP, BUILDER -> construction(height);
            case SCHOOL -> school(height);
            case LIBRARY -> stacks(height);
            case CLINIC -> infirmary(height);
            case STORE -> granary(height);
            case CANTEEN -> kitchen(height);
            case BARRACKS -> billets(height);
            case LAB -> observatory(height);
            case STAFF -> headquarters(height);
            default -> throw new IllegalArgumentException(kind.name());
        }
        if(tailored)street(a,height);
    }

    /**
     * Give each workplace a recognisable street face at level I. Keep all props off the delivery
     * route and well away from the containers which are carried over when an order is upgraded.
     */
    private void street(int a,int h) {
        int front=a+1;
        if(tier==5 && (kind==Kind.LIBRARY || kind==Kind.SCHOOL || kind==Kind.LAB)) {
            // Light through a ribbon of clear panes above the covered reading benches.
            int side=kind==Kind.LAB?-1:1;
            int x=side*front;
            for(int z=-a;z<=a;z++) {
                if (Math.abs(z)==a) {
                    pillar(x,4,6,z,beam);
                    if(!has(x,7,z)) at(x,7,z,stone);
                } else {
                    if(z==0 && kind==Kind.LAB)continue;
                    at(x,4,z,stone);
                    at(x,5,z,flat()?cap:SPRUCE_TRAPDOOR);
                    if(!has(x,7,z))top(x,7,z,flat()?cap:SPRUCE_SLAB);
                    if(Math.abs(z)==a-1) {
                        at(x,5,z,beam);
                        light(x,6,z);
                    }
                }
            }
        }
        switch(kind){
            case BUILDER -> {
                // A short workbench and an end-grain sample on the left of the lumber rack.
                for(int z=-1;z<=1;z++){
                    at(-3,0,z,stone);
                    if(z==0) table(-3,1,z);
                    else face(-3,1,z,SPRUCE_STAIRS,z<0?NORTH:SOUTH);
                }
                log(-2,3,front,beam,Direction.Axis.Z);
                if (tier>=2) {
                    at(-3,1,-1,CRAFTING_TABLE);
                    for(int z=-2;z<=2;z++){
                        if(!has(-3,3,z)) top(-3,3,z,SPRUCE_SLAB);
                        if(Math.abs(z)==2){
                            at(-3,0,z,beam);
                            pillar(-3,1,2,z,SPRUCE_FENCE);
                        }
                    }
                }
                if(tier>=3){
                    at(-2,0,front,beam);
                    at(-2,1,front,beam);
                    light(-2,2,front);
                }
            }
            case WORKSHOP -> {
                // The stone end of this shop has a hearth. Leave the tool side in timber.
                if(tier==1)flue(-2,-2,0,Roof.peak(this,2,2,h,-2,-2)+1);
                for(int z=-1;z<=1;z++){
                    at(-3,0,z,stone);
                    if(z==0)face(-3,1,z,FURNACE,WEST);
                    else at(-3,1,z,z==1 && tier>=2?STONECUTTER:stone);
                }
                if(tier>=2) {
                    log(-2,0,front,beam,Direction.Axis.Y);
                    for(int z=-2;z<=2;z++){
                        if(Math.abs(z)==2)pillar(-3,0,2,z,stone);
                        if(!has(-3,3,z))top(-3,3,z,cap);
                    }
                }
            }
            case STORE -> {
                // A shuttered loading bay and a covered side stack distinguish it from a house.
                for(int s:BOTH){
                    at(s,1,a,beam);
                    at(s,2,a,SPRUCE_TRAPDOOR.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH).setValue(OPEN,true));
                }
                for(int z=-2;z<=2;z++){
                    if(!has(-3,3,z)) top(-3,3,z,flat()?cap:SPRUCE_SLAB);
                    if(Math.abs(z)==2)pillar(-3,1,2,z,beam);
                    else if(z==0 || tier>=3)at(-3,1,z,tier>=2?HAY_BLOCK:SPRUCE_PLANKS);
                }
                if(tier>=3) for(int s:BOTH)at(s,6,2,s<0?beam:lintel);
            }
            case SCHOOL -> {
                // Reading tables and a projecting pair of books under the covered recess.
                for(int s:BOTH){
                    int x=s*3;
                    at(x,0,front,stone);
                    at(x,1,front,tier>=3?BOOKSHELF:CHISELED_BOOKSHELF);
                    light(x,2,front);
                }
                if(tier<=2){
                    for(int x=-1;x<=1;x++){
                        at(x,0,-4,stone);
                        if(x==0)table(x,1,-4);
                        else stool(x,1,-4,x<0?WEST:EAST);
                    }
                } else {
                    int apex=Roof.peak(this,3,3,h,0,0)+4;
                    for(int s:BOTH){
                        face(s,apex,1,stoneStep,s<0?EAST:WEST);
                        corbel(s,apex-1,1,SPRUCE_STAIRS,NORTH);
                    }
                    at(0,apex,1,cap);
                }
            }
            case LIBRARY -> {
                // Bookcases framed like the ends of the old hall. No rare shelves in the starter.
                for(int s:BOTH){
                    int x=s*a;
                    at(x,0,front,beam);
                    at(x,1,front,tier>=3?BOOKSHELF:CHISELED_BOOKSHELF);
                    if(tier>=2){
                        at(x,2,front,tier>=3?BOOKSHELF:CHISELED_BOOKSHELF);
                        if(!has(x,3,front))top(x,3,front,SPRUCE_SLAB);
                        if(a>2){
                            at(2*s,1,front,beam);
                            light(2*s,2,front);
                        }
                    }
                }
            }
            case CLINIC -> {
                // Bring the sign in front of the roof trim. A low tiled hood covers the entrance.
                for(int x=-1;x<=1;x++){
                    for(int dy=0;dy<3;dy++){
                        boolean cross=x==0 || dy==1;
                        at(x,h+dy,front,cross?DYED_TERRACOTTA.red():tier>=3?CALCITE:SMOOTH_SANDSTONE);
                        at(x,h+dy,a,wall);
                    }
                    if(x==0)at(x,h+3,front,cap);
                    else face(x,h+3,front,stoneStep,x<0?EAST:WEST);
                }
                if(tier>=2)for(int s:BOTH){
                    at(3*s,0,1,stone);
                    at(3*s,1,1,SPRUCE_SLAB);
                    if(tier>=3){
                        at(3*s,1,1,beam);
                        at(3*s,2,1,s<0?POTTED_DANDELION:POTTED_AZURE_BLUET);
                    }
                }
            }
            case CANTEEN -> {
                // The counter and serving queue are still indoors. The awning only marks the door.
                for(int s:BOTH) {
                    at(3*s,0,front,stone);
                    at(3*s,1,front,COMPOSTER);
                    bush(3*s,2,front,tier>=3);
                }
                if(tier>=2){
                    for(int x=-2;x<=2;x++) {
                        if(Math.abs(x)==2)log(x,3,front,beam,Direction.Axis.Z);
                        else at(x,3,front,x==0?cloth:WOOL.white());
                    }
                    at(-2,1,front,beam);
                    light(-2,2,front);
                }
            }
            case BARRACKS -> {
                for(int s:BOTH){
                    int x=3*s;
                    pillar(x,0,2,front,stone);
                    if(!has(x,3,front))at(x,3,front,cap);
                    at(x,1,front,feature());
                    if(tier>=3){
                        // Shield motif cut into the projecting corner, no roof flags.
                        at(x,2,front,cloth);
                        at(2*s,1,front,beam);
                        light(2*s,2,front);
                    }
                    if(tier>=4){
                        at(x,4,front,feature());
                        at(x,5,front,stone);
                    }
                }
            }
            case STAFF -> {
                for(int s:BOTH){
                    log(s,3,a,beam,Direction.Axis.Z);
                    if(tier>=2) {
                        pillar(s*3,0,2,front,stone);
                        face(s*3,3,front,stoneStep,NORTH);
                        at(s*2,1,front,beam);
                        light(s*2,2,front);
                    }
                }
                if(tier>=3)at(0,3,front,feature());
            }
            case LAB -> {
                if(tier>=2){
                    // Stone pedestals isolate the optical instruments from the roof and the doorway.
                    for(int s:BOTH) {
                        at(3*s,0,front,beam);
                        at(3*s,1,front,stone);
                        at(3*s,2,front,tier>2?STAINED_GLASS.lightBlue():GLASS);
                        if(!has(3*s,3,front))at(3*s,3,front,cap);
                    }
                    at(0,3,a,tier>=4?SEA_LANTERN:GLASS);
                }
            }
            default -> throw new IllegalStateException(kind.name());
        }
    }

    private void fittings(int a, int h) {
        int z = a + 1;
        if (tier >= 2) {
            for (int s : BOTH) {
                at(a * s, 0, z, stone);
                pillar(a * s, 1, 2, z, beam);
                at(a * s, 3, z, lintel);
                if (a == 2 || has((a - 1) * s, 2, z)) at((a - 1) * s, 3, z, lintel);
                else corbel((a - 1) * s, 3, z, stoneStep, s > 0 ? EAST : WEST);
                if (a > 2 && tier >= 3) {
                    at((a - 1) * s, 0, z, stone);
                    at((a - 1) * s, 1, z, SPRUCE_FENCE);
                }
            }
        }
        // Side bays carry the upper floor at IV. At V a lit rail follows the service entrance.
        if (tier == 3 || tier >= 4 && a == 2) arcade(a, a, -1, 3, true);
        if (tier >= 4) {
            for (int s : BOTH) {
                int x = s * (a + 1);
                for (int zz = -a; zz <= a; zz++) {
                    if (Math.abs(zz) == a) {
                        pillar(x, 0, 4, zz, stone);
                        at(x, 4, zz, feature());
                    } else if (tier == 5 || s > 0) top(x, 4, zz, cap);
                }
                if (tier == 5) {
                    for (int i = -a; i <= a; i++) {
                        if (Math.abs(i) != a) at(x, 5, i, SPRUCE_FENCE);
                        else {
                            pillar(x, 5, 7, i, beam);
                            at(x, 8, i, feature());
                        }
                    }
                    at(s * a, h - 1, a, cloth);
                }
            }
        }
    }

    private void loft(int a) {
        int x = a == 2 || kind == Kind.BARRACKS ? 0 : kind == Kind.CANTEEN ? -1 : a - 1;
        ladder(x, 1 - a, 4, SOUTH);
        for (int s : BOTH) {
            if (a > 2) {
                for (int z = 0; z < a; z++) {
                    int side = s * (a - 1);
                    at(side, 5, z, s < 0 ? BOOKSHELF : SPRUCE_PLANKS);
                }
                if (tier >= 4) at(s * (a - 1), 6, 1, BOOKSHELF);
                light(s * (a - 1), 6, 0);
            } else {
                at(s, 5, 1, s < 0 ? BOOKSHELF : SPRUCE_PLANKS);
                light(s, 6, 1);
            }
        }
        if (a > 2) {
            table(0, 5, 1);
            stool(-1, 5, 1, WEST);
        }
    }

    private void construction(int h) {
        boolean hut = kind == Kind.BUILDER;
        depot(1, 1);
        at(-1, 1, -1, CRAFTING_TABLE);
        light(-1, 2, -1);
        if (hut) {
            at(1, 1, -1, SupplyShelf.design(WEST, tier == 1 ? ChestType.SINGLE : ChestType.RIGHT));
            if (tier >= 2) at(1, 1, 0, SupplyShelf.design(WEST, ChestType.LEFT));
        } else {
            at(1, 1, -1, tier == 1 ? CRAFTING_TABLE : STONECUTTER);
            at(-1, 1, 1, SMITHING_TABLE);
            if (tier >= 2) face(1, 1, 0, GRINDSTONE, WEST);
        }
        // Working face of the rack always opens into the aisle. Lumber is stacked on runners.
        for (int z = -2; z <= 1; z++) {
            at(3, 0, z, stone);
            log(3, 1, z, SPRUCE_LOG, Direction.Axis.X);
            if (z < 1 && tier >= 2) log(3, 2, z, STRIPPED_SPRUCE_LOG, Direction.Axis.X);
            if (tier >= 3) top(3, 3, z, SPRUCE_SLAB);
        }
        if (tier >= 2) {
            if (hut) at(-1, 1, 1, STONECUTTER);
            if (!hut) flue(-2, -2, 0, Roof.peak(this, 2, 2, h, -2, -2) + 1);
            for (int z = -1; z <= 1; z++) {
                at(-3, 0, z, stone);
                if (tier == 2) at(-3, 1, z, z == 0 ? CRAFTING_TABLE : SPRUCE_PLANKS);
            }
        }
        if (tier >= 3) {
            at(-1, 1, 0, BOOKSHELF);
            sideHoist(2, h, hut ? SPRUCE_LOG : POLISHED_ANDESITE);
        }
        if (tier == 5) clerestory(2, h);
    }

    private void sideHoist(int a, int h, Block load) {
        int end = Roof.peak(this, a, a, h, a, 0) + (tailored ? 4 : 3);
        pillar(a, 1, end, 0, beam);
        for (int z = 0; z <= a + 1; z++) log(a, end, z, beam, Direction.Axis.Z);
        pillar(a, end - 2, end - 1, a + 1, IRON_CHAIN);
        at(a, end - 3, a + 1, load);
        if(tailored){
            // Return the crane brace to its own upright. A short gap shows the suspended load.
            at(a,0,0,beam);
            corbel(a,end-1,1,SPRUCE_STAIRS,NORTH);
            if(tier>=4)at(a,end-1,0,feature());
            if(!has(a,end-4,a+1)) {
                log(a,end-3,a+1,load,Direction.Axis.Z);
            }
        }
        at(a, end + 1, 0, cap);
        if (tier >= 4) for (int z = -2; z <= -1; z++) at(a, end, z, stone);
        if (tier == 5) light(a, end + 1, -2);
    }

    private void school(int h) {
        depot(-2, 2);
        // Keep the centre line from the door to the lectern open.
        for (int s : BOTH) {
            for (int z : new int[] {0, 2}) {
                table(s, 1, z - 1);
                stool(s, 1, z, SOUTH);
            }
            at(s * 2, 1, -2, BOOKSHELF);
            if (tier >= 2 && s < 0) at(-2, 2, -2, BOOKSHELF);
        }
        face(0, 1, -2, LECTERN, SOUTH);
        at(-2, 1, 0, SPRUCE_PLANKS);
        light(-2, 2, 0);
        if (tier >= 2) {
            box(-1, 2, -3, 1, 2, -3, DYED_TERRACOTTA.green());
            arcade(3, 3, 1, 3, false);
        }
        if (tier >= 3) {
            for (int x = -2; x <= 2; x++) at(x, 3, 3, x == 0 ? cloth : beam);
            int peak = Roof.peak(this, 3, 3, h, 0, 0);
            for (int x = -1; x <= 1; x++) {
                pillar(x, h, peak + 1, 0, lintel);
                if (x != 0) {
                    pillar(x, peak + 2, peak + 3, 0, beam);
                    face(x, peak + 4, 0, stoneStep, x > 0 ? WEST : EAST);
                }
            }
            at(0, peak + 4, 0, stone);
            hanging(0, peak + 3, 0);
            at(0, peak + 5, 0, cap);
        }
        if (tier == 5) for (int z = 0; z < 3; z++) at(-2, 6, z, BOOKSHELF);
    }

    private void stacks(int h) {
        depot(-2, 2);
        for (int x = -2; x <= 2; x++)
            if (tier < 3 || x != 2) {
                at(x, 1, -2, BOOKSHELF);
                if (tier >= 2) at(x, 2, -2, BOOKSHELF);
            }
        for (int s : BOTH) {
            for (int z = -1; z <= 1; z++) {
                if (z == 0) face(s * 2, 1, 0, LECTERN, s < 0 ? EAST : WEST);
                else pillar(s * 2, 1, tier >= 3 ? 3 : 1, z, BOOKSHELF);
            }
        }
        if (tier >= 3) {
            for (int x = -2; x <= 1; x++) for (int y = 5; y <= 7; y++) at(x, y, -2, BOOKSHELF);
            face(0, 5, -1, LECTERN, SOUTH);
        }
        if (tier >= 4) clerestory(3, h);
        if (tier == 5) {
            for (int x = -1; x <= 1; x++) {
                at(x, 5, -4, SPRUCE_FENCE);
                at(x, 4, -4, SPRUCE_PLANKS);
            }
            at(0, 6, -4, LANTERN);
        }
        at(2, 1, 2, SPRUCE_PLANKS);
        light(2, 2, 2);
    }

    private void infirmary(int h) {
        depot(-1, 1);
        for (int s : BOTH) bed(s, 1, 0, NORTH, BED.white());
        at(1, 1, 1, SPRUCE_PLANKS);
        light(1, 2, 1);
        if (tier >= 2) {
            at(-3, 0, 0, stone);
            at(-3, 1, 0, CAULDRON);
            at(3, 0, 0, stone);
            at(3, 1, 0, COMPOSTER);
            bush(3, 2, 0, true);
        }
        if (tier >= 4) for (int s : BOTH) bed(s, 5, 0, NORTH, BED.white());
        // A red enamel cross on the masonry, flush with the facade.
        for (int x = -1; x <= 1; x++)
            for (int v = 0; v <= 2; v++) {
                int y = h + v;
                at(x, y, 2, Math.abs(x) == 1 && v != 1 ? SMOOTH_SANDSTONE : DYED_TERRACOTTA.red());
            }
        for (int x = -1; x <= 1; x++) at(x, h + 3, 2, cap);
        if (tier >= 3) {
            for (int x = -1; x <= 1; x++) {
                at(x, 3, -3, SPRUCE_PLANKS);
                if (x != 0) pillar(x, 0, 2, -3, stone);
            }
            hanging(0, 2, -3);
        }
        if (tier == 5) clerestory(2, h);
    }

    private void granary(int h) {
        depot(-1, 1);
        depot(1, 1);
        for (int s : BOTH) {
            for (int y = 1; y <= (tier >= 2 ? 2 : 1); y++) at(s, y, -1, HAY_BLOCK);
            for (int z = -2; z <= 2; z++) {
                at(s * 3, 0, z, stone);
                if (z != 0 && (tier != 3 || s == 1)) log(s * 3, 1, z, SPRUCE_LOG, Direction.Axis.Z);
            }
        }
        light(1, tier >= 2 ? 3 : 2, -1);
        if (tier >= 2) sideHoist(2, h, HAY_BLOCK);
        if (tier >= 3) {
            for (int s : BOTH) {
                at(s, 5, -1, HAY_BLOCK);
                if (tier >= 4) at(s, 6, -1, HAY_BLOCK);
            }
        }
        if (tier == 5) clerestory(2, h);
    }

    private void kitchen(int h) {
        depot(-2, 2);
        // Dining.work routes the cook along the east aisle behind this exact counter.
        table(0, 1, -1);
        for (int s : BOTH) {
            for (int z = -1; z <= 1; z++) table(2 * s, 1, z);
            at(2 * s, 2, 0, FLOWER_POT);
            at(2 * s, 1, -2, s < 0 ? SMOKER : CRAFTING_TABLE);
            light(2 * s, 2, -2);
        }
        if (tier >= 2) {
            face(0, 2, -3, FURNACE, SOUTH);
            for (int z = -2; z <= 1; z++) {
                at(4, 0, z, stone);
                if (z == -2) at(4, 1, z, CAULDRON);
                else at(4, 1, z, SPRUCE_PLANKS);
            }
        }
        if (tier >= 3) {
            for (int z = -2; z <= 1; z++) top(4, 3, z, SPRUCE_SLAB);
            at(4, 2, 1, SPRUCE_FENCE);
            at(4, 2, -2, SPRUCE_FENCE);
        }
        if (tier >= 4) {
            for (int s : BOTH) at(s, 5, -1, HAY_BLOCK);
        }
        if (tier == 5) clerestory(3, h);
        flue(-2, -3, 1, Roof.peak(this, 3, 3, h, -2, -3) + 1);
    }

    private void billets(int h) {
        depot(-2, 2);
        for (int s : BOTH) {
            bed(s * 2, 1, -1, NORTH, bedding());
            if (tier >= 2) bed(s * 2, 1, 1, NORTH, bedding());
            if (tier >= 4) bed(s * 2, 5, -1, NORTH, bedding());
            at(s * 4, 0, -1, stone);
            at(s * 4, 1, -1, HAY_BLOCK);
            at(s * 4, 2, -1, TARGET);
            if (tier >= 2) {
                pillar(s * 4, 0, 2, 2, beam);
                light(s * 4, 3, 2);
            }
        }
        at(2, 1, 2, CRAFTING_TABLE);
        light(2, 2, 2);
        if (tier >= 3) {
            at(-1, 1, -2, SMITHING_TABLE);
            at(1, 1, -2, ANVIL);
        }
        if (tier == 5) clerestory(3, h);
    }

    private void headquarters(int h) {
        depot(-2, 2);
        for (int s : BOTH) {
            face(2 * s, 1, -1, LECTERN, s < 0 ? EAST : WEST);
            pillar(s * 2, 1, tier >= 3 ? 2 : 1, 1, BOOKSHELF);
            if (tier >= 2) {
                for (int y = 1; y <= 2; y++) at(4 * s, y, -2, stone);
                at(s * 4, 0, -2, stone);
                light(4 * s, 3, -2);
            }
            if (tier >= 3) {
                at(s, 1, -1, CARTOGRAPHY_TABLE);
                at(s, 2, -1, FLOWER_POT);
            }
        }
        at(0, 1, -1, CARTOGRAPHY_TABLE);
        at(2, 1, 2, SPRUCE_PLANKS);
        light(2, 2, 2);
        if (tier >= 4)
            for (int x = -2; x <= 1; x++) {
                at(x, 5, -2, CARTOGRAPHY_TABLE);
                at(x, 6, -2, BOOKSHELF);
            }
        if (tier >= 3) {
            int y = Roof.peak(this, 3, 3, h, 0, 0) + 1;
            pillar(0, h, y, 0, beam);
            for (int s : BOTH) {
                pillar(s, h, y, 0, stone);
                at(s, y + 1, 0, cloth);
                if (tier >= 4) at(s, y + 2, 0, cap);
            }
            pillar(0, y + 1, y + 2, 0, beam);
            light(0, y + 3, 0);
        }
        if (tier == 5) arcade(3, 3, -1, 3, true);
    }

    /** First offices are single-room workshops. Their exterior footprint still reserves level V. */
    private void firstStudy() {
        shell(2, 2, 1, 0, false);
        roof(2, 2, 4);
        frontage(2, 2, 4, 0, false);
        depot(-1, 1);
        at(1, 1, 1, CRAFTING_TABLE);
        at(1, 2, 1, TORCH);
        table(0, 1, -1);
        switch (kind) {
            case LAB -> {
                for (int s : BOTH) {
                    at(s, 1, -1, s > 0 ? FURNACE : stone);
                    at(s * 3, 0, -1, stone);
                    at(s * 3, 1, -1, beam);
                    at(s * 3, 2, -1, GLASS);
                    at(s * 3, 3, -1, cap);
                }
                // Skylight occupies the actual ridge. No solid drum inside the roof.
                for (int z = -1; z <= 1; z++) {
                    int y = Roof.peak(this, 2, 2, 4, 0, z);
                    at(0, y, z, GLASS);
                    if (z == 0) at(0, y + 1, z, cap);
                }
            }
            case LIBRARY -> {
                at(-1, 1, -1, CHISELED_BOOKSHELF);
                at(1, 1, -1, CHISELED_BOOKSHELF);
                at(-1, 2, -1, TORCH);
                for (int s : BOTH) {
                    at(s * 3, 0, 0, stone);
                    stool(s * 3, 1, 0, s < 0 ? EAST : WEST);
                }
            }
            case STAFF -> {
                at(-1, 1, -1, CARTOGRAPHY_TABLE);
                at(1, 1, -1, CHISELED_BOOKSHELF);
                for (int s : BOTH) {
                    at(s * 3, 0, 1, stone);
                    pillar(s * 3, 1, 2, 1, beam);
                    corbel(s * 3, 3, 1, stoneStep, s < 0 ? EAST : WEST);
                }
            }
            default -> throw new AssertionError(kind);
        }
    }

    private void observatory(int h) {
        depot(-2, 2);
        at(2, 1, 2, CRAFTING_TABLE);
        light(2, 2, 2);
        for (int x = -2; x <= 1; x++) at(x, 1, -2, x == 0 ? CARTOGRAPHY_TABLE : BOOKSHELF);
        for (int s : BOTH) {
            at(2 * s, 1, 0, s > 0 ? CAULDRON : SMOOTH_STONE);
            if (tier >= 2) {
                at(s * 4, 0, 0, stone);
                pillar(4 * s, 1, 2, 0, POLISHED_ANDESITE);
                at(s * 4, 3, 0, COPPER);
                light(4 * s, 4, 0);
            }
            if (tier >= 3) at(s * 3, 1, 3, QUARTZ_PILLAR);
        }
        if (!design.original() && tier == 2) {
            for (int z = -1; z <= 1; z++) {
                int y = Roof.peak(this, 3, 3, h, 0, z);
                int rise = z == 0 ? 2 : 1;
                pillar(0, y, y + rise - 1, z, GLASS);
                at(0, y + rise, z, cap);
                for (int s : BOTH) {
                    int side = Roof.peak(this, 3, 3, h, s, z);
                    at(s, side, z, z == 0 ? GLASS : lintel);
                }
            }
            return;
        }
        if (tier >= 2) at(-2, 2, 0, BREWING_STAND);
        // The dome rests on a complete copper drum. The telescope points out through its side.
        int rim = Math.min(14, Roof.peak(this, 3, 3, h, 0, 0) + 1);
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++) {
                int d = x * x + z * z;
                if (d > 5) continue;
                if (!design.original() && tier >= 3) {
                    // Hollow dome, with the rim carried by an octagonal ring on the local roof.
                    if (d >= 4)
                        pillar(
                                x,
                                Roof.peak(this, 3, 3, h, x, z),
                                rim - 1,
                                z,
                                tier == 3 ? stone : SMOOTH_STONE);
                    else if (d >= 2) at(x, rim - 1, z, GLASS);
                } else pillar(x, h, rim - 1, z, d < 2 ? SMOOTH_STONE : COPPER);
                at(x, rim, z, d >= 4 ? COPPER : STAINED_GLASS.lightBlue());
                if (d <= 2) at(x, rim + 1, z, d == 0 ? SEA_LANTERN : STAINED_GLASS.lightBlue());
            }
        at(0, rim + 2, 0, COPPER_LIP);
        if (tier >= 3) {
            for (int x = 1; x <= 3; x++) {
                int y = rim + 1 + x / 2;
                at(x, y - 1, 0, COPPER);
                at(x, y, 0, QUARTZ_PILLAR);
            }
            at(4, rim + 2, 0, STAINED_GLASS.cyan());
        }
        if (tier == 5) {
            pillar(-2, h, rim + 2, -1, IRON_BARS);
            at(-2, rim + 3, -1, END_ROD);
        }
    }

    private void clerestory(int a, int h) {
        int ridge = Math.min(15, Roof.peak(this, a, a, h, 0, 0) + 1);
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) {
                pillar(x, h, ridge, z, beam);
                if (Math.abs(x) == 1 && Math.abs(z) == 1) at(x, ridge + 1, z, stone);
                else
                    at(x, ridge + 1, z, x == 0 && z == 0 ? SEA_LANTERN : STAINED_GLASS.lightBlue());
                at(x, ridge + 2, z, arid ? cap : COPPER_LIP);
            }
    }
}
