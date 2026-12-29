package dev.tork.dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.tork.dominion.Armaments;
import dev.tork.dominion.FieldKit.Weapon;
import dev.tork.dominion.Motion;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * All coordinates are in the biped's own model space, one pixel = 1/16 block. Right and left hands
 * keep their natural reach as the torso turns under the head.
 */
public final class Grips {
    private Grips() {}

    private static final float RAD = (float) Math.PI / 180;
    static final float PALM = 8.2f;
    private static final Quaternionf BASIS =
            new Quaternionf().rotateX(-90 * RAD).rotateY(180 * RAD);

    private static Quaternionf orientation(ModelPart bone) {
        return new Quaternionf().rotationZYX(bone.zRot, bone.yRot, bone.xRot);
    }

    static Vector3f hand(ModelPart arm, boolean left) {
        return orientation(arm)
                .transform(new Vector3f(left ? 1 : -1, PALM, 0))
                .add(arm.x, arm.y, arm.z);
    }

    private static void reach(ModelPart arm, boolean left, float yaw, float x, float y, float z) {
        var direction = new Vector3f(x, y, z);
        var q =
                new Quaternionf()
                        .rotateY(yaw)
                        .mul(
                                new Quaternionf()
                                        .rotationTo(
                                                new Vector3f(left ? 1 : -1, PALM, 0), direction));
        var angles = q.getEulerAnglesZYX(new Vector3f());
        arm.setRotation(angles.x, angles.y, angles.z);
    }

    private static void toward(ModelPart arm, boolean left, Vector3f point) {
        reach(arm, left, 0, point.x - arm.x, point.y - arm.y, point.z - arm.z);
    }

    /**
     * The two hands are ends of rigid arms. Solve the intersection of their reach spheres after
     * subtracting the vector between grip and support. This keeps the supporting hand on the stock
     * or string instead of pointing at a spot beyond the sleeve.
     */
    private static void together(ModelPart r, ModelPart l, Vector3f span, float strength) {
        var from = new Vector3f(r.x, r.y, r.z);
        var normal = new Vector3f(l.x, l.y, l.z).sub(from).sub(span);
        float spacing = normal.length();
        var primary = hand(r, false);
        if (spacing > .001f) {
            normal.div(spacing);
            var center = new Vector3f(from).fma(spacing * .5f, normal);
            var radial = new Vector3f(primary).sub(center);
            radial.fma(-radial.dot(normal), normal);
            float reach2 = PALM * PALM + 1 - spacing * spacing * .25f;
            if (radial.lengthSquared() > .0001f && reach2 > 0) {
                var point = radial.normalize((float) Math.sqrt(reach2)).add(center);
                // Allow play inside the palm so the stock clears the cheek and breastplate.
                primary.lerp(point, .61f * strength);
                toward(r, false, primary);
            }
        }
        var rest = new Vector3f(l.x + 1, l.y + PALM, l.z);
        toward(l, true, rest.lerp(hand(r, false).add(span), strength));
    }

    private static float smooth(float u) {
        u = Math.clamp(u, 0f, 1f);
        return u * u * (3 - 2 * u);
    }

    private static float blend(float a, float b, float f) {
        return a + (b - a) * f;
    }

    /** Wind up outside the helmet, accelerate through contact, swing past it, then recover. */
    private record Frame(
            Weapon weapon,
            Motion action,
            float age,
            boolean guarding,
            boolean isUsingItem,
            float walkAnimationPos,
            float walkAnimationSpeed,
            boolean npc,
            boolean standard) {
        Frame(CitizenRenderer.State s) {
            this(
                    s.kit.weapon(),
                    s.action,
                    s.age,
                    s.guarding,
                    s.isUsingItem,
                    s.walkAnimationPos,
                    s.walkAnimationSpeed,
                    true,
                    standardItem(s.rightHandItemStack));
        }
    }

    private record Arc(float draw, float strike, float follow, float resting) {
        float key(float atRest, float windup, float hit, float finish) {
            return blend(
                    blend(blend(blend(atRest, windup, draw), hit, strike), finish, follow),
                    atRest,
                    resting);
        }

