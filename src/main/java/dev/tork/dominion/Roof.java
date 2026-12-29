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

/**
 * Roof profiles measured in half-blocks. Two intersecting roofs share one surface and one
 * continuous valley, so an L-shaped home has a real inner corner at every level.
 */
final class Roof {
    private final PlanBuilder p;
    private final Region r;
    private final Region.Style style;
    private final int a, b, y, t;
    private final boolean corner;
    private final Block tile, step, lip, verge;
    private final List<Plane> planes = new ArrayList<>();

    private record Plane(int l, int back, int right, int front, boolean cross) {
        boolean covers(int x, int z) {
            return l <= x && x <= right && back <= z && z <= front;
        }
    }

    private record Sample(int rise, Direction facing, boolean ridge, boolean rim) {}

    static void build(PlanBuilder b, int width, int depth, int floor, boolean angle) {
        new Roof(b, width, depth, floor, angle).place();
    }

    private Roof(PlanBuilder town, int halfWidth, int halfDepth, int base, boolean angle) {
        p = town;
        r = p.region;
        style = p.style;
        a = halfWidth;
        b = halfDepth;
        y = base;
        t = p.tier;
        corner = angle;
        if (angle) {
            planes.add(new Plane(-a - 1, -b - 1, 2, b + 1, false));
            planes.add(new Plane(-a - 1, -b - 1, a + 1, 2, true));
        } else
            planes.add(
                    new Plane(
                            -a - 1,
                            -b - 1,
                            a + 1,
                            b + 1,
                            p.form == HouseForm.WIDE && p.kind == Kind.HOME
                                    || p.kind == Kind.STORE
                                    || p.kind == Kind.GARAGE));
        boolean copper =
                !p.tailored && t >= 4
                        && (style == Region.Style.GARDEN
                                || style == Region.Style.COAST
                                || p.kind == Kind.HALL
                                || p.kind == Kind.LAB
                                || p.kind == Kind.LIBRARY);
        boolean slate =
                t >= 3 && !copper && style != Region.Style.TROPICS && style != Region.Style.SAVANNA;
        boolean clay = t >= 2 && (style == Region.Style.SAVANNA || style == Region.Style.MARSH);
        boolean bamboo = t >= 2 && (style == Region.Style.TROPICS);
        tile =
                copper
                        ? PlanBuilder.COPPER
                        : slate
                                ? DEEPSLATE_TILES
                                : clay ? MUD_BRICKS : bamboo ? BAMBOO_MOSAIC : SPRUCE_PLANKS;
        step =
                copper
                        ? PlanBuilder.COPPER_STEPS
                        : slate
                                ? DEEPSLATE_TILE_STAIRS
                                : clay
                                        ? MUD_BRICK_STAIRS
                                        : bamboo ? BAMBOO_MOSAIC_STAIRS : SPRUCE_STAIRS;
        lip =
                copper
                        ? PlanBuilder.COPPER_LIP
                        : slate
                                ? DEEPSLATE_TILE_SLAB
                                : clay ? MUD_BRICK_SLAB : bamboo ? BAMBOO_MOSAIC_SLAB : SPRUCE_SLAB;
        verge =
                p.tailored ? (t==5 && !p.flat()?POLISHED_ANDESITE_STAIRS:p.stoneStep) :
                p.starter
                        ? COBBLESTONE_STAIRS
                        : t < 3
                                ? STONE_BRICK_STAIRS
                                : copper
                                        ? DEEPSLATE_TILE_STAIRS
                                        : t >= 4 ? PlanBuilder.COPPER_STEPS : POLISHED_TUFF_STAIRS;
    }

    private boolean part(int x, int z) {
        return Math.abs(x) <= a && Math.abs(z) <= b && (!corner || x <= 1 || z <= 1);
    }

    private boolean side(int x, int z) {
        return part(x, z)
                && (Math.abs(x) == a
                        || Math.abs(z) == b
                        || corner && (x == 1 && z >= 1 || z == 1 && x >= 1));
    }

