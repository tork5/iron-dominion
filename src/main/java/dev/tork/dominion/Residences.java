package dev.tork.dominion;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.*;

import java.util.*;

/** Residential buildings keep a clear centre aisle and a separate circulation route to the loft. */
final class Residences extends PlanBuilder {
    Residences(Architecture.Design d) {
        super(d);
    }

    @Override
    void draw() {
        if (kind == Kind.HALL) hall();
        else home();
    }

    /** A four-bed cottage within the final reservation. Growing to II expands outwards. */
    private void cottage() {
        int a = form.side - 1, b = form.front - 1;
        boolean elbow = form == HouseForm.CORNER;
        shell(a, b, 1, form.entry, elbow);
        apartmentRoof(a, b, 4);
        frontage(a, b, 4, form.entry, elbow);
        localCraft(a, b, elbow);
        for (int s : BOTH) {
            boolean shortWing = elbow && s > 0;
            int x = s * (a - 2);
            bed(x, 1, shortWing ? -2 : -1, s > 0 ? EAST : WEST, bedding());
            bed(x, 1, shortWing ? 0 : elbow ? 2 : 1, s > 0 ? EAST : WEST, bedding());
            int z = shortWing ? -1 : 0;
            at(s * (a - 1), 1, z, SPRUCE_PLANKS);
            light(s * (a - 1), 2, z);
        }
        at(elbow ? -3 : 0, 1, 1 - b, CRAFTING_TABLE);
        if (elbow) {
            at(a, 0, 2, stone);
            at(a, 1, 2, SPRUCE_FENCE);
            at(a, 2, 2, TORCH);
            at(2, 0, 2, stone);
            at(3, 0, 2, stone);
            at(3, 1, 2, SPRUCE_SLAB);
        }
    }

    private void home() {
        if (tier == 1 && !design.original()) {
            cottage();
            return;
        }
        int a = form.side, b = form.front, stories = tier >= 3 ? 2 : 1, top = stories * 4;
        boolean elbow = form == HouseForm.CORNER;
        shell(a, b, stories, form.entry, elbow);
        apartmentRoof(a, b, top);
        frontage(a, b, top, form.entry, elbow);
        localCraft(a, b, elbow);
        for (int floor = 0; floor < stories; floor++) {
            int y = floor * 4 + 1;
            int pairs = floor == 0 ? Math.min(3, 1 + tier) : tier - 2;
            for (int s : BOTH) {
                int[] rows =
                        elbow && s > 0
                                ? new int[] {-3, -1, 0}
                                : form == HouseForm.SQUARE
                                        ? new int[] {-1, 3, 1}
                                        : new int[] {-1, 2, 0};
                for (int n = 0; n < pairs; n++)
                    bed(s * (a - 2), y, rows[n], s > 0 ? EAST : WEST, bedding());
                int x = s * (a - 1);
                // The nightstand is outside both the bed and its approach cell.
                if (elbow && s > 0) {
                    at(x, y, -2, SPRUCE_PLANKS);
                    light(x, y + 1, -2);
                } else {
                    int z = form == HouseForm.SQUARE ? 0 : 1;
                    at(x, y, z, tier >= 3 ? BOOKSHELF : SPRUCE_PLANKS);
                    light(x, y + 1, z);
                }
            }
            if (form == HouseForm.WIDE) {
                at(-4, y, -2, CRAFTING_TABLE);
                if (tier >= 2) at(4, y, -2, BOOKSHELF);
                if (tier >= 3) at(-4, y + 1, -2, POTTED_AZURE_BLUET);
            } else if (form == HouseForm.CORNER) {
                at(-4, y, 3, CRAFTING_TABLE);
                if (tier >= 2) at(-4, y + 1, 3, POTTED_DANDELION);
            } else {
                at(-3, y, -3, CRAFTING_TABLE);
                if (tier >= 2) at(3, y, -3, BOOKSHELF);
                if (tier >= 4) at(3, y + 1, -3, POTTED_AZURE_BLUET);
            }
        }
        if (stories > 1) {
            for (int n = 0; n < 4; n++) {
                int x = n - 2;
                if (n > 0) pillar(x, 1, n, -2, SPRUCE_PLANKS);
                clear(x, 4, -2);
                face(x, 1 + n, -2, SPRUCE_STAIRS, EAST);
            }
            // The fourth stair is flush with the upper floor. Keep the landing and approach free.
            for (int y = 5; y <= 7; y++) for (int x = 0; x <= 2; x++) clear(x, y, -2);
            if (!elbow && !tailored) {
                window(0, 6, b, SOUTH);
                window(0, 7, b, SOUTH);
            }
        }
        if (elbow) courtyard(top);
        if (tier >= 2) {
            int x = form == HouseForm.CORNER ? -a : a;
            int z = -b + 1;
            if (!arid) flue(x, z, 0, Math.min(17, Roof.peak(this, a, b, top, x, z) + 1));
            else {
                for (int i = 1; i <= top; i++) at(x, i, z, i % 3 == 0 ? stone : beam);
                at(x, top + 1, z, beam);
                at(x, top + 2, z, tier > 2 ? LANTERN : cap);
            }
        }
        if(tailored){
            dwellings(a,b,top,elbow);
            return;
        }
        if (tier >= 4) {
            for (int s : BOTH) {
                int x = s * a, z = -b;
                pillar(x, 1, top - 1, z, beam);
                at(x, 4, z, feature());
                if (tier >= 5) {
                    at(x, top - 1, z, cloth);
                    at(x, top, z, lintel);
                }
            }
        }
        if (tier >= 5) {
            if (!elbow) {
                int z = b + 1;
                for (int x = -a; x <= a; x++) {
                    if (Math.abs(x) == a) pillar(x, 5, 7, z, beam);
                    if (Math.abs(x) == a - 1) {
                        at(x, 7, z, lintel);
                        hanging(x, 6, z);
                    } else if (Math.abs(x) < a - 1) top(x, 7, z, arid ? cap : SPRUCE_SLAB);
                }
            } else {
                for (int z = 2; z <= b; z++)
                    for (int x = 2; x < a; x++) {
                        if (x == 2 || z == 2) at(x, 4, z, stone);
                        if (x == 2 && z == b) pillar(x, 1, 4, z, beam);
                        if (z == 2 && x == a - 1) pillar(x, 1, 4, z, beam);
                    }
            }
        }
    }