        static Arc sample(Frame s) {
            var action = Motion.combat(s.weapon);
            if (action == Motion.STILL || s.action != action || s.age >= action.duration)
                return new Arc(0, 0, 0, 0);
            float first = s.age / action.impact;
            float last = (s.age - action.impact) / (action.duration - action.impact);
            return new Arc(
                    smooth(first / .51f),
                    smooth((first - .49f) / .51f),
                    smooth(last / .31f),
                    smooth((last - .24f) / .76f));
        }
    }

    private static boolean standardItem(ItemStack stack) {
        return stack != null
                && !stack.isEmpty()
                && BuiltInRegistries.ITEM
                        .getKey(stack.getItem())
                        .getNamespace()
                        .equals("minecraft");
    }

    private static boolean oneHanded(Frame frame) {
        return frame.standard && (frame.weapon == Weapon.AXE || frame.weapon == Weapon.MAUL);
    }

    private static void shoulders(HumanoidModel<?> m, float yaw, float lean) {
        float x = (float) Math.cos(yaw) * 5, z = (float) Math.sin(yaw) * 5;
        m.body.yRot = yaw;
        if (Math.abs(lean * .094f) > Math.abs(m.body.xRot)) m.body.xRot = -lean * .094f;
        m.rightArm.setPos(-x, 2, z);
        m.leftArm.setPos(x, 2, -z);
    }

    static void settle(HumanoidModel<CitizenRenderer.State> model, CitizenRenderer.State state) {
        if (!state.hauling) settle(model, new Frame(state));
    }

    private static void settle(HumanoidModel<?> model, Frame s) {
        Weapon weapon = s.weapon;
        if (weapon == Weapon.EMPTY) return;
        if (weapon == Weapon.GUN) {
            serviceWeapon(model, s);
            return;
        }
        if (weapon == Weapon.BOW) {
            bow(model, s);
            return;
        }
        if (weapon == Weapon.CROSSBOW) {
            crossbow(model, s);
            return;
        }
        var a = Arc.sample(s);
        float walk =
                (float) Math.sin(s.walkAnimationPos * .67)
                        * s.walkAnimationSpeed
                        * .73f
                        * a.key(1, 0, 0, .2f);
        var r = model.rightArm;
        var l = model.leftArm;
        // Short vanilla tools have room for one hand. Don't put the supporting
        // hand on the cutting edge of an axe or inside the head of the mace.
        if (oneHanded(s)) {
            float turn = a.key(.04f, .37f, -.41f, -.55f);
            shoulders(model, turn, a.key(0, .35f, -2.16f, -.78f));
            reach(
                    r,
                    false,
                    0,
                    a.key(-1.85f, -7.12f, .8f, 2.1f),
                    a.key(5.41f, -2.8f, 1.01f, 5.62f) + walk,
                    a.key(-5.71f, -6.8f, -8.71f, -6.67f));
            reach(
                    l,
                    true,
                    0,
                    a.key(1.0f, -1.7f, 3.8f, 4.21f),
                    a.key(7.5f, 4.61f, 6.41f, 6.74f) - walk * .57f,
                    a.key(-2.01f, -5.7f, -3.3f, -3.6f));
            return;
        }
        if (weapon.shield()) {
            boolean heavy = weapon == Weapon.BRANDSWORD;
            float yaw = a.key(0, .29f, -.41f, -.52f);
            shoulders(model, yaw, a.key(0, .23f, -2.16f, -.76f));
            // Look over the guard as the blade goes past the visor, then follow
            // the target again at contact. Keep full head motion while walking.
            if (s.npc && model.head.xRot > 0 && s.action == Motion.combat(weapon)) {
                float first = s.age / s.action.impact;
                model.head.xRot *=
                        1 - .64f * smooth(first / .21f) * (1 - smooth((first - .59f) / .34f));
            }
            // The arm goes out to the sword side. The blade never passes behind the head.
            reach(
                    r,
                    false,
                    0,
                    a.key(-1.5f, heavy ? -7.88f : -6.66f, .69f, 2.37f),
                    a.key(4.35f, heavy ? -1.42f : 1, 1.3f, 5.11f) + walk,
                    a.key(-7.3f, heavy ? -7.5f : -6.1f, -8.72f, -7.52f));
            if (s.guarding) {
                reach(l, true, 0, -4.18f, 1.6f, -7.8f);
                reach(r, false, 0, -3.12f, 4.76f, -6.67f);
            } else {
                reach(
                        l,
                        true,
                        0,
                        a.key(1.02f, 2.38f, 3.83f, 3.71f),
                        a.key(6.18f, 4.61f, 6.41f, 6.74f) - walk * .57f,
                        -5.66f);
            }
            return;
        }
        if (weapon == Weapon.PIKE) {
            float yaw = a.key(.08f, 1.09f, 1.32f, 1.19f);
            shoulders(model, yaw, a.key(0, 1.82f, -2.89f, -1.23f));
            reach(
                    r,
                    false,
                    yaw,
                    a.key(1.35f, .86f, 1.58f, 1.17f),
                    a.key(6.6f, 5.18f, 3.64f, 4.58f) + walk,
                    a.key(-5.01f, -6.02f, -7.43f, -6.67f));
            reach(
                    l,
                    true,
                    yaw,
                    a.key(-1.46f, .28f, -.11f, -.52f),
                    a.key(2.16f, 4.42f, 3.22f, 4.14f) + walk,
                    a.key(-7.93f, -6.74f, -7.66f, -7.17f));
        } else if (weapon == Weapon.AXE || weapon == Weapon.MAUL) {
            boolean axe = weapon == Weapon.AXE;
            float yaw = a.key(.12f, .44f, .91f, 1.09f);
            shoulders(model, yaw, a.key(0, -.24f, -2.12f, -.76f));
            reach(
                    r,
                    false,
                    yaw,
                    a.key(1.69f, 5.14f, 3.5f, 3.81f),
                    a.key(5.96f, 2.18f, 1.72f, 2.44f) + walk,
                    a.key(-5.78f, -6.83f, -7.06f, -6.67f));
            reach(
                    l,
                    true,
                    yaw,
                    a.key(-1.26f, -1.7f, .09f, -.04f),
                    a.key(2.92f, axe ? -3.18f : -3.35f, 3.01f, 6.41f) + walk,
                    a.key(-7.67f, axe ? -7.55f : -9.13f, -7.98f, -5.81f));
        }
    }