    private Sample pitch(Plane q, int x, int z) {
        int dx = Math.min(x - q.l, q.right - x), dz = Math.min(z - q.back, q.front - z);
        boolean along = q.cross;
        if (!corner && p.form != HouseForm.WIDE) {
            if (style == Region.Style.ALPINE
                    || style == Region.Style.MEADOW && r == Region.MEADOW
                    || r == Region.DARK_FOREST
                    || r == Region.FROZEN_RIVER) along = !along;
        }
        boolean hip =
                switch (style) {
                    case SAVANNA, MARSH, TROPICS -> true;
                    case GARDEN -> r != Region.PALE_GARDEN;
                    case COAST -> !p.cold() && r != Region.RIVER && r != Region.STONY_SHORE;
                    case ALPINE ->
                            r == Region.WINDSWEPT_HILLS || r == Region.WINDSWEPT_GRAVELLY_HILLS;
                    case FOREST -> r == Region.DAPPLED_FOREST;
                    case MEADOW -> r == Region.FLOWER_FOREST;
                    case NORTH -> r == Region.GROVE;
                    default -> false;
                };
        if (hip && dx != dz) along = dz < dx;
        int d = along ? dz : dx;
        int radius = along ? (q.front - q.back) / 2 : (q.right - q.l) / 2;
        boolean ridge = d >= radius;
        int rise =
                switch (style) {
                    case SAVANNA -> d + (r == Region.SAVANNA_PLATEAU && d >= 2 ? 1 : 0);
                    case GARDEN ->
                            r == Region.PALE_GARDEN
                                    ? 2 * d + Math.max(0, d - 2)
                                    : r == Region.MUSHROOM_FIELDS
                                            ? Math.min(2 * d, d + 1)
                                            : (d == 0 && dx == dz ? 2 : Math.max(0, 2 * d - 2));
                    case MEADOW ->
                            r == Region.SUNFLOWER_PLAINS ? d + d / 2 : Math.max(0, 2 * d - 2);
                    case FOREST ->
                            r == Region.BIRCH_FOREST
                                    ? 1 + d + d / 2
                                    : 2 * d
                                            + (r == Region.OLD_GROWTH_BIRCH_FOREST && d >= 2
                                                    ? 1
                                                    : 0);
                    case NORTH ->
                            2 * d
                                    + Math.min(3, Math.max(0, d - 1))
                                    + (r == Region.ICE_SPIKES && d >= 2 ? 1 : 0);
                    case ALPINE ->
                            d * 2 + (r == Region.JAGGED_PEAKS ? Math.min(3, d) : p.cold() ? 1 : 0);
                    case COAST ->
                            p.cold()
                                    ? 2 * d + (d > 1 ? 1 : 0)
                                    : r == Region.RIVER
                                            ? 2 * d
                                            : (r == Region.WARM_OCEAN ? d : d + (d + 1) / 2);
                    case MARSH -> r == Region.MANGROVE_SWAMP ? 2 * d : Math.max(0, d * 2 - 2);
                    case TROPICS -> d * 2 + (d > 1 && r != Region.SPARSE_JUNGLE ? 2 : 0);
                    default -> 0;
                };
        if (p.tailored) {
            // Start the overhang one full block below the wall plate. Meadow and swamp
            // already have their second course on the plate in the original profile.
            if (style == Region.Style.MEADOW && r != Region.SUNFLOWER_PLAINS ||
                    r == Region.SWAMP || r == Region.CHERRY_GROVE) {
                if(d == 0)rise -= 2;
            } else if (style == Region.Style.SAVANNA || r == Region.WARM_OCEAN ||
                    r == Region.MUSHROOM_FIELDS || r == Region.BIRCH_FOREST ||
                    style == Region.Style.COAST && !p.cold() && r!=Region.RIVER ||
                    r==Region.SUNFLOWER_PLAINS) {
                rise=Math.max(0,rise-1);
                if(d==0)rise=-2;
            } else rise-=2;
        }
        Direction facing =
                along
                        ? (z * 2 <= q.back + q.front ? SOUTH : NORTH)
                        : (x * 2 <= q.l + q.right ? EAST : WEST);
        return new Sample(
                rise, facing, ridge || hip && dx == dz && d > 0, along ? dx == 0 : dz == 0);
    }