    private void dwellings(int a,int b,int height,boolean elbow){
        // A timber cottage grows into a home with a loggia and a bright shared loft.
        // Leave the full centre route from both doorways to the stairs and the beds free.
        for(int s:BOTH){
            int x=s*a;
            pillar(x,0,height-1,-b,beam);
            if(tier>=3) {
                at(x,4,-b,stone);
                if(!elbow || s<0){
                    at(x,4,b,stone);
                    at(x,4,b+1,stone);
                }
            }
        }
        if(form==HouseForm.WIDE){
            // Carry the eave on the outside shoulders only, without hiding the panes.
            for(int s:BOTH){
                if(tier==2){
                    for(int i=3;i<a;i++){
                        at(s*i,0,b+1,stone);
                        at(s*i,1,b+1,i==a-1?SPRUCE_TRAPDOOR:SPRUCE_SLAB);
                    }
                } else {
                    for(int i=1;i<=a;i++){
                        int x=s*i;
                        if(i==a)continue;
                        if(i==a-1)corbel(x,3,b+1,flat()?stoneStep:SPRUCE_STAIRS,s<0?WEST:EAST);
                        else top(x,3,b+1,flat()?cap:SPRUCE_SLAB);
                    }
                }
            }
        } else if (elbow) {
            // Light framing on the two open edges of the L-shaped court.
            for(int x=2;x<a;x++) {
                at(x,0,2,stone);
                if(tier>=4){
                    at(x,4,2,flat()?stone:SPRUCE_PLANKS);
                    if(x>2)at(x,5,2,flat()?cap:SPRUCE_FENCE);
                }
            }
            if(tier>=4){
                pillar(a-1,0,4,2,beam);
                at(a-1,5,2,beam);
                light(a-1,6,2);
                corbel(2,3,3,SPRUCE_STAIRS,SOUTH);
                corbel(3,3,2,SPRUCE_STAIRS,EAST);
            }
            if(tier==5){
                for(int i=2;i<=4;i++){
                    if(i==2 || i==4){
                        pillar(i,0,3,4,beam);
                        at(i,4,4,stone);
                    } else top(i,4,4,SPRUCE_SLAB);
                    top(4,4,i,SPRUCE_SLAB);
                }
                top(3,4,3,flat()?cap:SPRUCE_SLAB);
                at(4,4,4,stone);
            }
        } else if(tier>=3){
            for(int s:BOTH){
                at(s*2,0,b+1,stone);
                at(s*2,1,b+1,flat()?cap:SPRUCE_FENCE);
            }
            // Keep a single crest over the recessed door.
            var centre=blocks.get(new net.minecraft.core.BlockPos(0,9,b));
            if(centre!=null && centre.is(cloth))at(0,9,b,beam);
        }
        if(tier>=4){
            for(int s:BOTH){
                int x=(a-1)*s;
                // Low planters sit beneath the rear window line, away from the bunks.
                at(x,0,-b-1,stone);
                bush(x,1,-b-1,tier==5&&!cold());
                at(x-s,0,-b-1,stone);
                at(x-s,1,-b-1,flat()?cap:SPRUCE_SLAB);
            }
        }
        if(tier==5 && !elbow) {
            for(int s:BOTH){
                int x=s*a,z=b+1;
                pillar(x,0,6,z,beam);
                if(!has(x,7,z))at(x,7,z,stone);
                corbel(x-s,3,z,stoneStep,s<0?WEST:EAST);
                at(x-s,5,z,beam);
                light(x-s,6,z);
            }
            // Only shade the balcony when the regional slope has not already covered it.
            for(int x=1-a;x<a;x++)if(!has(x,7,b+1))top(x,7,b+1,flat()?cap:SPRUCE_SLAB);
        }
    }

