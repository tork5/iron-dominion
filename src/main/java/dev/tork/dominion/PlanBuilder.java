package dev.tork.dominion;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.*;

/** Construction primitives in local space. The approach is always on the south (+Z) side. */
abstract class PlanBuilder {
    static final int[] BOTH = {-1, 1};
    static final Block COPPER = CUT_COPPER.waxed().oxidized();
    static final Block COPPER_STEPS = CUT_COPPER_STAIRS.waxed().oxidized();
    static final Block COPPER_LIP = CUT_COPPER_SLAB.waxed().oxidized();
    final Architecture.Design design;
    final Kind kind;
    final int tier;
    final Region region;
    final Region.Style style;
    final HouseForm form;
    final CityColor color;
    final Block beam, stone, wall, cap, stoneStep, lintel, cloth;
    final boolean starter, desert, mesa, arid, tailored;
    final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private final Map<BlockPos, Direction> glazing = new HashMap<>();

    PlanBuilder(Architecture.Design design) {
        this.design = design;
        kind = design.kind();
        tier = design.tier();
        region = design.region();
        style = region.style;
        // Apply the hand-built halls to their exact original base, not to the procedural revision.
        tailored = design.revised() && !(kind == Kind.HALL && region == Region.PLAINS && tier <= 4);
        form = design.form();
        color = CityColor.at(design.color());
        starter = tier == 1 && kind.era <= 1 && !kind.enemy();
        desert = style == Region.Style.DESERT;
        mesa = style == Region.Style.MESA;
        arid = desert || mesa;
        stone =
                desert
                        ? (tier < 3 ? SANDSTONE : CUT_SANDSTONE)
                        : mesa
                                ? (tier < 3 ? RED_SANDSTONE : CUT_RED_SANDSTONE)
                                : switch (tier) {
                                    case 1 -> COBBLESTONE;
                                    case 2 -> STONE_BRICKS;
                                    case 3 -> POLISHED_TUFF;
                                    case 4 -> TUFF_BRICKS;
                                    default -> DEEPSLATE_BRICKS;
                                };
        stoneStep =
                desert
                        ? SANDSTONE_STAIRS
                        : mesa
                                ? RED_SANDSTONE_STAIRS
                                : switch (tier) {
                                    case 1 -> COBBLESTONE_STAIRS;
                                    case 2 -> STONE_BRICK_STAIRS;
                                    case 3 -> POLISHED_TUFF_STAIRS;
                                    case 4 -> TUFF_BRICK_STAIRS;
                                    default -> DEEPSLATE_BRICK_STAIRS;
                                };
        cap =
                tailored && !arid && tier == 3 ? POLISHED_TUFF_SLAB :
                desert
                        ? SANDSTONE_SLAB
                        : mesa
                                ? RED_SANDSTONE_SLAB
                                : tier < 2
                                        ? COBBLESTONE_SLAB
                                        : tier < 4
                                                ? STONE_BRICK_SLAB
                                                : tier == 4
                                                        ? TUFF_BRICK_SLAB
                                                        : DEEPSLATE_BRICK_SLAB;
        beam =
                desert
                        ? CUT_SANDSTONE
                        : mesa ? CUT_RED_SANDSTONE : tier < 3 ? SPRUCE_LOG : STRIPPED_SPRUCE_LOG;
        wall =
                switch (style) {
                    case DESERT -> tier == 1 ? SANDSTONE : SMOOTH_SANDSTONE;
                    case MESA -> tier == 1 ? TERRACOTTA : DYED_TERRACOTTA.orange();
                    case SAVANNA ->
                            tier == 1
                                    ? SPRUCE_PLANKS
                                    : tier < 4 ? TERRACOTTA : DYED_TERRACOTTA.yellow();
                    case CAVES ->
                            tier == 1 ? COBBLESTONE : tier < 4 ? STONE_BRICKS : POLISHED_ANDESITE;
                    case MARSH -> tier == 1 ? SPRUCE_PLANKS : tier == 2 ? PACKED_MUD : MUD_BRICKS;
                    case TROPICS ->
                            tier < 3 ? SPRUCE_PLANKS : tier == 3 ? BAMBOO_PLANKS : BAMBOO_MOSAIC;
                    case NORTH, ALPINE ->
                            tier < 3 ? SPRUCE_PLANKS : tier == 3 ? STRIPPED_SPRUCE_LOG : CALCITE;
                    case GARDEN ->
                            tier < 2
                                    ? SPRUCE_PLANKS
                                    : tier < 4 ? DYED_TERRACOTTA.white() : SMOOTH_QUARTZ;
                    case COAST ->
                            tier < 2
                                    ? SPRUCE_PLANKS
                                    : tier < 4 ? DYED_TERRACOTTA.white() : SMOOTH_QUARTZ;
                    default ->
                            tier == 1
                                    ? SPRUCE_PLANKS
                                    : tier == 2
                                            ? STRIPPED_SPRUCE_LOG
                                            : tier == 3
                                                    ? (tailored ? POLISHED_DIORITE : DYED_TERRACOTTA.white())
                                                    : tier == 4 ? CALCITE : SMOOTH_QUARTZ;
                };
        lintel = arid ? beam : SPRUCE_PLANKS;
        cloth = color.wool();
    }