    private Sample sample(int x, int z) {
        Sample result = null;
        for (var plane : planes) {
            if (!plane.covers(x, z)) continue;
            Sample s = pitch(plane, x, z);
            if (result == null || s.rise > result.rise) result = s;
        }
        return result;
    }

    static int peak(PlanBuilder p, int a, int b, int y, int x, int z) {
        var roof = new Roof(p, a, b, y, p.kind == Kind.HOME && p.form == HouseForm.CORNER);
        return p.flat() ? y : roof.top(x, z);
    }

    private int top(int x, int z) {
        Sample s = sample(x, z);
        return s == null ? y : y + s.rise / 2;
    }

    private void place() {
        if (p.flat()) {
            terrace();
            if(p.tailored) coping();
            return;
        }
        if(p.tailored){
            framed();
            return;
        }
        for (int x = -a - 1; x <= a + 1; x++)
            for (int z = -b - 1; z <= b + 1; z++) {
                Sample sample = sample(x, z);
                if (sample == null) continue;
                int rise = sample.rise;
                int h = y + rise / 2;
                if (part(x, z)) {
                    if (side(x, z)) {
                        for (int i = y; i < h; i++) {
                            if (i == y || x == 0 || z == 0 || (t > 1 && i == y + 3)) {
                                p.log(
                                        x,
                                        i,
                                        z,
                                        p.beam,
                                        i == y || i == y + 3
                                                ? (Math.abs(z) == b
                                                        ? Direction.Axis.X
                                                        : Direction.Axis.Z)
                                                : Direction.Axis.Y);
                            } else if (t >= 2
                                    && i == y + 2
                                    && h > y + 3
                                    && Math.abs(z) == b
                                    && Math.abs(x) == 1) p.window(x, i, z, z > 0 ? SOUTH : NORTH);
                            else p.at(x, i, z, p.wall);
                        }
                    } else {
                        if (h > y && !p.starter) p.top(x, y, z, SPRUCE_SLAB);
                        // The underside also follows the pitch. Hip corners and steep snow roofs
                        // need a second course where the next stair is more than one block lower.
                        int lower =
                                Math.min(
                                        Math.min(top(x - 1, z), top(x + 1, z)),
                                        Math.min(top(x, z - 1), top(x, z + 1)));
                        if (h > y) p.pillar(x, Math.max(y, Math.min(h - 1, lower)), h - 1, z, tile);
                    }
                } else if (h > y) {
                    // Support the verge and close the diagonals visible from below.
                    int low =
                            Math.min(
                                    Math.min(top(x - 1, z), top(x + 1, z)),
                                    Math.min(top(x, z - 1), top(x, z + 1)));
                    if (corner
                            && (x == -a - 1 && z == -b
                                    || x == -a && z == -b - 1
                                    || r == Region.CHERRY_GROVE && h == y + 1))
                        p.pillar(x, y, h - 1, z, p.beam);
                    else if (h - low >= 2
                            && (style == Region.Style.NORTH
                                    || style == Region.Style.ALPINE
                                    || style == Region.Style.TROPICS))
                        p.at(x, h - 1, z, sample.rim ? p.beam : tile);
                }
                if (sample.ridge) {
                    if (t >= 4 && sample.rim) p.at(x, h, z, PlanBuilder.COPPER);
                    else if (rise % 2 == 0) p.at(x, h, z, lip);
                    else p.at(x, h, z, tile);
                } else if (style == Region.Style.SAVANNA
                        || (style == Region.Style.COAST && !p.cold())
                        || rise % 2 == 1) {
                    if (rise % 2 == 1) p.at(x, h, z, tile);
                    else p.at(x, h, z, lip);
                } else {
                    p.face(x, h, z, sample.rim ? verge : step, sample.facing);
                }
            }
        if (style == Region.Style.TROPICS || r == Region.CHERRY_GROVE) {
            for (int sx : PlanBuilder.BOTH)
                for (int sz : PlanBuilder.BOTH) {
                    if (corner && sx == 1 && sz == 1) continue;
                    int x = (a + 1) * sx, z = (b + 1) * sz;
                    int h = top(x, z);
                    p.at(x, h - 1, z, p.lintel);
                    p.at(x, h, z, tile);
                    p.at(x, h + 1, z, lip);
                }
        }
        if (t >= 3 && a >= 3 && !corner && style != Region.Style.TROPICS) {
            int h = top(0, b + 1);
            if (h >= y + 3) {
                p.at(0, y + 1, b, p.beam);
                p.at(0, y + 2, b, p.cloth);
                if (t >= 4) p.corbel(0, y + 2, b + 1, verge, NORTH);
            }
        }
        if (t >= 4 && a >= 3 && p.kind != Kind.LAB && p.kind != Kind.HALL) dormer(-1);
        if (t >= 5 && a >= 3 && !corner && p.kind != Kind.LAB && p.kind != Kind.HALL) dormer(1);
    }