    private void courtyard(int height) {
        for (int x = 2; x <= form.side; x++)
            for (int z = 2; z <= form.front; z++) {
                if (x == 2 || z == 2) at(x, 0, z, arid ? stone : SPRUCE_PLANKS);
                else if (tier >= 2) at(x, 0, z, stone);
            }
        lampPost(form.side, 2, 2);
        if (tier >= 2) {
            at(4, 1, 3, COMPOSTER);
            bush(4, 2, 3, true);
        }
        if (tier >= 3) {
            for (int z = 2; z <= 4; z++) {
                at(2, 4, z, SPRUCE_PLANKS);
                at(2, 5, z, SPRUCE_FENCE);
            }
            pillar(2, 1, 3, 4, beam);
            at(2, 6, 4, LANTERN);
            if (tier == 4) {
                for (int x = 2; x <= 4; x++) top(x, 3, 2, SPRUCE_SLAB);
                pillar(4, 1, 2, 2, SPRUCE_FENCE);
            }
        }
    }

    private void hall() {
        int a = 4, b = 3, stories = tier >= 3 ? 2 : 1, h = stories * 4;
        shell(a, b, stories, 0, false);
        roof(a, b, h);
        frontage(a, b, h, 0, false);
        localCraft(a, b, false);
        // Six first settlers get real beds, even before residential plots are available.
        for (int x : new int[] {-3, -2, -1, 1, 2, 3}) bed(x, 1, -1, NORTH, bedding());
        depot(3, 0);
        at(-3, 1, 0, CRAFTING_TABLE);
        if(tailored){
            councilRoom(h);
            return;
        }
        for (int s : BOTH) {
            at(s * 3, 1, 2, tier == 1 ? SPRUCE_PLANKS : tier <= 3 ? CARTOGRAPHY_TABLE : BOOKSHELF);
            light(s * 3, 2, 2);
            if (tier >= 2) {
                stool(s * 2, 1, 1, s < 0 ? WEST : EAST);
                at(s * 4, 1, 4, stone);
                pillar(s * 4, 2, 3, 4, beam);
                at(s * 4, 4, 4, stone);
                at(s * 4, 4, 5, stone);
                if (tier >= 3) {
                    pillar(s * 4, 5, 7, 5, beam);
                    for (int z = 3; z <= 5; z++) at(s * 4, 8, z, stone);
                }
                at(s, 1, 2, CARPET.pick(color.dye));
            }
        }
        if (tier >= 2) {
            at(0, 1, 0, CARPET.pick(color.dye));
            for (int x = -3; x <= 3; x++) {
                at(x, 4, 5, arid ? stone : SPRUCE_PLANKS);
                if (tier >= 3) {
                    at(x, 4, 4, stone);
                    if (x != 0) at(x, 5, 5, arid ? cap : SPRUCE_FENCE);
                    clear(x, 5, 4);
                    clear(x, 6, 4);
                }
            }
            for (int x : new int[] {-4, -2, 2, 4}) at(x, 5, 5, beam);
            for (int x : new int[] {-4, 4}) if (tier == 2) light(x, 6, 5);
            if (tier >= 3) {
                at(0, 5, 5, SPRUCE_FENCE);
                for (int x : new int[] {-2, 2}) light(x, 6, 5);
                face(0, 1, -2, LADDER, SOUTH);
                ladder(0, -2, 4, SOUTH);
                entryUpper();
                for (int x : new int[] {-3, 3})
                    for (int z = -2; z <= 1; z++) {
                        if (z == 0) continue;
                        at(x, 5, z, z == 1 ? CARTOGRAPHY_TABLE : BOOKSHELF);
                        if (z == 1) light(x, 6, z);
                    }
                for (int x = -1; x <= 1; x++) {
                    table(x, 5, 0);
                    if (x != 0) stool(x, 5, 1, SOUTH);
                }
            }
        }
        if (tier >= 3) lanternTower(h);
        if (tier >= 4) {
            for (int s : BOTH) {
                pillar(s * 4, 0, 7, 5, stone);
                pillar(s * 4, 1, 7, 4, beam);
                for (int z = 3; z <= 5; z++) at(s * 4, 8, z, feature());
                at(s * 4, 9, 5, LANTERN);
            }
            for (int x = -3; x <= 3; x++) {
                at(x, 8, 5, arid ? stone : SPRUCE_PLANKS);
                if (Math.abs(x) <= 2) at(x, 8, 4, arid ? stone : SPRUCE_PLANKS);
                else corbel(x, 7, 5, stoneStep, x > 0 ? EAST : WEST);
            }
            if (tier == 5) {
                for (int s : BOTH) {
                    pillar(5 * s, 0, 8, -3, stone);
                    pillar(5 * s, 0, 8, -2, beam);
                    for (int z = -3; z <= 3; z++) at(5 * s, 8, z, feature());
                    for (int z : new int[] {-3, 3}) {
                        at(5 * s, 9, z, SEA_LANTERN);
                        at(5 * s, 10, z, cap);
                    }
                }
                for (int x = -3; x <= 3; x++)
                    at(x, 9, 5, Math.abs(x) == 3 || x == 0 ? feature() : cap);
            }
        }
    }

