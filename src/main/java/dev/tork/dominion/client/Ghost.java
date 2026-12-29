package dev.tork.dominion.client;

import com.mojang.blaze3d.vertex.QuadInstance;

import dev.tork.dominion.*;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import org.joml.Vector3f;

import java.util.*;

/** A textured, translucent mesh assembled from the installed resource pack's block models. */
final class Ghost {
    private Ghost() {}

    private record Face(BakedQuad quad, int color, short shade) {}

    private record Part(BlockPos offset, List<Face> faces) {}

    private record Mesh(
            Object models, List<Architecture.Voxel> plan, List<Part> parts, int alpha) {}

    private static final Map<UUID, Mesh> meshes = new HashMap<>();

    static void remove(UUID id) {
        meshes.remove(id);
    }

    static void clear() {
        meshes.clear();
    }

    private static BlockState connected(Map<BlockPos, BlockState> map, BlockPos p, BlockState s) {
        if (!(s.getBlock() instanceof CrossCollisionBlock)) return s;
        for (var dir : Direction.Plane.HORIZONTAL) {
            var n = map.get(p.relative(dir));
            var property =
                    switch (dir) {
                        case NORTH -> BlockStateProperties.NORTH;
                        case SOUTH -> BlockStateProperties.SOUTH;
                        case EAST -> BlockStateProperties.EAST;
                        default -> BlockStateProperties.WEST;
                    };
            if (s.hasProperty(property))
                s =
                        s.setValue(
                                property,
                                n != null
                                        && (n.canOcclude()
                                                || n.getBlock() instanceof CrossCollisionBlock
                                                || n.getBlock() instanceof FenceGateBlock));
        }
        return s;
    }

    private static Mesh bake(
            Minecraft mc, List<Architecture.Voxel> plan, BlockPos origin, int alpha) {
        var models = mc.getModelManager().getBlockStateModelSet();
        Map<BlockPos, BlockState> states = new HashMap<>();
        for (var v : plan) states.put(v.offset(), v.state());
        var parts = new ArrayList<Part>();
        var random = RandomSource.create(59);
        var pieces = new ArrayList<BlockStateModelPart>();
        for (var v : plan) {
            var p = v.offset();
            var state = connected(states, p, v.state());
            var at = origin.offset(p);
            if (state.is(Blocks.WATER)) {
                // Irrigation basins have a liquid surface instead of a baked block model.
                var fluid = mc.getModelManager().getFluidStateModelSet().get(state.getFluidState());
                var material = fluid.stillMaterial();
                var sprite = material.sprite();
                var info = BakedQuad.MaterialInfo.of(material, sprite.transparency(), -1, null, 0);
                int rgb =
                        fluid.tintSource() == null
                                ? 0x3f76e4
                                : fluid.tintSource().colorInWorld(state, mc.level, at);
                float y = state.getFluidState().getOwnHeight();
                var q =
                        new BakedQuad(
                                new Vector3f(0, y, 0),
                                new Vector3f(0, y, 1),
                                new Vector3f(1, y, 1),
                                new Vector3f(1, y, 0),
                                UVPair.pack(sprite.getU0(), sprite.getV0()),
                                UVPair.pack(sprite.getU0(), sprite.getV1()),
                                UVPair.pack(sprite.getU1(), sprite.getV1()),
                                UVPair.pack(sprite.getU1(), sprite.getV0()),
                                Direction.UP,
                                info);
                parts.add(
                        new Part(
                                p,
                                List.of(new Face(q, alpha << 24 | (rgb & 0xffffff), (short) 255))));
                continue;
            }
            if (state.getRenderShape() != RenderShape.MODEL) continue;
            pieces.clear();
            models.get(state).collectParts(random, pieces);
            var faces = new ArrayList<Face>();
            for (var piece : pieces) {
                for (int face = 0; face <= 6; face++) {
                    Direction d = face == 6 ? null : Direction.values()[face];
                    if (d != null) {
                        var adjacent = states.get(p.relative(d));
                        if (adjacent != null
                                && adjacent.canOcclude()
                                && adjacent.isCollisionShapeFullBlock(mc.level, at.relative(d)))
                            continue;
                    }
                    for (var q : piece.getQuads(d)) {
                        int tint = q.materialInfo().tintIndex(), rgb = 0xFFFFFF;
                        if (tint >= 0) {
                            var src = mc.getBlockColors().getTintSource(state, tint);
                            if (src != null) rgb = src.colorInWorld(state, mc.level, at);
                        }
                        int shade =
                                switch (q.direction()) {
                                    case DOWN -> 156;
                                    case NORTH, SOUTH -> 222;
                                    case EAST, WEST -> 190;
                                    default -> 255;
                                };
                        faces.add(new Face(q, alpha << 24 | (rgb & 0xFFFFFF), (short) shade));
                    }
                }
            }
            if (!faces.isEmpty()) parts.add(new Part(p, List.copyOf(faces)));
        }
        return new Mesh(models, plan, List.copyOf(parts), alpha);
    }

    static void draw(
            LevelSubmitContext context,
            UUID owner,
            Kind kind,
            BlockPos origin,
            int turn,
            int color,
            Region region,
            HouseForm form,
            int tier,
            boolean friend,
            boolean valid,
            Building site) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null
                || mc.player == null
                || mc.gui.screen() != null
                || !mc.level.isLoaded(origin)) return;
        var models = mc.getModelManager().getBlockStateModelSet();
        var plan =
                site == null
                        ? Architecture.plan(kind, tier, turn, false, color, region, form)
                        : site.plan(tier, color);
        var mesh = meshes.get(owner);
        int alpha = friend ? 103 : valid ? 123 : 94;
        if (mesh == null || mesh.models != models || mesh.plan != plan || mesh.alpha != alpha) {
            mesh = bake(mc, plan, origin, alpha);
            meshes.put(owner, mesh);
        }
        var blocks = mesh.parts;
        if (site != null) {
            var remain = new ArrayList<Part>();
            for (var part : blocks) {
                BlockPos at = origin.offset(part.offset);
                if (Construction.soft(mc.level.getBlockState(at))) remain.add(part);
            }
            blocks = remain;
        }
        var prepared = blocks;
        var camera = context.levelState().cameraRenderState.pos;
        var stack = context.poseStack();
        stack.pushPose();
        stack.translate(
                origin.getX() - camera.x,
                origin.getY() - camera.y + .006,
                origin.getZ() - camera.z);
        context.submitNodeCollector()
                .submitCustomGeometry(
                        stack,
                        RenderTypes.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS),
                        (pose, consumer) -> {
                            var instance = new QuadInstance();
                            var local = pose.copy();
                            for (var block : prepared) {
                                local.set(pose);
                                var p = block.offset;
                                local.translate(p.getX(), p.getY(), p.getZ());
                                for (var face : block.faces) {
                                    instance.setColor(face.color);
                                    instance.setBrightness(face.shade);
                                    consumer.putBakedQuad(local, face.quad, instance);
                                }
                            }
                        });
        stack.popPose();
    }
}
