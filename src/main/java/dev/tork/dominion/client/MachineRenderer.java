package dev.tork.dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.tork.dominion.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;

final class MachineRenderer extends EntityRenderer<Machine, MachineRenderer.State> {
    private static final Identifier ALLY = Dominion.id("textures/entity/jade.png");
    private static final Identifier ENEMY = Dominion.id("textures/entity/ember.png");

    static final class State extends EntityRenderState {
        float yaw, turret, pitch, recoil, rotor, wheel;
        boolean enemy, interior;
    }

    private final Hull model;

    MachineRenderer(EntityRendererProvider.Context context, boolean heli) {
        super(context);
        model = new Hull(heli);
        shadowRadius = heli ? 1.32f : 1.55f;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    protected AABB getBoundingBoxForCulling(Machine mob, float partial) {
        return super.getBoundingBoxForCulling(mob, partial).inflate(3, 1, 3);
    }

    @Override
    public void extractRenderState(Machine mob, State s, float partial) {
        super.extractRenderState(mob, s, partial);
        s.yaw = mob.getYRot(partial);
        s.enemy = mob.enemy();
        s.turret = mob.turret() - s.yaw;
        s.pitch = mob.elevation();
        s.recoil = mob.recoil(partial);
        s.rotor = mob.rotation(partial);
        s.wheel = mob.wheel(partial);
        Minecraft mc = Minecraft.getInstance();
        s.interior =
                mc.player != null
                        && mc.player.getVehicle() == mob
                        && mc.options.getCameraType().isFirstPerson();
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState cam) {
        super.submit(s, pose, out, cam);
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, 180 - s.yaw);
        pose.scale(-1, -1, 1);
        out.submitModel(
                model,
                s,
                pose,
                model.renderType(s.enemy ? ENEMY : ALLY),
                s.lightCoords,
                OverlayTexture.NO_OVERLAY,
                s.outlineColor);
        pose.popPose();
    }

    static final class Hull extends EntityModel<State> {
        final boolean heli;

        Hull(boolean heli) {
            super(LayerDefinition.create(heli ? airframe() : armor(), 1024, 512).bakeRoot());
            this.heli = heli;
        }

        private static CubeListBuilder b(
                CubeListBuilder c, int mat, float x, float y, float z, float w, float h, float d) {
            return c.texOffs((mat % 4) * 256 + 2, (mat / 4) * 128 + 2).addBox(x, y, z, w, h, d);
        }

        private static CubeListBuilder part() {
            return CubeListBuilder.create();
        }