    private static float shouldered(Frame s) {
        return s.action == Motion.FIRE ? smooth(s.age / 3.5f) * (1 - smooth((s.age - 7) / 5)) : 0;
    }

    private static float recoil(Frame s) {
        return s.action == Motion.FIRE
                ? smooth((s.age - 4) / 1.5f) * (1 - smooth((s.age - 5.5f) / 3))
                : 0;
    }

    private static Quaternionf serviceAngle(HumanoidModel<?> m, Frame s) {
        float up = shouldered(s);
        return new Quaternionf()
                .rotateY(blend(-.72f, -.20f, up))
                .rotateX(blend(.19f, Math.clamp(m.head.xRot, -.39f, .39f), up) - .082f * recoil(s))
                .rotateZ(180 * RAD);
    }

    private static void serviceWeapon(HumanoidModel<?> m, Frame s) {
        float up = shouldered(s);
        float pitch = Math.clamp(m.head.xRot, -.46f, .55f);
        shoulders(m, blend(.34f, .79f, up), .96f + .38f * up);
        var r = m.rightArm;
        r.x -= .94f * up;
        float down = Math.max(0, pitch);
        r.z -= 2.38f * down;
        m.leftArm.z -= 1.32f * down;
        reach(
                r,
                false,
                0,
                -1.82f - 3.48f * up,
                blend(4.96f, 3.85f + pitch * 2.35f, up),
                -7.45f + .55f * recoil(s));
        var point = serviceAngle(m, s).transform(new Vector3f(-1.48f, 1.69f, -6.88f)).mul(.87f);
        m.leftArm.z -= 1.12f;
        together(r, m.leftArm, point, 1);
    }

    static int bowStage(float age) {
        return Math.clamp(Math.round(age * 9 / Motion.DRAW.impact), 0, 9);
    }

    private static float draw(Frame s) {
        return Math.clamp(s.age / Motion.DRAW.impact, 0f, 1f);
    }

    private static float raising(Frame s) {
        if (s.action != Motion.DRAW) return 0;
        return smooth(s.age / 3.15f)
                * (1
                        - smooth(
                                (s.age - Motion.DRAW.impact)
                                        / (Motion.DRAW.duration - Motion.DRAW.impact)));
    }