    abstract void draw();

    final List<Architecture.Voxel> bake() {
        draw();
        // Window positioning is verified after placing fireplaces, pillars and furniture.
        glazing.forEach(
                (p, normal) -> {
                    if (!Architecture.glass(blocks.get(p))) return;
                    BlockState inner = blocks.get(p.relative(normal.getOpposite()));
                    BlockState outer = blocks.get(p.relative(normal));
                    if (inner != null && inner.canOcclude() || outer != null && outer.canOcclude())
                        blocks.put(p, wall.defaultBlockState());
                });
        EarlyMaterials.apply(this);
        StudioEdits.apply(this);
        var result = new ArrayList<Architecture.Voxel>(blocks.size());
        for (var e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            if (Math.abs(p.getX()) > kind.r
                    || Math.abs(p.getZ()) > kind.depth()
                    || p.getY() < 0
                    || p.getY() > 20)
                throw new IllegalStateException("Plan exceeds reservation " + design + " " + p);
            result.add(new Architecture.Voxel(p, region.wood.apply(e.getValue())));
        }
        // A deterministic order is essential for interrupted builds and manual contributions.
        result.sort(
                Comparator.comparingInt((Architecture.Voxel v) -> v.offset().getY())
                        .thenComparingInt(v -> v.offset().getZ())
                        .thenComparingInt(v -> v.offset().getX()));
        return List.copyOf(result);
    }

    final void at(int x, int y, int z, BlockState state) {
        blocks.put(new BlockPos(x, y, z), state);
    }

    final void at(int x, int y, int z, Block block) {
        at(x, y, z, block.defaultBlockState());
    }

    final void clear(int x, int y, int z) {
        blocks.remove(new BlockPos(x, y, z));
    }

    final boolean has(int x, int y, int z) {
        return blocks.containsKey(new BlockPos(x, y, z));
    }