    /**
     * The inside and outside edges of a rake climb together. Start with the visible tile,
     * then fit the soffit to the height of the tile immediately downhill. This works in
     * either direction and also for both wings of a corner house.
     */
    private void framed(){
        boolean gallery=p.kind==Kind.HALL && t>=3 && sample(0,b+1).rim && top(0,b+1)>y+1;
        for(int x=-a-1;x<=a+1;x++){
            for(int z=-b-1;z<=b+1;z++){
                Sample s=sample(x,z);
                if(s==null) continue;
                int h=y+s.rise/2;
                boolean rim=s.rim && !(gallery && z==b+1);
                boolean half=s.rise%2==0;

                if(part(x,z)){
                    if(side(x,z)) infill(x,z,h);
                    else {
                        // A thin lining follows the actual slope, leaving the loft hollow.
                        int low=Math.min(Math.min(top(x-1,z),top(x+1,z)),Math.min(top(x,z-1),top(x,z+1)));
                        if(h>y && !p.starter && t>=3) p.top(x,y,z,SPRUCE_SLAB);
                        if(h>y) {
                            if(h-low>1)p.pillar(x,Math.max(y,low),h-1,z,tile);
                            if(s.ridge || s.rise%2!=0 || h-low>1)p.at(x,h-1,z,tile);
                            else p.corbel(x,h-1,z,step,s.facing.getOpposite());
                        }
                    }
                } else if(rim) {
                    soffit(x,z,s,h);
                } else if(gallery && z==b+1) {
                    if(h>y)p.pillar(x,y,h-1,z,x==0?p.beam:p.wall);
                    if(h==y) p.at(x,h-1,z,p.beam);
                    if(h>y)p.log(x,y,z,p.beam,Direction.Axis.X);
                } else if(h>y){
                    p.at(x,h-1,z,tile);
                }
                finishCourse(x,z,s,h,rim,half);
                if(gallery && z==b+1){
                    soffit(x,z+1,s,h);
                    finishCourse(x,z+1,s,h,true,half);
                }
            }
        }
        if(style==Region.Style.TROPICS || r==Region.CHERRY_GROVE){
            for(int sx:PlanBuilder.BOTH)for(int sz:PlanBuilder.BOTH) {
                if(corner && sx>0 && sz>0)continue;
                int x=(a+1)*sx,z=(b+1)*sz,h=top(x,z);
                p.at(x,h,z,tile);
                p.at(x,h+1,z,p.cap);
                if(r==Region.CHERRY_GROVE)p.at(x,h-1,z,p.lintel);
            }
        }
        if(t>=3 && !corner && a>=3 && top(0,b+1)>=y+3 && sample(0,b+1).rim) {
            // A single colour accent set back below the stone outline.
            int z=gallery?b+1:b;
            p.at(0,y+1,z,p.cloth);
            if(t>=4 && p.kind==Kind.HALL && top(0,z)>y+3){
                for(int s:PlanBuilder.BOTH)p.at(s,y+1,z,p.wall);
            }
        }
        // A real dormer needs a front-facing pitch. Keep the two gables legible otherwise.
        if (p.kind==Kind.HOME && !corner && t>=4 && !sample(0,b+1).rim &&
                top(0,b-1)>top(0,b+1) && a>=4) {
            dormer(-1);
            if(t>=5)dormer(1);
        }
    }