    private static Quaternionf bowAngle(HumanoidModel<?> m, Frame s) {
        float up = raising(s);
        float yaw = Math.clamp(m.head.yRot, -.62f, .62f);
        // In the carry pose the curved limbs face out, with the string between
        // the grip and the tunic. Pivot about the same grip when taking aim.
        if (s.npc)
            return new Quaternionf()
                    .rotateY(blend(96 * RAD, yaw, smooth(up / .56f)))
                    .rotateX(
                            Math.clamp(m.head.xRot, -.60f, .68f) * smooth((up - .76f) / .24f)
                                    + .122f * (float) Math.sin(Math.PI * up))
                    .rotateZ((180 - up * 35 * smooth((Math.abs(m.head.xRot) - .10f) / .47f)) * RAD);
        return new Quaternionf()
                .rotateY(blend(-.65f, yaw, up))
                .rotateX(blend(-.07f, Math.clamp(m.head.xRot, -.6f, .68f), up))
                .rotateZ((148 - 4 * (1 - up)) * RAD);
    }

    private static void bow(HumanoidModel<?> m, Frame s) {
        float up = raising(s), pull = draw(s);
        float yaw = (-.08f - .56f * pull) * up;
        shoulders(m, yaw, -.66f * up);
        var r = m.rightArm;
        var l = m.leftArm;
        // Front hand leads. The other hand follows the actual string, including the release.
        float aim = Math.clamp(m.head.xRot, -.60f, .68f);
        float h = Math.clamp(m.head.yRot, -.6f, .6f);
        // Keep the upper limb outside the visor until the bow has turned forward.
        float clearance =
                s.npc
                        ? 3.2f * (float) Math.sin(Math.PI * up) * (1 - smooth((up - .23f) / .46f))
                        : 0;
        reach(
                r,
                false,
                0,
                blend(s.standard ? -5.7f : s.npc ? -3.2f : -2.46f, 4.77f - 2.67f * pull - h * 5, up)
                        - clearance,
                blend(s.npc ? 6.53f : 7.01f, -.29f + aim * 7.2f, up),
                blend(s.npc ? -6.03f : -3.9f, -7.52f, up));
        r.z -= (2.04f + 1.74f * Math.abs(aim) * (1 - pull)) * up;
        if (s.npc) r.z -= 1.24f * (float) Math.sin(Math.PI * up) + .28f * pull * up;
        if (up < .002f) return;
        float release = smooth((s.age - Motion.DRAW.impact) / 2.86f);
        var nock =
                bowAngle(m, s)
                        .transform(
                                new Vector3f(
                                        -.51f,
                                        .12f,
                                        s.standard ? 5.85f + pull * 2.35f : 2.55f + pull * 5.45f))
                        .mul(.91f);
        nock.add(1.75f * release, 1.32f * release, 1.6f * release);
        together(r, l, nock, up);
    }

    private static float winding(Frame s) {
        return s.action == Motion.CRANK ? smooth(s.age / 5f) * (1 - smooth((s.age - 19) / 8f)) : 0;
    }

    private static Quaternionf bowgunAngle(HumanoidModel<?> m, Frame s) {
        float aim =
                s.action == Motion.CRANK
                        ? smooth((s.age - 21) / 6f) * (1 - smooth((s.age - 30) / 10f))
                        : 0;
        float yaw = blend(-.28f, Math.clamp(m.head.yRot, -.6f, .6f), aim);
        return new Quaternionf()
                .rotateY(yaw)
                .rotateX(blend(.12f + .21f * winding(s), m.head.xRot * .85f, aim))
                .rotateZ(180 * RAD);
    }

