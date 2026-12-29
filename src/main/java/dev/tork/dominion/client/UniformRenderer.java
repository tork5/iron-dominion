package dev.tork.dominion.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;

import dev.tork.dominion.*;

import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Worn versions use the very same cuboids as the models used in the inventory. The renderer copies
 * the live biped pose, so mixed sets follow players and NPCs alike.
 */
final class UniformRenderer implements ArmorRenderer {
    private static final net.minecraft.resources.Identifier ATLAS =
            Dominion.id("textures/item/ordnance.png");
    private static final Map<String, HumanoidModel<HumanoidRenderState>> FORMS = new HashMap<>();
    private static final JsonObject CUTS = readPatterns();

    static void register() {
        ArmorRenderer.register(new UniformRenderer(), Dominion.UNIFORMS.toArray(Item[]::new));
    }

    private static JsonObject readPatterns() {
        try (var in = UniformRenderer.class.getResourceAsStream("/iron_dominion_uniforms.json")) {
            if (in == null) throw new FileNotFoundException("iron_dominion_uniforms.json");
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    static HumanoidModel<HumanoidRenderState> shape(String id) {
        return FORMS.computeIfAbsent(id, UniformRenderer::build);
    }

    private static HumanoidModel<HumanoidRenderState> build(String id) {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO)
                .addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
        root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
        for (int dir : new int[] {-1, 1}) {
            String side = dir < 0 ? "right_" : "left_";
            root.addOrReplaceChild(
                    side + "arm", CubeListBuilder.create(), PartPose.offset(5 * dir, 2, 0));
            root.addOrReplaceChild(
                    side + "leg", CubeListBuilder.create(), PartPose.offset(1.9f * dir, 12, 0));
        }
        var cubes = CUTS.getAsJsonArray(id);
        if (cubes == null || cubes.isEmpty())
            throw new IllegalStateException("Missing uniform form " + id);
        int n = 0;
        for (var value : cubes) {
            var c = value.getAsJsonArray();
            int sw = c.get(1).getAsInt();
            float w = num(c, 5), h = num(c, 6), d = num(c, 7);
            root.getChild(c.get(0).getAsString())
                    .addOrReplaceChild(
                            "piece" + n++,
                            CubeListBuilder.create()
                                    .texOffs((sw % 4) * 64, (sw / 4) * 32)
                                    .addBox(-w / 2, -h / 2, -d / 2, w, h, d),
                            PartPose.offsetAndRotation(
                                    num(c, 2),
                                    num(c, 3) + h / 2,
                                    num(c, 4),
                                    rad(c, 8),
                                    rad(c, 9),
                                    rad(c, 10)));
        }
        return new HumanoidModel<>(LayerDefinition.create(mesh, 256, 512).bakeRoot());
    }

    private static float num(JsonArray a, int i) {
        return a.get(i).getAsFloat();
    }

    private static float rad(JsonArray a, int i) {
        return (float) Math.toRadians(num(a, i));
    }

    @Override
    public void render(
            PoseStack pose,
            SubmitNodeCollector out,
            ItemStack stack,
            HumanoidRenderState state,
            EquipmentSlot slot,
            int light,
            HumanoidModel<HumanoidRenderState> parent) {
        if (!(stack.getItem() instanceof Wardrobe.Piece p) || slot != p.part.getSlot()) return;
        var model = shape(Wardrobe.id(p.style, p.finish, p.part));
        ArmorRenderer.submitTransformCopyingModel(
                parent,
                state,
                model,
                state,
                false,
                out.order(1),
                pose,
                RenderTypes.armorCutoutNoCull(ATLAS),
                light,
                OverlayTexture.NO_OVERLAY,
                -1,
                null,
                state.outlineColor);
        if (stack.hasFoil())
            ArmorRenderer.submitTransformCopyingModel(
                    parent,
                    state,
                    model,
                    state,
                    false,
                    out.order(2),
                    pose,
                    RenderTypes.trimmedArmorGlint(),
                    light,
                    OverlayTexture.NO_OVERLAY,
                    -1,
                    null,
                    0);
    }

    static final class Accessories
            extends RenderLayer<CitizenRenderer.State, CitizenRenderer.Figure> {
        Accessories(CitizenRenderer owner) {
            super(owner);
        }

        @Override
        public void submit(
                PoseStack stack,
                SubmitNodeCollector out,
                int light,
                CitizenRenderer.State s,
                float yaw,
                float pitch) {
            if (s.isInvisible) return;
            int job = s.look / 100, look = s.look % 100 % 16;
            if (look < 12 && s.headEquipment.isEmpty() && job != 2 && job != 11)
                draw("face_" + look, -1, s, stack, out, light);
            if (job == Job.FREE.outfit() && look < 12)
                draw("off_" + look + "_" + s.variant, -1, s, stack, out, light);
            if (s.kit.weapon().ranged() && s.kit.suit() != FieldKit.Suit.ARCHER)
                draw("quiver", -1, s, stack, out, light);
            if (s.kit.weapon() != FieldKit.Weapon.EMPTY)
                draw("insignia", CityColor.at(s.accent).ink, s, stack, out, light);
        }

        private void draw(
                String name,
                int color,
                CitizenRenderer.State s,
                PoseStack pose,
                SubmitNodeCollector out,
                int light) {
            ArmorRenderer.submitTransformCopyingModel(
                    getParentModel(),
                    s,
                    shape(name),
                    s,
                    false,
                    out.order(2),
                    pose,
                    RenderTypes.entityCutout(ATLAS),
                    light,
                    OverlayTexture.NO_OVERLAY,
                    color,
                    null,
                    s.outlineColor);
        }
    }
}