    private void infill(int x,int z,int h){
        boolean end = Math.abs(z)==b || corner && z==1 && x>=1;
        int offset=end?x:z;
        for(int i=y;i<h;i++){
            if(i==y || offset==0) p.log(x,i,z,p.beam,i==y ? end?Direction.Axis.X:Direction.Axis.Z:Direction.Axis.Y);
            else if(t>=2 && i==y+1 && h>=y+3 && Math.abs(offset)==1)
                p.window(x,i,z,end?(z>0?SOUTH:NORTH):(x>0?EAST:WEST));
            else p.at(x,i,z,p.wall);
        }
    }

    private void soffit(int x,int z,Sample s,int h){
        if(h<=y-1)return;
        if(corner && r==Region.CHERRY_GROVE && h==y)p.at(x,y-1,z,p.lintel);
        Direction out=s.facing.getOpposite();
        // An inverted stair under every straight course forms an unbroken diagonal.
        // Steeper northern gables need extra masonry at the changes of pitch.
        int support=top(x+out.getStepX(), Math.min(b+1,z)+out.getStepZ());
        Block trim=t==5?POLISHED_ANDESITE:p.stone;
        if(support<h-1)p.pillar(x,Math.max(y-1,support+1),h-1,z,trim);
        if(s.ridge) p.at(x,h-1,z,trim);
        else if(support<h)p.corbel(x,Math.max(y-1,support),z,verge,out);
    }

    private void finishCourse(int x,int z,Sample s,int h,boolean rim,boolean half) {
        Block block=rim || s.ridge ? (t==5 ? POLISHED_ANDESITE : p.stone) : tile;
        Block slab=rim || s.ridge ? (t==5 ? POLISHED_ANDESITE_SLAB : p.cap) : lip;
        if(!half) p.at(x,h,z,block);
        else if(s.ridge || style==Region.Style.SAVANNA || style==Region.Style.COAST && !p.cold() && r!=Region.RIVER)
            p.at(x,h,z,slab);
        else p.face(x,h,z,rim?verge:step,s.facing);
    }

    /** Thin projecting drip edges keep the flat roofs flat. Vaults have a stepped stone brow. */
    private void coping(){
        boolean cave=style==Region.Style.CAVES;
        for(int s:PlanBuilder.BOTH) {
            int end=corner && s>0 ? 1 : b;
            for(int z=-b;z<=end;z++){
                int x=s*(a+1);
                if(z==-b || z==end) p.corbel(x,y,z,p.stoneStep,s<0?EAST:WEST);
                else if(t>1 || cave) p.top(x,y,z,p.cap);
            }
            int right=corner&&s>0?1:a;
            for(int x=-a;x<=right;x++){
                int z=s*(b+1);
                if (cave) {
                    int d=Math.min(3, (a+2-Math.abs(x))/2);
                    if (Math.abs(x)>0)p.face(x,y+d-1,z,p.stoneStep,x<0?EAST:WEST);
                    else p.at(x,y+d-1,z,p.feature());
                    p.at(x,y+d,z,p.cap);
                } else if(x==-a || x==right || t>=3 && x==0){
                    p.corbel(x,y,z,p.stoneStep,s<0?SOUTH:NORTH);
                } else p.top(x,y,z,p.cap);
            }
        }
        if (p.desert) {
            for(int x=1-a;x<a;x++){
                if(corner && x>=1)continue;
                p.at(x,y+1,b,p.cap);
            }
        }
    }

    private void dormer(int side) {
        int x = side * Math.max(2, a - 2);
        int z = b - 1;
        int roof = top(x, z);
        int h = Math.max(roof, top(x, b));

        if (corner && x >= 0) return;
        // A two-block reveal with a projecting peaked hood, tied into the actual pitch.
        for (int xx = x - 1; xx <= x + 1; xx++) {
            for (int zz = z - 1; zz <= b; zz++) {
                int old = top(xx, zz);
                if (old > h + 1) continue;
                p.pillar(xx, old, h, zz, xx == x ? p.wall : p.beam);
                if (xx == x) {
                    if (zz == b) p.window(xx, h + 1, zz, SOUTH);
                    else p.at(xx, h + 1, zz, p.wall);
                    p.at(xx, h + 2, zz, tile);
                    p.at(xx, h + 3, zz, lip);
                } else {
                    p.at(xx, h + 1, zz, p.beam);
                    p.face(xx, h + 2, zz, step, xx < x ? EAST : WEST);
                }
            }
        }
        if(p.tailored) {
            // Leave a clear reveal on the back of the pane. Bracket the hood against both jambs.
            p.clear(x,h+1,b-1);
            p.window(x,h+1,b,SOUTH);
            p.at(x,h+2,b+1,t==5?POLISHED_ANDESITE:p.stone);
            p.at(x,h+3,b+1,t==5?POLISHED_ANDESITE_SLAB:p.cap);
            for(int s:PlanBuilder.BOTH){
                p.face(x+s,h+2,b+1,verge,s<0?EAST:WEST);
                p.corbel(x+s,h+1,b+1,SPRUCE_STAIRS,NORTH);
            }
        } else p.at(x,h+2,b+1,lip);
    }