        private static MeshDefinition armor() {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            var chassis = part();
            b(chassis, 1, -14, -13, -24, 28, 9, 48);
            b(chassis, 4, -18, -16, -23, 36, 6, 48);
            b(chassis, 3, -17, -17, -17, 34, 3, 40);
            b(chassis, 2, -14, -14, -26, 28, 4, 3);
            b(chassis, 0, -13, -17.5f, 14, 26, 1, 8);
            for (int i = 0; i < 6; i++) b(chassis, 1, -12, -18, 14 + i * 1.35f, 24, .8f, .55f);
            root.addOrReplaceChild(
                    "glacis",
                    b(part(), 5, -15, -1, -5, 30, 3, 10),
                    PartPose.offsetAndRotation(0, -15.1f, -21.5f, -.41f, 0, 0));
            for (int sign : new int[] {-1, 1}) {
                float x = 16.5f * sign;
                b(chassis, 0, x - 4, -11, -24, 8, 11, 48);
                b(chassis, 1, x - 3.8f, -9, -26, 7.6f, 7, 52);
                b(chassis, 4, x - 5, -14, -26, 10, 3, 52);
                for (int i = 0; i < 5; i++) {
                    int z = -20 + 10 * i;
                    var wheel = part();
                    b(wheel, 1, -4, -4, -3, 8, 8, 6);
                    b(wheel, 1, -4, -3, -4, 8, 6, 8);
                    b(wheel, 2, -4.5f, -2.8f, -2.8f, 9, 5.6f, 5.6f);
                    b(wheel, 4, -5, -1.4f, -1.4f, 10, 2.8f, 2.8f);
                    root.addOrReplaceChild(
                            "wheel" + sign + "_" + i, wheel, PartPose.offset(x, -4.8f, z));
                    b(chassis, i == 1 ? 15 : 3, x + 4 * sign - 1, -14, z - 4.6f, 2, 6, 9.2f);
                    b(chassis, 6, x + 5 * sign - .4f, -13, z - 2, .8f, 1, 4);
                }
                b(chassis, 1, x - 2, -15, -27, 4, 4, 2);
                b(chassis, 7, x - 1.6f, -14.5f, -27.3f, 3.2f, 2.6f, .5f);
                b(chassis, 8, x - 1, -14, -27.6f, 2, 1.5f, .5f);
                b(chassis, 12, x - 1.5f, -13, 25.7f, 3, 1.5f, 1);
                b(chassis, 2, x - 3, -8, 24.5f, 6, 4, 3);
                b(chassis, 13, x - 2, -7, 27, 4, 2, 1);
            }
            root.addOrReplaceChild("chassis", chassis, PartPose.ZERO);
            var upper = part();
            b(upper, 1, -11, -2, -10, 22, 3, 20);
            b(upper, 3, -13, -7, -9, 26, 6, 15);
            b(upper, 5, -11, -8, -8, 22, 2, 14);
            b(upper, 4, -8, -6, -12, 16, 5, 4);
            b(upper, 2, -4, -7, -13, 8, 6, 5);
            b(upper, 1, -4, -8.6f, 3, 8, 2, 4);
            b(upper, 10, -3, -8.2f, 2.8f, 6, 1, .6f);
            b(upper, 0, 10, -16, 3, 1, 10, 1);
            b(upper, 6, 9.8f, -16, 2.8f, 1.4f, 1.5f, 1.4f);
            for (int i : new int[] {-1, 1}) {
                b(upper, 15, i * 13 - 1, -6, -5, 2, 4, 8);
                b(upper, 7, i * 14 - .25f, -5, -4, .5f, 2, 3);
                b(upper, 2, i * 10 - 2, -6, -11, 4, 4, 3);
                b(upper, 1, i * 10 - 1, -5, -11.8f, 2, 2, 1);
            }
            var turret = root.addOrReplaceChild("turret", upper, PartPose.offset(0, -17, -3));
            var barrel = part();
            b(barrel, 1, -2, -2, -12, 4, 4, 13);
            b(barrel, 2, -1.4f, -1.4f, -24, 2.8f, 2.8f, 14);
            b(barrel, 4, -1.65f, -1.65f, -20, 3.3f, 3.3f, 2);
            b(barrel, 0, -2.1f, -2.1f, -28, 4.2f, 4.2f, 5);
            b(barrel, 2, -2.2f, -2.2f, -28.3f, 4.4f, 4.4f, 1);
            b(barrel, 13, -1.5f, -1.5f, -28.5f, 3, 3, .4f);
            turret.addOrReplaceChild("barrel", barrel, PartPose.offset(0, -4, -12));
            return mesh;
        }

