package dev.tork.dominion.client;

import com.google.gson.JsonParseException;

import dev.tork.dominion.Dominion;

import net.fabricmc.fabric.api.client.model.loading.v1.UnbakedModelDeserializer;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.core.Direction;

import org.joml.GeometryUtils;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Bake the continuous bevels alongside the vanilla cuboids. The same geometry is used in
 * inventories, in both hands and by inhabitants. Adjacent faces share exact vertex positions.
 */
final class ForgedModel {
    private ForgedModel() {}

    static void register() {
        UnbakedModelDeserializer.register(
                Dominion.id("forged"),
                (json, ctx) -> {
                    CuboidModel base = ctx.deserialize(json, CuboidModel.class);
                    float[][] faces = ctx.deserialize(json.get("facets"), float[][].class);
                    if (faces == null || faces.length > 2048)
                        throw new JsonParseException("Missing or excessive forging data");
                    for (var face : faces) {
                        if (face.length != 13 || face[0] < 0 || face[0] >= 64)
                            throw new JsonParseException("Invalid forging face");
                        for (int i = 1; i < 13; i++)
                            if (!Float.isFinite(face[i]) || Math.abs(face[i]) > 24)
                                throw new JsonParseException("Invalid forging point");
                    }
                    UnbakedGeometry forged =
                            (slots, baker, state, debug) -> {
                                var result = new QuadCollection.Builder();
                                if (base.geometry() != null)
                                    result.addAll(base.geometry().bake(slots, baker, state, debug));
                                var material = baker.materials().resolveSlot(slots, "forge", debug);
                                var sprite = material.sprite();
                                var shared = baker.interner();
                                var info =
                                        shared.materialInfo(
                                                BakedQuad.MaterialInfo.of(
                                                        material,
                                                        sprite.transparency(),
                                                        -1,
                                                        null,
                                                        0));
                                var transform = state.transformation().getMatrix();
                                var vertices = new Vector3fc[4];
                                var normal = new Vector3f();
                                for (var face : faces) {
                                    int shade = (int) face[0];
                                    for (int i = 0; i < 4; i++) {
                                        int j = 1 + i * 3;
                                        var pos =
                                                new Vector3f(face[j], face[j + 1], face[j + 2])
                                                        .div(16);
                                        transform.transformPosition(pos);
                                        vertices[i] = shared.vector(pos.add(.5f, .5f, .5f));
                                    }
                                    GeometryUtils.normal(
                                            vertices[0], vertices[1], vertices[2], normal);
                                    if (!normal.isFinite())
                                        throw new JsonParseException("Degenerate forging face");
                                    var direction =
                                            Direction.getApproximateNearest(
                                                    normal.x, normal.y, normal.z);
                                    float u = (shade & 3) * 64, v = (shade >> 2) * 32;
                                    float u0 = sprite.getU((u + 2) / 256),
                                            u1 = sprite.getU((u + 12) / 256);
                                    float v0 = sprite.getV((v + 2) / 512),
                                            v1 = sprite.getV((v + 29) / 512);
                                    result.addUnculledFace(
                                            new BakedQuad(
                                                    vertices[0],
                                                    vertices[1],
                                                    vertices[2],
                                                    vertices[3],
                                                    UVPair.pack(u0, v0),
                                                    UVPair.pack(u1, v0),
                                                    UVPair.pack(u1, v1),
                                                    UVPair.pack(u0, v1),
                                                    direction,
                                                    info));
                                }
                                return result.build();
                            };
                    return new CuboidModel(
                            forged,
                            base.guiLight(),
                            base.ambientOcclusion(),
                            base.transforms(),
                            base.textureSlots(),
                            base.parent());
                });
    }
}