    final void box(int x1, int y1, int z1, int x2, int y2, int z2, Block b) {
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) at(x, y, z, b);
    }

    final void pillar(int x, int low, int high, int z, Block b) {
        box(x, low, z, x, high, z, b);
    }

    final void face(int x, int y, int z, Block b, Direction direction) {
        var s = b.defaultBlockState();
        at(
                x,
                y,
                z,
                s.hasProperty(HORIZONTAL_FACING)
                        ? s.setValue(HORIZONTAL_FACING, direction)
                        : s.setValue(FACING, direction));
    }

    final void log(int x, int y, int z, Block b, Direction.Axis axis) {
        var state = b.defaultBlockState();
        at(x, y, z, state.hasProperty(AXIS) ? state.setValue(AXIS, axis) : state);
    }

    final void top(int x, int y, int z, Block slab) {
        at(x, y, z, slab.defaultBlockState().setValue(SLAB_TYPE, SlabType.TOP));
    }

    final void corbel(int x, int y, int z, Block material, Direction facing) {
        at(
                x,
                y,
                z,
                material.defaultBlockState()
                        .setValue(HORIZONTAL_FACING, facing)
                        .setValue(HALF, Half.TOP));
    }

    final void window(int x, int y, int z, Direction dir) {
        at(x, y, z, GLASS_PANE);
        glazing.put(new BlockPos(x, y, z), dir);
    }

    final void light(int x, int y, int z) {
        at(x, y, z, starter ? TORCH : LANTERN);
    }

    final void hanging(int x, int y, int z) {
        at(x, y, z, LANTERN.defaultBlockState().setValue(HANGING, true));
    }

    final void depot(int x, int z) {
        face(x, 1, z, BARREL, SOUTH);
    }

    final void bush(int x, int y, int z, boolean flower) {
        var leaves = flower ? FLOWERING_AZALEA_LEAVES : OAK_LEAVES;
        at(x, y, z, leaves.defaultBlockState().setValue(PERSISTENT, true));
    }

    final void entry(int x, int z) {
        var lower = SPRUCE_DOOR.defaultBlockState().setValue(HORIZONTAL_FACING, NORTH);
        at(x, 1, z, lower);
        at(x, 2, z, lower.setValue(DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
    }

    final void bed(int x, int y, int z, Direction dir, Block type) {
        var foot =
                type.defaultBlockState()
                        .setValue(HORIZONTAL_FACING, dir)
                        .setValue(BED_PART, BedPart.FOOT);
        at(x, y, z, foot);
        at(x + dir.getStepX(), y, z + dir.getStepZ(), foot.setValue(BED_PART, BedPart.HEAD));
    }

    final Block bedding() {
        return tier == 1 ? BED.white() : BED.pick(color.dye);
    }

    final void stool(int x, int y, int z, Direction back) {
        face(x, y, z, SPRUCE_STAIRS, back);
    }

    final void table(int x, int y, int z) {
        top(x, y, z, SPRUCE_SLAB);
    }

    final void lampPost(int x, int z, int height) {
        at(x, 0, z, stone);
        pillar(x, 1, height - 1, z, arid ? stone : SPRUCE_FENCE);
        light(x, height, z);
    }

    final Block feature() {
        return tier < 3
                ? stone
                : tier == 3
                        ? CHISELED_STONE_BRICKS
                        : tier == 4 ? CHISELED_TUFF_BRICKS : CHISELED_DEEPSLATE;
    }

    final boolean cold() {
        return style == Region.Style.NORTH
                || style == Region.Style.ALPINE
                || region.name().contains("FROZEN")
                || region.name().contains("COLD")
                || region == Region.SNOWY_BEACH;
    }

    final boolean flat() {
        return arid || style == Region.Style.CAVES;
    }

    /**
     * A shallow screen along an exposed edge of a working site. The profile follows the local
     * building tradition without extending into the route, field or landing clearance.
     */
    final void windbreak(int half, int z, int y) {
        Block top = flat() || style == Region.Style.ALPINE ? cap : SPRUCE_SLAB;
        Block trim = flat() || style == Region.Style.ALPINE ? stoneStep : SPRUCE_STAIRS;
        for (int x = -half; x <= half; x++) {
            int edge = Math.abs(x), inset = half - edge;
            int rise =
                    switch (style) {
                        case DESERT -> inset == 0 ? 1 : 0; // low coping between the two piers
                        case MESA -> x < 0 ? 2 : x == 0 ? 1 : 0; // terraced windward end
                        case SAVANNA -> inset == 0 ? 0 : 1; // low, broad overhang
                        case MEADOW -> Math.min(2, inset);
                        case FOREST -> inset == 0 ? 0 : edge == 0 ? 3 : 2;
                        case GARDEN -> inset == 0 ? 2 : edge == 0 ? 2 : 1; // upturned eaves
                        case NORTH -> inset == 0 ? 1 : edge == 0 ? 4 : 2;
                        case ALPINE -> edge == 0 ? 3 : 2;
                        case COAST -> cold() ? (x < 0 ? 0 : x == 0 ? 1 : 2) : x < 0 ? 0 : 1;
                        case MARSH -> inset == 0 ? 2 : 0; // exposed pile heads
                        case TROPICS -> inset == 0 ? 1 : edge == 0 ? 3 : 1;
                        case CAVES -> inset == 0 ? 3 : edge == 0 ? 1 : 2;
                    };
            // The sill is continuous. A dark inner frame leaves light openings below the cap.
            log(x, y, z, flat() ? stone : beam, Direction.Axis.X);
            if (rise > 1) {
                Block brace = inset == 0 || x == 0 ? beam : flat() ? stone : SPRUCE_FENCE;
                pillar(x, y + 1, y + rise - 1, z, brace);
            }
            if (rise == 0) continue;
            if ((style == Region.Style.MEADOW || style == Region.Style.FOREST || cold())
                    && edge > 0
                    && inset != 0) face(x, y + rise, z, trim, x < 0 ? EAST : WEST);
            else if (style == Region.Style.GARDEN && inset == 0) top(x, y + rise, z, top);
            else at(x, y + rise, z, flat() && inset == 0 ? feature() : top);
        }
    }

    final void roof(int a, int b, int y) {
        Roof.build(this, a, b, y, false);
    }

    /** Retain the regional roof profile on a rear wing with a flush back wall. */
    final void rearRoof(int halfWidth, int halfDepth, int y, int centerZ) {
        PlanBuilder wing =
                new PlanBuilder(design) {
                    @Override
                    void draw() {
                        roof(halfWidth, halfDepth, y);
                    }
                };
        wing.draw();
        wing.blocks.forEach(
                (at, state) -> {
                    BlockPos placed = at.offset(0, 0, centerZ);
                    if (placed.getZ() < -kind.depth()) return;
                    blocks.put(placed, state);
                    if (wing.glazing.containsKey(at)) glazing.put(placed, wing.glazing.get(at));
                });
    }

    final void apartmentRoof(int a, int b, int y) {
        Roof.build(this, a, b, y, form == HouseForm.CORNER);
    }

    // Shared frame. The recessed corner is an actual break in the floor plan on both floors.
    final void shell(int a, int b, int floors, int door, boolean angle) {
        for (int x = -a; x <= a; x++)
            for (int z = -b; z <= b; z++) {
                if (angle && x > 1 && z > 1) continue;
                boolean fx = Math.abs(x) == a || angle && x == 1 && z >= 1;
                boolean fz = Math.abs(z) == b || angle && z == 1 && x >= 1;
                boolean edge = fx || fz;
                boolean corner = fx && fz;
                boolean threshold = x == door && z == b;
                boolean frontal = fz && z > 0;
                boolean timberLine =
                        corner
                                || (frontal && Math.abs(x - door) == 1 && a >= 3)
                                || fx && z == 0 && b >= 3
                                || fz && z < 0 && x == 0;
                boolean bay =
                        (fx
                                ? Math.abs(z) == 1 || b > 3 && Math.abs(z) == 2
                                : Math.abs(x) == a - 1
                                        || a > 3 && Math.abs(x) == a - 2
                                        || x == door && frontal);
                for (int floor = 0; floor < floors; floor++) {
                    int y = floor * 4;
                    if (!edge) {
                        at(x, y, z, arid && floor == 0 ? stone : SPRUCE_PLANKS);
                        continue;
                    }
                    at(x, y, z, y == 0 && !(tailored && timberLine) ? stone : beam);
                    if (threshold && floor == 0) continue;
                    if (timberLine) {
                        pillar(x, y + 1, y + 3, z, beam);
                        if (!tailored && tier >= 3 && y == 0 && corner) at(x, 1, z, stone);
                        continue;
                    }
                    Block sill =
                            arid
                                            || style == Region.Style.CAVES
                                            || style == Region.Style.ALPINE
                                            || (tier > 1 && floor == 0)
                                    ? stone
                                    : wall;
                    if (tailored && !flat() && (tier >= 3 || y > 0)) sill = wall;
                    at(x, y + 1, z, sill);
                    Direction normal = fx ? (x >= 0 ? EAST : WEST) : (z > 0 ? SOUTH : NORTH);
                    boolean glazed = bay && !(arid && x % 2 == 0 && fx && Math.abs(z) == 2);
                    if (glazed) window(x, y + 2, z, normal);
                    else at(x, y + 2, z, wall);
                    if (glazed
                            && !(tailored && floor == floors - 1 && !flat())
                            && (tier >= 3
                                    || (region == Region.BIRCH_FOREST
                                                    || style == Region.Style.TROPICS)
                                            && y == 0)) window(x, y + 3, z, normal);
                    else at(x, y + 3, z, wall);
                }
                if (fx && !fz) log(x, 4 * floors, z, beam, Direction.Axis.Z);
                else if (fz) log(x, 4 * floors, z, beam, Direction.Axis.X);
            }
        at(door, 3, b, lintel);
        entry(door, b);
        for (int x = -1; x <= 1; x++) {
            int next = door + x;
            if (tailored && kind.depth() > b + 1) at(next, 0, b+1, stone);
            else face(next, 0, b + 1, stoneStep, NORTH);
            if (kind.depth() > b + 1) face(next, 0, b + 2, stoneStep, NORTH);
        }
        if (!angle && a >= 3 && floors > 1) {
            for (int s : BOTH) {
                for (int z = 1 - b; z < b; z++) log(s * a, 4, z, beam, Direction.Axis.Z);
                for (int x = 1 - a; x < a; x++) log(x, 4, s * b, beam, Direction.Axis.X);
            }
        }
        if (tailored) portico(a, b, door, angle, floors > 1);
        else porch(a, b, door, angle);
        // Keep a continuous walkable path even where the facade has a deep canopy.
        for (int z = b + 1; z <= kind.depth(); z++) {
            clear(door, 1, z);
            clear(door, 2, z);
        }
    }

    /** One stone landing with a single leading stair, framed by a pair of through-posts. */
    private void portico(int a, int b, int door, boolean angle, boolean upper) {
        boolean hall=kind==Kind.HALL;
        boolean veranda=hall || style==Region.Style.COAST || style==Region.Style.TROPICS ||
                style==Region.Style.MARSH || style==Region.Style.SAVANNA;
        int span=angle?2:Math.min(a-Math.abs(door),veranda || upper ? a : 2);
        int face=b+1;
        int end=hall?b+2:face;
        int approach=Math.min(kind.depth(),b+2);
        Block brace=flat()? beam : tier <= 2 ? SPRUCE_FENCE : beam;
        for(int dx=-span;dx<=span;dx++){
            int x=door+dx, d=Math.abs(dx);
            for(int z=face;z<=end;z++){
                if(z==approach && d<=1) face(x,0,z,stoneStep,NORTH);
                else at(x,0,z,d==span && z==end && tier>=3?beam:stone);
                if(upper){
                    at(x,4,z,flat()?stone:SPRUCE_PLANKS);
                    if(z==end) {
                        if(d==span) pillar(x,5,7,z,beam);
                        else at(x,5,z,flat()?cap:SPRUCE_FENCE);
                        if(tier>=4 && d==span-1 && span>=3) {
                            at(x,5,z,beam);
                            light(x,6,z);
                        }
                    }
                } else if(flat()) {
                    top(x,3,z,cap);
                    if(d==span-1 && span>=2)corbel(x,3,z,stoneStep,dx<0?WEST:EAST);
                } else {
                    // A half-block lift at each shoulder, with a thin lip at the edge.
                    if(d==span)at(x,3,z,SPRUCE_SLAB);
                    else if(d==span-1 || (!hall && span<=2)) top(x,3,z,SPRUCE_SLAB);
                    else at(x,4,z,SPRUCE_SLAB);
                }
            }
            if(d==span){
                pillar(x,1,upper?3:2,end,brace);
                if(hall && end>face && !upper)at(x,1,face,SPRUCE_FENCE);
            } else if(d>1 && (tier>=2 || style==Region.Style.MARSH)){
                at(x,1,end,flat()?cap:SPRUCE_FENCE);
            }
            if(upper && d==span-1 && span>1)corbel(x,3,end,flat()?stoneStep:SPRUCE_STAIRS,dx<0?WEST:EAST);
        }
        // Keep both the night route and the headroom of the stairs unobstructed.
        if (span>1 && !upper && !hall && !flat() && end==face)
            top(door,3,face,SPRUCE_SLAB);
        if(tier>=3) at(door,3,b,cloth);
    }

    /** Street furniture sits clear of the steps, the corners carry the overhanging floor. */
    private void bayDetails(int a,int b,int height,int door,boolean angle){
        for(int s:BOTH){
            if(angle && s>0) continue;
            int x=a*s,z=b+1;
            if(kind!=Kind.HALL && !has(x,2,z)){
                at(x,0,z,stone);
                at(x,1,z,flat()?stone:beam);
                light(x,2,z);
            }
            if(tier>=3){
                int outer=x+s;
                for(int wallZ:new int[]{b,-b}){
                    at(outer,0,wallZ,beam);
                    pillar(outer,1,2,wallZ,beam);
                    corbel(outer,3,wallZ,flat()?stoneStep:SPRUCE_STAIRS,s<0?EAST:WEST);
                }
                if(height>=8) {
                    for(int zz=-b;zz<=b;zz++){
                        if(zz==-b || zz==b || tier>=4 && zz==0)at(outer,4,zz,stone);
                        else top(outer,4,zz,cap);
                    }
                }
            }
            if(tier>=2 && a>=3) {
                at(x,0,-b-1,stone);
                at(x,1,-b-1,tier==2?cap:beam);
                at(x-s,0,-b-1,stone);
                if(tier>=3)bush(x-s,1,-b-1,tier>=4 && !cold());
                else at(x-s,1,-b-1,cap);
                if(tier>=4)light(x,2,-b-1);
            }
        }
        if(height<8 || kind==Kind.HALL)return;
        // The gallery is reachable, not just a rail in front of a window.
        if(kind==Kind.HOME){
            var lower=SPRUCE_DOOR.defaultBlockState().setValue(HORIZONTAL_FACING,NORTH);
            for(int s:BOTH)pillar(door+s,5,7,b-1,beam);
            at(door,5,b-1,lower);
            at(door,6,b-1,lower.setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.UPPER));
            at(door,7,b-1,lintel);
            clear(door,5,b);
            clear(door,6,b);
            at(door,7,b,cloth);
        }
        if(angle)return;
        for(int s:BOTH){
            if(!has(a*s,8,b+1) && !has(a*s,7,b+1))continue;
            corbel((a-1)*s,7,b+1,flat()?stoneStep:SPRUCE_STAIRS,s<0?WEST:EAST);
        }
    }

    private void porch(int a, int b, int door, boolean angle) {
        int z = b + 1;
        int extension = kind.depth() > z && kind == Kind.HALL ? 1 : 0;
        int span =
                angle
                        ? 1
                        : Math.min(
                                a,
                                style == Region.Style.SAVANNA
                                                || style == Region.Style.COAST
                                                || style == Region.Style.TROPICS
                                                || kind == Kind.HALL
                                        ? a
                                        : (tier >= 3 ? 2 : 1));
        if (style == Region.Style.MARSH) span = angle ? 1 : a;
        Block post =
                arid
                        ? stone
                        : style == Region.Style.CAVES
                                ? COBBLESTONE_WALL
                                : tier < 3 ? SPRUCE_FENCE : beam;
        Block lip = arid ? cap : SPRUCE_SLAB;
        int front = z + extension;
        for (int x = door - span; x <= door + span; x++) {
            for (int d = z; d <= front; d++) {
                if (Math.abs(x - door) > 1) at(x, 0, d, arid ? stone : SPRUCE_PLANKS);
                if (arid || style == Region.Style.CAVES) at(x, 3, d, lip);
                else if (style == Region.Style.GARDEN
                        && region == Region.CHERRY_GROVE
                        && Math.abs(x - door) == span) top(x, 3, d, lip);
                else top(x, 3, d, SPRUCE_SLAB);
            }
            if (Math.abs(x - door) == span) {
                at(x, 0, front, stone);
                pillar(x, 1, 2, front, post);
                at(x, 3, front, lintel);
            } else if (Math.abs(x - door) > 1 && (tier > 1 || style == Region.Style.MARSH)) {
                at(x, 1, front, arid ? cap : SPRUCE_FENCE);
            }
        }
        if (arid) {
            for (int s : BOTH) corbel(door + s, 3, front, stoneStep, s > 0 ? EAST : WEST);
        } else if (style == Region.Style.FOREST || style == Region.Style.NORTH) {
            for (int s : BOTH) corbel(door + s, 3, front, SPRUCE_STAIRS, s > 0 ? EAST : WEST);
        }
        if (tier >= 2 && span >= 2) {
            for (int s : BOTH) {
                int x = door + s * (span - 1);
                at(x, 3, front, lintel);
                hanging(x, 2, front);
            }
        }
        if (tier >= 3) at(door, 3, b, cloth);
        if (tier >= 4) at(door, 3, front, feature());
        if (tier == 5) at(door, 3, front, SEA_LANTERN);
    }

    /** Street level silhouettes change before the building grows another storey. */
    final void frontage(int a, int b, int height, int door, boolean angle) {
        if(tailored) {
            bayDetails(a,b,height,door,angle);
            return;
        }
        for (int s : BOTH) {
            if (angle && s > 0) continue;
            int x = a * s, z = b + 1;
            if (tier == 1 && kind != Kind.HALL) {
                if (!has(x, 1, z)) {
                    at(x, 0, z, stone);
                    at(x, 1, z, SPRUCE_FENCE);
                    light(x, 2, z);
                }
                continue;
            }
            if (!has(x, 2, z)) {
                at(x, 0, z, stone);
                at(x, 1, z, arid ? stone : beam);
                light(x, 2, z);
            }
            if (tier >= 3) {
                int xx = x + s;
                at(xx, 0, b, stone);
                pillar(xx, 1, 2, b, stone);
                corbel(xx, 3, b, stoneStep, s > 0 ? WEST : EAST);
            }
            if (tier >= 4) {
                for (int zz = -b; zz <= b; zz++) {
                    if (!angle || zz <= 0) {
                        top(x + s, 4, zz, cap);
                        if (Math.abs(zz) == b) {
                            at(x + s, 0, zz, stone);
                            pillar(x + s, 1, 3, zz, beam);
                        }
                    }
                }
            }
        }
        if (tier >= 2 && a >= 3) {
            for (int x = -a; x <= a; x++) {
                int z = -b - 1;
                if (Math.abs(x) == a) {
                    pillar(x, 0, 1, z, stone);
                    if (tier >= 4) light(x, 2, z);
                } else if (Math.abs(x) == a - 1 || tier >= 4) {
                    at(x, 0, z, stone);
                    if (tier >= 3 && Math.abs(x) == a - 1) bush(x, 1, z, tier >= 4);
                    else at(x, 1, z, cap);
                }
            }
        }
        // Roofed balconies and open galleries always have a solid connection at both ends.
        if (height >= 8 && !angle && tier >= 3) {
            int span = tier >= 4 ? a : Math.min(a, 2);
            for (int x = -span; x <= span; x++) {
                at(x, 4, b + 1, arid ? stone : SPRUCE_PLANKS);
                if (Math.abs(x) == span) {
                    at(x, 5, b + 1, beam);
                    if (tier == 5) {
                        pillar(x, 6, 7, b + 1, arid ? stone : SPRUCE_FENCE);
                    } else light(x, 6, b + 1);
                } else at(x, 5, b + 1, arid ? cap : SPRUCE_FENCE);
            }
        }
    }

    final void ladder(int x, int z, int height, Direction dir) {
        for (int y = 1; y <= height; y++) {
            var back = new BlockPos(x, y, z).relative(dir.getOpposite());
            at(back.getX(), y, back.getZ(), beam);
            face(x, y, z, LADDER, dir);
        }
    }

    /** Narrow side workshop or shaded arcade. Kept off the two central circulation aisles. */
    final void arcade(int a, int b, int side, int height, boolean rails) {
        int x = side * (a + 1);
        for (int z = -b; z <= b; z++) {
            at(x, 0, z, arid ? stone : SPRUCE_PLANKS);
            if (z == -b || z == b || z == 0) {
                pillar(x, 1, height - 1, z, arid ? beam : SPRUCE_FENCE);
                at(x, height, z, lintel);
            } else {
                top(x, height, z, arid ? cap : SPRUCE_SLAB);
                if (rails) at(x, 1, z, arid ? cap : SPRUCE_FENCE);
            }
        }
    }

    final void flue(int x, int z, int bottom, int height) {
        pillar(x, bottom, height - 1, z, tier == 1 ? stone : tier <= 3 ? BRICKS : DEEPSLATE_BRICKS);
        at(x, height, z, tier >= 3 ? CHISELED_STONE_BRICKS : stone);
        at(x, height + 1, z, tier >= 4 ? DEEPSLATE_TILE_WALL : COBBLESTONE_WALL);
    }
}