        private static MeshDefinition airframe() {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            var fuselage = part();
            b(fuselage, 1, -12, -12, -19, 24, 6, 40);
            b(fuselage, 3, -15, -16, -20, 30, 7, 40);
            b(fuselage, 4, -13, -29, 6, 26, 15, 14);
            b(fuselage, 3, -12, -32, 7, 24, 4, 10);
            b(fuselage, 3, -12, -17, -24, 24, 6, 6);
            b(fuselage, 4, -8, -16, -26, 16, 4, 3);
            b(fuselage, 7, -4, -15.5f, -26.4f, 8, 2, .8f);
            b(fuselage, 1, -4, -14, -21, 8, 6, 4);
            var canopy = part();
            b(canopy, 4, -14, -38, -14, 28, 3, 28);
            b(canopy, 5, -12, -39, -12, 24, 2, 24);
            b(canopy, 1, -3, -43, -3, 6, 5, 6);
            b(canopy, 2, -1, -45, -1, 2, 4, 2);
            b(canopy, 4, -1, -36, -20, 2, 20, 3);
            for (int i : new int[] {-1, 1}) {
                float x = i * 14;
                b(fuselage, 1, x - 1.6f, -2.5f, -23, 3.2f, 2.5f, 47);
                b(fuselage, 2, x - 1.6f, -3.6f, -25, 3.2f, 2.4f, 4);
                b(fuselage, 1, x - 1, -11, -13, 2, 9, 3);
                b(fuselage, 1, x - 1, -11, 11, 2, 9, 3);
                b(fuselage, 15, x - 1.4f, -17, -15, 2.8f, 4, 32);
                b(fuselage, 5, x - 2, -30, 3, 4, 14, 14);
                b(fuselage, 0, x - 3, -32, 6, 6, 4, 10);
                b(fuselage, 2, x - 2, -30, 16, 4, 4, 5);
                b(fuselage, 13, x - 1.4f, -29.3f, 20.7f, 2.8f, 2.5f, 1);
                b(fuselage, 7, x + i * 2 - .5f, -23, 6, 1, 1.8f, 8);
                b(fuselage, 7, x + i * 2 - .6f, -25, 9, 1.2f, 6, 2);
                b(fuselage, 4, x + i * 6 - 7, -16, 0, 14, 2, 9);
                b(fuselage, 1, x + i * 10 - 3, -14, -6, 6, 6, 17);
                for (int k = 0; k < 2; k++)
                    for (int j = 0; j < 2; j++)
                        b(
                                fuselage,
                                13,
                                x + i * 10 - 2.25f + 2.7f * k,
                                -13.6f + 2.7f * j,
                                -6.5f,
                                1.8f,
                                1.8f,
                                1);
                b(fuselage, i == 1 ? 12 : 11, x + i * 12 - 1, -17, 2, 2, 2, 3);
                b(canopy, 4, x - 1.2f, -36, -15, 2.4f, 21, 3);
                b(canopy, 4, x - 1.2f, -36, 1, 2.4f, 20, 3);
                b(canopy, 10, x - 1, -35, -12, 2, 17, 13);
                b(canopy, 9, x - .9f, -20, -12, 1.8f, 3, 13);
                b(canopy, 10, i * 6.8f - 5.8f, -35, -19, 11.6f, 18, 3);
                b(canopy, 9, i * 6.8f - 5.8f, -20, -20, 11.6f, 3, 3);
                b(canopy, 4, i * 12 - 1, -36, -19, 2, 21, 5);
                b(canopy, 5, i * 6.5f - 6, -37, -20, 12, 2, 7);
            }
            b(fuselage, 3, -7, -28, 19, 14, 11, 12);
            b(fuselage, 4, -5, -28, 28, 10, 9, 11);
            b(fuselage, 3, -3, -28, 37, 6, 7, 20);
            b(fuselage, 15, -3.3f, -28.3f, 43, 6.6f, 7.6f, 4);
            b(fuselage, 5, -2, -37, 51, 4, 18, 7);
            b(fuselage, 4, -1.8f, -42, 54, 3.6f, 9, 6);
            b(fuselage, 12, -2, -43, 55, 4, 2, 4);
            b(fuselage, 3, -14, -25, 47, 28, 2, 6);
            b(fuselage, 1, -6, -37, 54, 9, 3, 3);
            root.addOrReplaceChild("fuselage", fuselage, PartPose.ZERO);
            root.addOrReplaceChild("canopy", canopy, PartPose.ZERO);
            var rotor = part();
            b(rotor, 1, -5, -1, -5, 10, 2, 10);
            b(rotor, 2, -2, -2, -2, 4, 4, 4);
            for (int i : new int[] {-1, 1}) {
                b(rotor, 0, -2, -.55f, i * 29 - 26, 4, 1, 52);
                b(rotor, 8, -2, -.55f, i * 56 - 1, 4, 1, 2);
                b(rotor, 1, i * 29 - 26, -.5f, -2, 52, 1, 4);
                b(rotor, 8, i * 56 - 1, -.5f, -2, 2, 1, 4);
            }
            root.addOrReplaceChild("rotor", rotor, PartPose.offset(0, -45, 0));
            var tail = part();
            b(tail, 1, -1, -10, -1, 2, 20, 2);
            b(tail, 1, -1, -1, -10, 2, 2, 20);
            b(tail, 8, -1.5f, -1.5f, -1.5f, 3, 3, 3);
            root.addOrReplaceChild("tail", tail, PartPose.offset(-6, -35.5f, 55.5f));
            var chin = part();
            b(chin, 2, -3, -3, -2, 6, 6, 5);
            b(chin, 0, -1, -1, -9, 2, 2, 8);
            b(chin, 11, 1, -2, -2.4f, 1, 1, 1);
            root.addOrReplaceChild("chin", chin, PartPose.offset(0, -9, -21));
            return mesh;
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float rad = (float) Math.PI / 180;
            if (heli) {
                root().getChild("canopy").visible = !s.interior;
                root().getChild("rotor").yRot = s.rotor;
                root().getChild("tail").xRot = -s.rotor * 1.63f;
                var gun = root().getChild("chin");
                gun.xRot = s.pitch * rad;
                gun.yRot = s.turret * rad;
            } else {
                var turret = root().getChild("turret");
                turret.yRot = s.turret * rad;
                var barrel = turret.getChild("barrel");
                barrel.xRot = s.pitch * rad;
                barrel.z += s.recoil * 4;
                for (int side : new int[] {-1, 1})
                    for (int i = 0; i < 5; i++)
                        root().getChild("wheel" + side + "_" + i).xRot = s.wheel;
            }
        }
    }
}
