package dev.tork.dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.tork.dominion.*;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class CitizenRenderer
        extends HumanoidMobRenderer<Citizen, CitizenRenderer.State, CitizenRenderer.Figure> {
    private static final Identifier NPC_BOW = Dominion.id("npc_recurve");
    private static final CustomModelData[] BOW_FRAMES = new CustomModelData[10];

    static {
        for (int i = 0; i < BOW_FRAMES.length; i++)
            BOW_FRAMES[i] =
                    new CustomModelData(List.of((float) i), List.of(), List.of(), List.of());
    }

    private final ItemModelResolver items;
    private final BlockModelResolver blocks;
    private static final BlockDisplayContext DECK = BlockDisplayContext.create();

    static final class State extends HumanoidRenderState {
        int look, accent, variant;
        float lift;
        Vec3 bobber;
        BlockModelRenderState deck;
        Component alert;
        boolean guarding, aiming, hauling;
        Motion action = Motion.STILL;
        float age;
        FieldKit kit = FieldKit.CIVIL;
    }

    CitizenRenderer(EntityRendererProvider.Context context) {
        super(context, new Figure(), .39f);
        items = context.getItemModelResolver();
        blocks = context.getBlockModelResolver();
        var armor =
                net.minecraft.client.renderer.entity.ArmorModelSet.bake(
                        net.minecraft.client.model.geom.ModelLayers.PLAYER_ARMOR,
                        context.getModelSet(),
                        Plates::new);
        addLayer(
                new net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer<>(
                        this, armor, context.getEquipmentRenderer()));
        addLayer(new UniformRenderer.Accessories(this));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return Dominion.id("textures/entity/citizen/" + state.look + ".png");
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState cam) {
        super.submit(s, pose, out, cam);
        FishingLine.submit(s, pose, out);
        if (s.alert != null && !s.isInvisible) {
            out.submitNameTag(
                    pose,
                    new Vec3(0, s.boundingBoxHeight + .55, 0),
                    0,
                    s.alert,
                    false,
                    15728880,
                    cam);
        }
        if (s.lift > 0 && s.deck != null) {
            int sections = Math.max(1, (int) Math.ceil(s.lift));
            float height = s.lift / sections;
            pose.pushPose();
            pose.translate(-.415f, -s.lift, -.415f);
            pose.scale(.83f, height, .83f);
            for (int i = 0; i < sections; i++) {
                s.deck.submit(pose, out, s.lightCoords, OverlayTexture.NO_OVERLAY, 0);
                pose.translate(0, 1, 0);
            }
            pose.popPose();
        }
    }

    @Override
    public void extractRenderState(Citizen mob, State state, float partial) {
        super.extractRenderState(mob, state, partial);
        state.look = mob.appearance();
        state.lift = mob.scaffold();
        if (state.lift > 0) {
            if (state.deck == null) state.deck = new BlockModelRenderState();
            blocks.update(state.deck, Blocks.SCAFFOLDING.defaultBlockState(), DECK);
        }
        var missing = mob.missingTool();
        state.alert =
                !missing.isEmpty()
                                && !mob.isSleeping()
                                && mob.isAlive()
                                && state.distanceToCameraSq < 20 * 20
                        ? Component.literal(
                                "§6! §f"
                                        + (missing.equals("ножницы")
                                                        || missing.equals("патроны")
                                                        || missing.equals("стрелы")
                                                ? "Нужны "
                                                : missing.equals("оружие")
                                                        ? "Нужно "
                                                        : missing.equals("кирка")
                                                                        || missing.equals("удочка")
                                                                        || missing.equals("мотыга")
                                                                ? "Нужна "
                                                                : "Нужен ")
                                        + missing)
                        : null;
        int flags = mob.outfit();
        state.kit = FieldKit.fromVisual(flags);
        state.accent = (flags >> 16) & 15;
        state.variant = (flags >> 22) & 1;
        state.guarding = (flags & Citizen.BLOCK_POSE) != 0;
        state.aiming = (flags & Citizen.AIM_POSE) != 0;
        state.hauling = mob.getMainHandItem().is(net.minecraft.world.item.Items.BARREL);
        state.action = mob.action();
        state.age = mob.actionTime(partial);
        var hook = mob.hook();
        state.bobber =
                hook == null
                        ? null
                        : Vec3.atBottomCenterOf(hook.above())
                                .subtract(mob.getPosition(partial))
                                .add(0, .012 + .025 * Math.sin(.28 * (mob.tickCount + partial)), 0);
        // The entity's use-item state may arrive before its equipment when a client
        // enters tracking range. Use the same motion clock for the string and both wrists.
        // Adjust only a rendering copy, leaving equipment, drops and the player's bow alone.
        if (state.action == Motion.DRAW
                && state.age < Motion.DRAW.impact
                && mob.getMainHandItem().is(Armaments.RECURVE)) {
            var bow = mob.getMainHandItem().copy();
            bow.set(DataComponents.ITEM_MODEL, NPC_BOW);
            bow.set(DataComponents.CUSTOM_MODEL_DATA, BOW_FRAMES[Grips.bowStage(state.age)]);
            state.isUsingItem = true;
            state.aiming = true;
            state.rightArmPose = HumanoidModel.ArmPose.BOW_AND_ARROW;
            items.updateForLiving(
                    state.rightHandItemState, bow, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, mob);
        }
        var prop = mob.prop();
        if (!prop.isEmpty()
                && !state.hauling
                && !state.isPassenger
                && state.age < state.action.duration) {
            if (state.action == Motion.BUILD) {
                state.leftHandItemStack = prop;
                state.leftArmPose = HumanoidModel.ArmPose.ITEM;
                items.updateForLiving(
                        state.leftHandItemState,
                        prop,
                        ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                        mob);
            } else {
                state.rightHandItemStack = prop;
                state.rightArmPose = HumanoidModel.ArmPose.ITEM;
                items.updateForLiving(
                        state.rightHandItemState,
                        prop,
                        ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                        mob);
            }
        }
        if (!state.isPassenger
                && (state.aiming
                        || state.guarding
                        || state.action != Motion.STILL
                                && state.action == Motion.combat(state.kit.weapon())
                                && state.age < state.action.duration)) {
            // Consume the residual neck turn so that the grip axis follows the actual target.
            state.bodyRot += state.yRot;
            state.yRot = 0;
        }
        if ((state.look & 1) != 0) state.scale *= .962f;
    }

    @Override
    protected HumanoidModel.ArmPose getArmPose(Citizen mob, HumanoidArm arm) {
        int code = mob.outfit();
        if (mob.appearance() % 100 / 16 >= 3) return HumanoidModel.ArmPose.CROSSBOW_HOLD;
        if (arm != mob.getMainArm() && (code & Citizen.BLOCK_POSE) != 0)
            return HumanoidModel.ArmPose.BLOCK;
        if (arm == mob.getMainArm()) {
            if (mob.getMainHandItem().is(Armaments.WINDLASS))
                return (code & Citizen.AIM_POSE) != 0
                        ? HumanoidModel.ArmPose.CROSSBOW_CHARGE
                        : HumanoidModel.ArmPose.CROSSBOW_HOLD;
            if (mob.getMainHandItem().is(Armaments.RECURVE) && (code & Citizen.AIM_POSE) != 0)
                return HumanoidModel.ArmPose.BOW_AND_ARROW;
            if (usesSpearPose(mob.getMainHandItem(), arm, mob)) return HumanoidModel.ArmPose.SPEAR;
        }
        return mob.getItemHeldByArm(arm).isEmpty()
                ? HumanoidModel.ArmPose.EMPTY
                : HumanoidModel.ArmPose.ITEM;
    }

    static final class Plates extends HumanoidModel<State> {
        Plates(net.minecraft.client.model.geom.ModelPart root) {
            super(root);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            CitizenPose.pose(this, s);
        }
    }

    static final class Figure extends HumanoidModel<State> {
        Figure() {
            super(mesh().bakeRoot());
        }

        @Override
        public void translateToHand(
                HumanoidRenderState state,
                HumanoidArm arm,
                com.mojang.blaze3d.vertex.PoseStack pose) {
            super.translateToHand(state, arm, pose);
            if (state instanceof State s) Grips.item(this, s, arm, pose);
        }

        private static LayerDefinition mesh() {
            var mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0);
            var root = mesh.getRoot();
            var head = root.getChild("head");
            head.addOrReplaceChild(
                    "peak",
                    CubeListBuilder.create().texOffs(0, 32).addBox(-4.5f, -6.5f, -6, 9, 1, 2),
                    PartPose.ZERO);
            head.addOrReplaceChild(
                    "straw",
                    CubeListBuilder.create().texOffs(0, 48).addBox(-6.5f, -6, -6.5f, 13, 1, 13),
                    PartPose.ZERO);
            var body = root.getChild("body");
            body.addOrReplaceChild(
                    "bag",
                    CubeListBuilder.create()
                            .texOffs(64, 16)
                            .addBox(-3, 1, 2, 6, 8, 3)
                            .texOffs(64, 32)
                            .addBox(-3.3f, 1, 2.4f, 6.6f, 2, 3)
                            .texOffs(32, 42)
                            .addBox(-.6f, 2.6f, 5.1f, 1.2f, 2, .7f),
                    PartPose.ZERO);
            body.addOrReplaceChild(
                    "vest",
                    CubeListBuilder.create()
                            .texOffs(0, 42)
                            .addBox(-4, 3, -2.8f, 8, 6, 1)
                            .texOffs(96, 32)
                            .addBox(-3.5f, 6, -3.4f, 3, 3, 1)
                            .texOffs(96, 32)
                            .addBox(.5f, 6, -3.4f, 3, 3, 1)
                            .texOffs(48, 46)
                            .addBox(-1.5f, 4, -3.05f, 3, 1, .5f),
                    PartPose.ZERO);
            return LayerDefinition.create(mesh, 128, 64);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            int job = s.look / 100, gear = s.look % 100 / 16;
            boolean helmet = !s.headEquipment.isEmpty();
            head.getChild("peak").visible = !helmet && job == 11;
            head.getChild("straw").visible = !helmet && job == 2;
            hat.visible = !helmet && (job == 2 || job == 11);
            body.getChild("bag").visible = job == 3 || job == 8;
            body.getChild("vest").visible = gear >= 3 && s.chestEquipment.isEmpty();
            CitizenPose.pose(this, s);
        }
    }
}