    private static void crossbow(HumanoidModel<?> m, Frame s) {
        float crank = winding(s);
        float aim =
                s.action == Motion.CRANK
                        ? smooth((s.age - 20) / 7f) * (1 - smooth((s.age - 30) / 10f))
                        : 0;
        var r = m.rightArm;
        var l = m.leftArm;
        shoulders(m, .21f - .11f * crank + .065f * aim, -1.07f - .8f * aim);
        reach(
                r,
                false,
                0,
                2.31f + 1.14f * crank - aim * Math.clamp(m.head.yRot, -.5f, .5f) * 6,
                blend(3.67f + 1.63f * crank, 1.11f + m.head.xRot * 5.36f, aim),
                -7.46f);
        r.z -= 1.17f + .85f * aim;
        l.z -= 1.25f + 1.1f * aim;
        float slide = crank * smooth((s.age - 3) / 17f);
        var point =
                bowgunAngle(m, s)
                        .transform(
                                new Vector3f(
                                        -1.94f - .5f * crank,
                                        -1.01f + 2.01f * crank,
                                        -3.95f + 5.04f * slide))
                        .mul(.87f);
        together(r, l, point, 1);
    }

    private static Quaternionf sword(Frame s) {
        // The grip stays centred on the fist, guard above the knuckles. The shoulder
        // leads each cut, then the wrist turns the blade through the forward arc.
        var motion = Motion.combat(s.weapon);
        float pitch = 0, turn = 0, roll = -16;
        if (!s.guarding && s.action == motion && s.age < motion.duration) {
            float lead = s.age / motion.impact;
            float after = (s.age - motion.impact) / (motion.duration - motion.impact);
            float wind = smooth(lead / .54f) * (1 - smooth((lead - .54f) / .27f));
            float hit = smooth((lead - .825f) / .22f);
            float follow = smooth((after - .04f) / .27f);
            float home = smooth((after - .30f) / .70f);
            pitch = 5 * wind + (90 * hit + 33 * follow) * (1 - home);
            turn = (s.weapon == Weapon.SABRE ? -26 : -19) * hit * (1 - home);
            roll = blend(Arc.sample(s).key(-16, -36, -22, -16), 60, hit * (1 - home));
        }
        var blade =
                new Quaternionf()
                        .rotateY(turn * RAD)
                        .rotateX((pitch - 180) * RAD)
                        .rotateY(roll * RAD);
        if (s.weapon != Weapon.SABRE || s.guarding) return blade;
        // A light fighter carries the sabre across the front of the chest, with
        // the point towards the far shoulder, clear of the buckler.
        float ready = 1;
        if (s.action == motion && s.age < motion.duration) {
            float after = (s.age - motion.impact) / (motion.duration - motion.impact);
            ready = 1 - smooth(s.age / (motion.impact * .50f)) + smooth((after - .41f) / .59f);
        }
        var diagonal =
                new Quaternionf()
                        .rotateY(35 * RAD)
                        .rotateZ(61.5f * RAD)
                        .rotateX(-180 * RAD)
                        .rotateY(-14 * RAD);
        return blade.slerp(diagonal, ready);
    }

    static void item(
            CitizenRenderer.Figure fig, CitizenRenderer.State s, HumanoidArm arm, PoseStack pose) {
        if (s.isPassenger
                || s.hasPose(Pose.SLEEPING)
                || s.hauling
                || s.deathTime > 0
                || s.isVisuallySwimming) return;
        item(
                fig,
                new Frame(s),
                arm,
                pose,
                false,
                0,
                arm == HumanoidArm.LEFT ? s.leftHandItemStack : s.rightHandItemStack);
    }