    private void councilRoom(int h){
        for(int s:BOTH){
            at(s*3,1,2,tier==1?SPRUCE_PLANKS:tier<=3?CARTOGRAPHY_TABLE:BOOKSHELF);
            light(s*3,2,2);
            if(tier>=2){
                stool(s*3,1,1,s<0?WEST:EAST);
                at(s,1,2,CARPET.pick(color.dye));
            }
        }
        if(tier>=2)at(0,1,0,CARPET.pick(color.dye));
        if(tier<3){
            face(0,2,-2,WALL_TORCH,SOUTH);
            return;
        }
        ladder(0,-2,4,SOUTH);
        entryUpper();
        for(int s:BOTH){
            int x=4*s;
            // Each front post runs through the gallery. The two stone capitals carry
            // the eaves and are never substituted for part of a log shaft.
            pillar(x,0,6,5,beam);
            at(x,7,5,stone);
            for (int z=4;z<=5;z++){
                if(z==4)log(x,4,z,beam,Direction.Axis.Z);
                if(!has(x,8,z)) at(x,8,z,stone);
            }
            at(2*s,1,5,beam);
            light(2*s,2,5);
            if(tier>=4){
                at(2*s,5,5,beam);
                light(2*s,6,5);
                at(3*s,5,5,flat()?cap:SPRUCE_FENCE);
                clear(3*s,6,5);
            }
            for(int z=-2;z<=1;z++){
                if(z==0)continue;
                at(3*s,5,z,z==1?CARTOGRAPHY_TABLE:BOOKSHELF);
                if(z==1)light(3*s,6,z);
            }
        }
        for(int x=-1;x<=1;x++){
            table(x,5,0);
            if(x!=0)stool(x,5,1,SOUTH);
        }
        // Sloping roof ends at the balcony. The other traditions use an open lintel.
        if(!has(0,9,5) && !has(0,10,5) && !has(0,11,5)){
            for(int x=-4;x<=4;x++){
                if(!has(x,8,4))at(x,8,4,flat()?stone:SPRUCE_PLANKS);
                if(!has(x,8,5))log(x,8,5,flat()?stone:beam,Direction.Axis.X);
                if(Math.abs(x)==3)corbel(x,7,5,stoneStep,x>0?EAST:WEST);
                if(Math.abs(x)<=3)at(x,9,5,cap);
            }
        }
        lanternTower(h);
        if(tier==5) {
            // Recessed upper reading room and side loggias. The service nook at (2,1,0)
            // and the line from the entrance to the ladder stay entirely free.
            for(int s:BOTH){
                int x=s*5;
                for(int z=-3;z<=3;z++){
                    if(Math.abs(z)==3){
                        pillar(x,0,6,z,beam);
                        at(x,7,z,stone);
                    } else {
                        at(x,4,z,flat()?stone:SPRUCE_PLANKS);
                        at(x,5,z,flat()?cap:SPRUCE_FENCE);
                        if(Math.abs(z)==2)corbel(x,3,z,stoneStep,z<0?NORTH:SOUTH);
                    }
                    if(!has(x,8,z)&&!has(x,7,z))top(x,7,z,flat()?cap:SPRUCE_SLAB);
                }
                at(x,5,0,beam);
                light(x,6,0);
                at(3*s,6,-2,BOOKSHELF);
                at(3*s,6,-1,POTTED_AZURE_BLUET);
                for(int z:new int[]{-1,1}){
                    window(4*s,6,z,s<0?WEST:EAST);
                }
            }
            for(int i=-1;i<=1;i++) at(i,5,5,i==0?feature():flat()?cap:SPRUCE_FENCE);
            at(0,6,5,LANTERN);
        }
    }