    private void terrace() {
        // Solid continuous deck, including low edges on the courtyard side.
        Block surface =
                p.desert
                        ? SMOOTH_SANDSTONE
                        : p.mesa ? SMOOTH_RED_SANDSTONE : t == 1 ? p.stone : SMOOTH_STONE;
        for (int x = -a; x <= a; x++)
            for (int z = -b; z <= b; z++) {
                if (!part(x, z)) continue;
                p.at(x, y, z, surface);
                if (side(x, z)) {
                    boolean post =
                            Math.abs(x) == a && Math.abs(z) == b || corner && x == 1 && z == 1;
                    if (post) {
                        p.at(x, y + 1, z, p.beam);
                        if (t >= 3) p.at(x, y + 2, z, p.cap);
                    } else if (p.desert) {
                        if (!(t >= 2 && z == b && x == 0)) p.at(x, y + 1, z, p.cap);
                    } else if (p.mesa) {
                        p.at(x, y + 1, z, (x + z) % 3 == 0 ? p.beam : p.cap);
                    } else if ((x + z) % 2 == 0) p.at(x, y + 1, z, p.cap);
                    if (p.mesa
                            && r == Region.ERODED_BADLANDS
                            && z < 0
                            && Math.abs(x) == a
                            && z % 2 == 0) {
                        p.pillar(x, y + 1, y + 2, z, p.stone);
                        p.at(x, y + 3, z, p.cap);
                    }
                }
            }
        if (p.mesa) {
            for (int x = -a; x <= 0; x++)
                for (int z = -b; z <= 0; z++) {
                    p.at(x, y + 1, z, surface);
                    if (x == -a || z == -b) p.at(x, y + 2, z, p.cap);
                }
        }
        if (style == Region.Style.CAVES) {
            for (int x = -a - 1; x <= a + 1; x++) {
                int height = y + Math.min(3, Math.max(0, (a + 1 - Math.abs(x) + 1) / 2));
                int end = corner && x >= 1 ? 1 : b;
                for (int z = -b; z <= end; z++) {
                    if (!part(x, z)) continue;
                    p.pillar(x, y + 1, height - 1, z, p.stone);
                    if (height > y) p.at(x, height, z, z % 3 == 0 ? p.stone : p.cap);
                }
            }
        }
        if (t >= 2 || r == Region.WOODED_BADLANDS) {
            int front = -b + 2;
            for (int x = -a; x <= -a + 2; x++)
                for (int z = -b; z <= front; z++) {
                    boolean cornerPost = (x == -a || x == -a + 2) && (z == -b || z == front);
                    int h = y + (p.mesa || style == Region.Style.CAVES ? 5 : 4);
                    if (cornerPost) p.pillar(x, y + 1, h - 1, z, t >= 4 ? p.beam : SPRUCE_FENCE);
                    if (t >= 3 && z == -b) p.pillar(x, y + 1, h - 1, z, p.wall);
                    p.at(x, h, z, t >= 3 && x == -a + 1 ? p.cloth : p.cap);
                }
        }
        if (t >= 4) {
            for (int sign : PlanBuilder.BOTH) {
                if (corner && sign > 0) continue;
                p.at(a * sign, y + 2, b, p.beam);
                p.at(a * sign, y + 3, b, t == 5 ? SEA_LANTERN : LANTERN);
            }
        }
    }
}