    private static void item(
            HumanoidModel<?> fig,
            Frame s,
            HumanoidArm arm,
            PoseStack pose,
            boolean mirrored,
            float turn,
            ItemStack held) {
        boolean left = arm == HumanoidArm.LEFT;
        boolean secondary = left != mirrored;
        Weapon w = s.weapon;
        var bone = fig.getArm(arm);
        if (secondary && !w.shield()) return;
        if (!secondary
                && w != Weapon.GUN
                && w != Weapon.PIKE
                && w != Weapon.AXE
                && w != Weapon.MAUL
                && w != Weapon.CROSSBOW
                && w != Weapon.BOW
                && !w.shield()) return;
        Quaternionf desired;
        Quaternionf display = new Quaternionf();
        float slide = 0;
        if (secondary) {
            display.rotationXYZ(48 * RAD, -31 * RAD, 0);
            desired =
                    new Quaternionf()
                            .rotateY(
                                    s.guarding
                                            ? Math.clamp(fig.head.yRot, -.62f, .62f) * .6f
                                            : -.36f)
                            .rotateX(.12f + .29f * smooth((fig.head.xRot - .30f) / .46f))
                            .rotateZ(s.guarding ? 180 * RAD : 174 * RAD);
        } else if (w.shield() || oneHanded(s)) {
            display.rotationXYZ(14 * RAD, 27 * RAD, -13 * RAD);
            desired = sword(s);
        } else if (w == Weapon.GUN) {
            display.rotateX(5 * RAD);
            desired = serviceAngle(fig, s);
        } else if (w == Weapon.CROSSBOW) {
            display.rotateX(5 * RAD);
            desired = bowgunAngle(fig, s);
        } else if (w == Weapon.BOW) {
            if (!s.isUsingItem) display.rotationXYZ(48 * RAD, 25 * RAD, 4 * RAD);
            desired = bowAngle(fig, s);
        } else {
            display.rotateX((w == Weapon.PIKE ? 12 : 14) * RAD);
            var axis = hand(fig.getArm(arm.getOpposite()), !left).sub(hand(bone, left)).normalize();
            if (mirrored) axis.x = -axis.x;
            if (w == Weapon.PIKE) {
                desired =
                        new Quaternionf()
                                .rotationTo(0, 1, 0, axis.x, axis.y, axis.z)
                                .rotateY(19 * RAD);
                slide = Arc.sample(s).key(0, -2.32f, 12.41f, 7.28f);
            } else {
                // Orient the cutting edge along the downward arc, including through vertical.
                var across = new Vector3f(w == Weapon.MAUL ? -.79f : -.62f, -1, 0);
                across.fma(-across.dot(axis), axis).normalize();
                var normal = new Vector3f(across).cross(axis).normalize();
                desired = new Quaternionf().setFromNormalized(new Matrix3f(across, axis, normal));
                slide = Arc.sample(s).key(.75f, .15f, 2.18f, 1.56f);
            }
        }
        if (mirrored) {
            mirror(display);
            mirror(desired);
        }
        if (turn != 0) desired.premul(new Quaternionf().rotateY(turn));
        // ItemInHandLayer applies the hand basis, then the model's display transform.
        // Rotate about the palm, undoing only their rotation. Translation stays at the grip.
        var palm = orientation(bone).conjugate().mul(desired);
        if (!standardGrip(pose, held, left, w, palm, slide))
            align(pose, left, palm, display, slide);
    }

    // Vanilla equipment uses diagonal sprites or offset special models. Map the
    // handle, in the item's scaled pixel coordinates, to the same palm as our
    // 3-D equipment. This transform is local to this NPC and to this hand.
    private static boolean standardGrip(
            PoseStack pose,
            ItemStack held,
            boolean left,
            Weapon weapon,
            Quaternionf palm,
            float slide) {
        if (!standardItem(held)) return false;
        Quaternionf display = new Quaternionf(), axes = new Quaternionf();
        float x, y, z, dx, dy, dz;
        if (left) {
            if (!held.is(Items.SHIELD)) return false;
            display.rotateY(-90 * RAD);
            axes.rotateY(180 * RAD);
            dx = -10;
            dy = 6;
            dz = 12;
            x = -8;
            y = -8;
            z = -10;
        } else if (held.is(Items.BOW)) {
            display.rotationXYZ(-80 * RAD, 260 * RAD, -40 * RAD);
            axes.rotateY(-90 * RAD).rotateZ(45 * RAD);
            dx = -1;
            dy = -2;
            dz = 2.5f;
            x = -3.6f;
            y = 3.6f;
            z = 0;
        } else if (held.is(Items.CROSSBOW)) {
            display.rotationXYZ(-90 * RAD, 0, -60 * RAD);
            axes.rotateX(-90 * RAD).rotateZ(-45 * RAD);
            dx = 2;
            dy = .1f;
            dz = -3;
            x = 2.25f;
            y = -2.25f;
            z = 0;
        } else if (held.is(Items.TRIDENT)) {
            display.rotateY(60 * RAD);
            dx = 11;
            dy = 17;
            dz = -2;
            x = -8;
            y = -26;
            z = -8;
            slide = Math.min(slide, 6.30f);
        } else if (weapon == Weapon.PIKE) {
            display.rotationXYZ(5 * RAD, 270 * RAD, -40 * RAD);
            axes.rotateZ(-45 * RAD);
            dx = 0;
            dy = 2;
            dz = 2;
            x = 5.1f;
            y = -5.1f;
            z = 0;
            slide = Math.min(slide, 9.3f);
        } else if (weapon.shield() || weapon == Weapon.AXE || weapon == Weapon.MAUL) {
            display.rotationXYZ(0, -90 * RAD, 55 * RAD);
            axes.rotateZ(45 * RAD);
            dx = 0;
            dy = 4;
            dz = held.is(Items.MACE) ? 1 : .5f;
            x = y = weapon.shield() ? -4.1f : held.is(Items.MACE) ? -4.85f : -3.73f;
            z = 0;
            if (!weapon.shield()) slide = 0;
        } else return false;
        pose.translate((left ? 1 : -1) / 16f, PALM / 16f, 0);
        pose.rotate(palm);
        if (slide != 0) pose.translate(0, slide / 16f, 0);
        pose.rotate(axes);
        pose.translate(-x / 16f, -y / 16f, -z / 16f);
        pose.rotate(display.conjugate());
        pose.translate(((left ? 1 : -1) - dx) / 16f, (-2 - dy) / 16f, (10 - dz) / 16f);
        pose.rotate(new Quaternionf(BASIS).conjugate());
        return true;
    }