    private void entryUpper() {
        var lower = SPRUCE_DOOR.defaultBlockState().setValue(HORIZONTAL_FACING, NORTH);
        at(0, 5, 3, lower);
        at(0, 6, 3, lower.setValue(DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        at(0, 7, 3, cloth);
    }

    private void lanternTower(int h) {
        int crown = flat() ? h + 2 : Math.min(14, Roof.peak(this, 4, 3, h, 0, 0) + 1);
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) {
                boolean edge = x != 0 || z != 0;
                if (edge) pillar(x, h, crown, z, Math.abs(x) == Math.abs(z) ? beam : stone);
                at(x, crown, z, stone);
                if (x != 0 && z != 0)
                    pillar(x, crown + 1, crown + 2, z, arid ? stone : SPRUCE_FENCE);
                at(x, crown + 3, z, arid ? stone : tier >= 4 ? COPPER : lintel);
            }
        hanging(0, crown + 2, 0);
        if (tier >= 4) {
            for (int i = -1; i <= 1; i++)
                for (int s : BOTH) {
                    at(i, crown + 3, 2 * s, arid ? cap : COPPER_LIP);
                    at(2 * s, crown + 3, i, arid ? cap : COPPER_LIP);
                }
            at(0, crown + 4, 0, arid ? stone : COPPER);
        }
        if (tier == 5) {
            for (int s : BOTH) {
                at(0, crown + 4, s, arid ? cap : COPPER_LIP);
                at(s, crown + 4, 0, arid ? cap : COPPER_LIP);
            }
            if(tailored){
                for(int dx:BOTH)for(int dz:BOTH)
                    at(dx,crown+4,dz,arid?cap:COPPER_LIP);
                for(int s:BOTH) {
                    face(s,crown+4,0,arid?stoneStep:COPPER_STEPS,s<0?EAST:WEST);
                    face(0,crown+4,s,arid?stoneStep:COPPER_STEPS,s<0?SOUTH:NORTH);
                }
                at(0,crown+5,0,arid?feature():COPPER);
                at(0,crown+6,0,END_ROD);
            } else at(0, crown + 5, 0, END_ROD);
        }
    }

    // Each biome has a functional variation of the local house: a drying rack, a shelter,
    // a projecting bay or a windbreak. All are kept clear of the street and of bed aisles.
    private void localCraft(int a, int b, boolean elbow) {
        switch (region) {
            case DESERT -> {
                ledge(a, b, -1, true);
                ledge(a, b, 1, true);
                shade(a, b, -1, 1);
            }
            case BADLANDS -> buttress(a, b, -1);
            case ERODED_BADLANDS -> {
                buttress(a, b, -1);
                buttress(a, b, 1);
            }
            case WOODED_BADLANDS -> arcade(a, b, -1, 3, true);
            case SAVANNA -> shade(a, b, -1, 2);
            case SAVANNA_PLATEAU -> {
                shade(a, b, -1, 2);
                buttress(a, b, 1);
            }
            case WINDSWEPT_SAVANNA -> windScreen(a, b, -1);
            case PLAINS -> bench(a, b, -1);
            case SUNFLOWER_PLAINS -> {
                bench(a, b, -1);
                ledge(a, b, 1, false);
            }
            case MEADOW -> {
                ledge(a, b, -1, false);
                ledge(a, b, 1, false);
            }
            case FLOWER_FOREST -> {
                ledge(a, b, -1, false);
                shade(a, b, -1, 2);
            }
            case FOREST -> {
                rack(a, b, -1);
                ledge(a, b, 1, false);
            }
            case BIRCH_FOREST -> {
                shade(a, b, -1, 1);
                bench(a, b, 1);
            }
            case OLD_GROWTH_BIRCH_FOREST -> arcade(a, b, -1, 3, false);
            case DARK_FOREST -> {
                windScreen(a, b, -1);
                rack(a, b, 1);
            }
            case DAPPLED_FOREST -> {
                bench(a, b, -1);
                buttress(a, b, 1);
            }
            case CHERRY_GROVE -> {
                arcade(a, b, -1, 3, true);
                shade(a, b, 1, 1);
            }
            case PALE_GARDEN -> {
                buttress(a, b, -1);
                ledge(a, b, 1, false);
            }
            case MUSHROOM_FIELDS -> {
                shade(a, b, -1, 2);
                shade(a, b, 1, 1);
            }
            case TAIGA -> rack(a, b, -1);
            case OLD_GROWTH_PINE_TAIGA -> {
                rack(a, b, -1);
                buttress(a, b, 1);
            }
            case OLD_GROWTH_SPRUCE_TAIGA -> {
                rack(a, b, -1);
                rack(a, b, 1);
            }
            case SNOWY_TAIGA -> {
                rack(a, b, -1);
                windScreen(a, b, 1);
            }
            case GROVE -> {
                windScreen(a, b, -1);
                bench(a, b, 1);
            }
            case SNOWY_PLAINS -> {
                windScreen(a, b, -1);
                ledge(a, b, 1, true);
            }
            case ICE_SPIKES -> {
                buttress(a, b, -1);
                windScreen(a, b, 1);
            }
            case WINDSWEPT_FOREST -> {
                rack(a, b, -1);
                shade(a, b, 1, 1);
            }
            case WINDSWEPT_GRAVELLY_HILLS -> {
                buttress(a, b, -1);
                ledge(a, b, 1, true);
            }
            case WINDSWEPT_HILLS -> {
                windScreen(a, b, -1);
                buttress(a, b, 1);
            }
            case FROZEN_PEAKS -> {
                windScreen(a, b, -1);
                windScreen(a, b, 1);
            }
            case JAGGED_PEAKS -> {
                buttress(a, b, -1);
                buttress(a, b, 1);
            }
            case STONY_PEAKS -> {
                buttress(a, b, -1);
                shade(a, b, 1, 1);
            }
            case SNOWY_SLOPES -> {
                windScreen(a, b, -1);
                rack(a, b, 1);
            }
            case BEACH -> {
                arcade(a, b, -1, 3, false);
                bench(a, b, 1);
            }
            case SNOWY_BEACH -> {
                windScreen(a, b, -1);
                shade(a, b, 1, 1);
            }
            case STONY_SHORE -> {
                buttress(a, b, -1);
                rack(a, b, 1);
            }
            case RIVER -> {
                arcade(a, b, -1, 3, true);
                bench(a, b, 1);
            }
            case FROZEN_RIVER -> {
                windScreen(a, b, -1);
                bench(a, b, 1);
            }
            case OCEAN -> {
                shade(a, b, -1, 1);
                shade(a, b, 1, 1);
            }
            case DEEP_OCEAN -> {
                arcade(a, b, -1, 3, true);
                buttress(a, b, 1);
            }
            case WARM_OCEAN -> {
                shade(a, b, -1, 2);
                ledge(a, b, 1, false);
            }
            case LUKEWARM_OCEAN -> {
                shade(a, b, -1, 1);
                ledge(a, b, 1, true);
            }
            case DEEP_LUKEWARM_OCEAN -> {
                arcade(a, b, -1, 3, false);
                rack(a, b, 1);
            }
            case COLD_OCEAN -> {
                windScreen(a, b, -1);
                buttress(a, b, 1);
            }
            case DEEP_COLD_OCEAN -> {
                buttress(a, b, -1);
                windScreen(a, b, 1);
            }
            case FROZEN_OCEAN -> {
                rack(a, b, -1);
                windScreen(a, b, 1);
            }
            case DEEP_FROZEN_OCEAN -> {
                windScreen(a, b, -1);
                windScreen(a, b, 1);
            }
            case SWAMP -> {
                arcade(a, b, -1, 3, true);
                ledge(a, b, 1, true);
            }
            case MANGROVE_SWAMP -> {
                arcade(a, b, -1, 3, true);
                rack(a, b, 1);
            }
            case JUNGLE -> {
                shade(a, b, -1, 2);
                rack(a, b, 1);
            }
            case BAMBOO_JUNGLE -> {
                arcade(a, b, -1, 3, false);
                shade(a, b, 1, 1);
            }
            case SPARSE_JUNGLE -> {
                shade(a, b, -1, 1);
                bench(a, b, 1);
            }
            case LUSH_CAVES -> {
                ledge(a, b, -1, false);
                shade(a, b, 1, 1);
            }
            case DRIPSTONE_CAVES -> {
                buttress(a, b, -1);
                buttress(a, b, 1);
            }
            case DEEP_DARK -> {
                windScreen(a, b, -1);
                buttress(a, b, 1);
            }
            case ICE_CAVES -> {
                buttress(a, b, -1);
                windScreen(a, b, 1);
            }
            case SULFUR_CAVES -> {
                shade(a, b, -1, 1);
                buttress(a, b, 1);
            }
        }
    }

    private int end(int b, int s) {
        return s > 0 && kind == Kind.HOME && form == HouseForm.CORNER ? 0 : b - 1;
    }

    private void ledge(int a, int b, int s, boolean solid) {
        int x = s * (a + 1);
        for (int z = -b + 1; z <= end(b, s); z++) {
            at(x, 0, z, stone);
            if (solid || tier == 1) at(x, 1, z, solid ? cap : SPRUCE_SLAB);
            else if (z % 2 == 0) bush(x, 1, z, tier >= 3);
            else at(x, 1, z, SPRUCE_TRAPDOOR);
        }
    }

    private void bench(int a, int b, int s) {
        int x = s * (a + 1);
        int start = end(b, s) - 2;
        for (int z = start; z <= start + 2; z++) {
            at(x, 0, z, SPRUCE_PLANKS);
            if (z == start) {
                at(x, 1, z, beam);
                light(x, 2, z);
            } else stool(x, 1, z, s < 0 ? EAST : WEST);
        }
    }

    private void rack(int a, int b, int s) {
        int x = s * (a + 1);
        for (int z = -b; z <= -b + 2; z++) {
            at(x, 0, z, stone);
            log(x, 1, z, SPRUCE_LOG, Direction.Axis.X);
            if (z != -b + 2) log(x, 2, z, SPRUCE_LOG, Direction.Axis.X);
            else at(x, 2, z, SPRUCE_FENCE);
            top(x, 3, z, SPRUCE_SLAB);
        }
    }

    private void buttress(int a, int b, int s) {
        int x = s * (a + 1);
        for (int z : new int[] {-b, end(b, s)}) {
            pillar(x, 0, 2, z, stone);
            face(x, 3, z, stoneStep, s > 0 ? WEST : EAST);
        }
        int z = -b + 1;
        at(x, 0, z, stone);
        at(x, 1, z, cap);
    }

    private void shade(int a, int b, int s, int radius) {
        int x = s * (a + 1);
        int left = Math.max(-b, -radius - 1), right = end(b, s);
        for (int z = left; z <= right; z++) {
            at(x, 0, z, stone);
            if (z == left || z == right) pillar(x, 1, 2, z, arid ? stone : SPRUCE_FENCE);
            top(x, 3, z, arid ? cap : SPRUCE_SLAB);
        }
    }

    private void windScreen(int a, int b, int s) {
        int x = s * (a + 1);
        for (int z = -b; z <= end(b, s); z++) {
            at(x, 0, z, stone);
            if (z == -b || z == end(b, s)) pillar(x, 1, 3, z, beam);
            else {
                at(x, 1, z, wall);
                window(x, 2, z, s < 0 ? WEST : EAST);
                at(x, 3, z, lintel);
            }
        }
    }
}