    private static void align(
            PoseStack pose, boolean left, Quaternionf q, Quaternionf display, float slide) {
        var inverseDisplay = new Quaternionf(BASIS).mul(display).conjugate();
        float x = (left ? 1 : -1) / 16f, y = PALM / 16f;
        pose.translate(x, y, 0);
        pose.rotate(q);
        if (slide != 0) pose.translate(0, slide / 16f, 0);
        pose.rotate(inverseDisplay);
        pose.translate(-x, -y, 0);
    }

    private static void mirror(Quaternionf q) {
        q.y = -q.y;
        q.z = -q.z;
    }

    private static boolean carryingBlade(AvatarRenderState state, HumanoidArm arm) {
        if (!canPose(state)) return false;
        return Armaments.blade(
                arm == HumanoidArm.RIGHT ? state.rightHandItemStack : state.leftHandItemStack);
    }

    private static boolean canPose(AvatarRenderState state) {
        return !state.isSpectator
                && !state.isFallFlying
                && !state.isVisuallySwimming
                && state.deathTime == 0
                && !state.hasPose(Pose.SLEEPING);
    }

    /**
     * Play the same motion for the player's own gear, keyed by use time, charge and swing. Never
     * borrow the hand holding a second item. Leave vanilla and other mods' items alone.
     */
    private static Frame held(AvatarRenderState state) {
        if (!canPose(state) || state.isPassenger) return null;
        if (!(state.mainArm == HumanoidArm.RIGHT
                        ? state.leftHandItemStack
                        : state.rightHandItemStack)
                .isEmpty()) return null;
        var stack = state.getMainHandItemStack();
        Weapon weapon = Armaments.twoHanded(stack);
        if (weapon == Weapon.EMPTY) return null;
        Motion motion = Motion.combat(weapon);
        float use = state.ticksUsingItem(state.mainArm);
        float swing =
                state.currentSwing != null
                                && state.currentSwing.hand().asArm(state.mainArm) == state.mainArm
                        ? state.swingAnimation
                        : 0;
        float age =
                switch (weapon) {
                    case BOW -> Math.min(motion.impact, use);
                    case CROSSBOW ->
                            CrossbowItem.isCharged(stack)
                                    ? motion.impact
                                    : Math.min(
                                            26,
                                            use
                                                    * 25
                                                    / Math.max(1, state.maxCrossbowChargeDuration));
                    case GUN -> use > 0 ? Math.min(use, 4) + Math.min(2.94f, (use % 12) * .38f) : 0;
                    default -> swing * motion.duration;
                };
        return new Frame(
                weapon,
                age > 0 ? motion : Motion.STILL,
                age,
                false,
                use > 0,
                state.walkAnimationPos,
                state.walkAnimationSpeed,
                false,
                false);
    }

    private static float aimTurn(Frame f, AvatarRenderState state) {
        boolean ranged = f.weapon.ranged() || f.weapon == Weapon.GUN;
        return ranged && f.action != Motion.STILL ? Math.clamp(state.yRot * RAD, -.89f, .89f) : 0;
    }

    private static void flipArms(ModelPart left, ModelPart right) {
        var tmp = left.storePose();
        left.loadPose(right.storePose());
        right.loadPose(tmp);
        left.x = -left.x;
        left.yRot = -left.yRot;
        left.zRot = -left.zRot;
        right.x = -right.x;
        right.yRot = -right.yRot;
        right.zRot = -right.zRot;
    }

    private static void rotateArm(ModelPart arm, float turn, float height) {
        arm.y += height;
        if (turn == 0) return;
        var p = new Vector3f(arm.x, 0, arm.z).rotateY(turn);
        arm.x = p.x;
        arm.z = p.z;
        var angles =
                new Quaternionf()
                        .rotateY(turn)
                        .mul(orientation(arm))
                        .getEulerAnglesZYX(new Vector3f());
        arm.setRotation(angles.x, angles.y, angles.z);
    }

    public static void player(PlayerModel player, AvatarRenderState state) {
        var f = held(state);
        if (f == null) {
            playerArm(player, state, HumanoidArm.RIGHT);
            playerArm(player, state, HumanoidArm.LEFT);
            return;
        }
        boolean mirrored = state.mainArm == HumanoidArm.LEFT;
        float gaze = player.head.yRot;
        float turn = aimTurn(f, state);
        float crouch = player.body.y;
        player.head.yRot = 0;
        if (mirrored) flipArms(player.leftArm, player.rightArm);
        settle(player, f);
        if (mirrored) {
            flipArms(player.leftArm, player.rightArm);
            player.body.yRot = -player.body.yRot;
        }
        player.head.yRot = gaze;
        player.body.yRot += turn;
        rotateArm(player.leftArm, turn, crouch);
        rotateArm(player.rightArm, turn, crouch);
        if (!state.isCrouching) CitizenPose.waist(player, state);
    }

    private static void playerArm(PlayerModel player, AvatarRenderState state, HumanoidArm arm) {
        if (!carryingBlade(state, arm)) return;
        if (state.isUsingItem
                && state.useItemHand.asArm(state.mainArm) != arm
                && state.getArmPose(arm.getOpposite()).isTwoHanded()) return;
        boolean left = arm == HumanoidArm.LEFT;
        float side = left ? 1 : -1;
        var bone = player.getArm(arm);
        float swing =
                state.currentSwing != null && state.currentSwing.hand().asArm(state.mainArm) == arm
                        ? state.swingAnimation
                        : 0;
        var a =
                new Arc(
                        smooth(swing / .22f),
                        smooth((swing - .20f) / .30f),
                        smooth((swing - .5f) / .19f),
                        smooth((swing - .67f) / .33f));
        float bob =
                (float) Math.sin(state.walkAnimationPos * .67)
                        * state.walkAnimationSpeed
                        * .65f
                        * side;
        float guard =
                state.isUsingItem
                                && state.getArmPose(arm.getOpposite())
                                        == HumanoidModel.ArmPose.BLOCK
                        ? 1
                        : 0;
        float pitch = Math.clamp(player.head.xRot, -.96f, .96f);
        reach(
                bone,
                left,
                0,
                side * a.key(1.84f + guard * 1.1f, 6.6f, -.7f, -2.61f),
                a.key(
                        (state.isCrouching ? 2.45f : 4.15f) + bob,
                        -1.92f,
                        1.08f + pitch * 6,
                        5.1f + pitch),
                a.key(-7.3f, -5.43f, -8.7f, -6.2f));
    }

    public static void playerGrip(
            PlayerModel model, AvatarRenderState state, HumanoidArm arm, PoseStack pose) {
        var f = held(state);
        if (f != null && arm == state.mainArm) {
            item(model, f, arm, pose, arm == HumanoidArm.LEFT, aimTurn(f, state), ItemStack.EMPTY);
            return;
        }
        if (!carryingBlade(state, arm)) return;
        boolean left = arm == HumanoidArm.LEFT;
        float mirror = left ? -1 : 1;
        align(
                pose,
                left,
                new Quaternionf().rotateY(mirror * 26 * RAD),
                new Quaternionf().rotationXYZ(14 * RAD, 27 * mirror * RAD, -13 * mirror * RAD),
                0);
    }
}
