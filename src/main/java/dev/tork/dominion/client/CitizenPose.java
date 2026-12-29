package dev.tork.dominion.client;

import dev.tork.dominion.*;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Pose;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Each pose is evaluated once per frame on the same skeleton as the armor. Arms aim independently,
 * but torso, head, legs and shoulders share a waist pivot.
 */
final class CitizenPose {
    private CitizenPose() {}

    private static float smooth(float x) {
        x = Math.clamp(x, 0f, 1f);
        return x * x * (3 - 2 * x);
    }

    private static float step(float a, float b, float x) {
        return smooth((x - a) / (b - a));
    }

    private static float mix(float a, float b, float f) {
        return a + (b - a) * f;
    }

    private static void arm(ModelPart b, float x, float y, float z, float strength) {
        b.xRot = mix(b.xRot, x, strength);
        b.yRot = mix(b.yRot, y, strength);
        b.zRot = mix(b.zRot, z, strength);
    }

    private static void turn(HumanoidModel<?> m, float angle) {
        m.body.yRot = angle;
        m.rightArm.z = (float) Math.sin(angle) * 5;
        m.leftArm.z = -m.rightArm.z;
        m.rightArm.x = -(float) Math.cos(angle) * 5;
        m.leftArm.x = -m.rightArm.x;
    }

    static void pose(HumanoidModel<CitizenRenderer.State> m, CitizenRenderer.State s) {
        if (s.isPassenger || s.hasPose(Pose.SLEEPING) || s.deathTime > 0 || s.isVisuallySwimming)
            return;
        animate(m, s);
        Grips.settle(m, s);
        waist(m, s);
    }

    /**
     * A default biped rotates its jacket around its collar. Re-anchor the lower edge at the hip
     * joint; lean in the direction of the action even if the ribs are turned for a thrust. Tuck the
     * tops of the legs inside the belt while shifting weight to the leading foot.
     */
    static void waist(
            HumanoidModel<?> m, net.minecraft.client.renderer.entity.state.HumanoidRenderState s) {
        var b = m.body;
        float tilt = b.xRot, yaw = b.yRot;
        if (Math.abs(tilt) + Math.abs(yaw) < .0001f) return;
        float bend = Math.clamp(tilt, -.45f, .68f);
        float weight = Math.clamp((Math.abs(bend) * 2.8f + Math.abs(yaw) * .58f), 0f, 1f);
        float hipTurn = yaw * .64f;
        float stride = 1 - Math.clamp(s.walkAnimationSpeed, 0f, 1f) * .84f;
        float forward = Math.clamp(bend * 1.35f, -.41f, .68f) * stride;
        var left = m.leftLeg;
        var right = m.rightLeg;
        left.xRot -= .59f * forward;
        right.xRot += .36f * forward;
        float hipZ = -forward * .98f;
        float hipY = 12 + .10f * weight;
        float dx = (float) Math.cos(hipTurn) * 1.9f;
        float dz = (float) Math.sin(hipTurn) * 1.9f;
        left.setPos(dx, hipY - .38f * weight, hipZ - dz);
        right.setPos(-dx, hipY - .38f * weight, hipZ + dz);
        left.yRot += hipTurn;
        right.yRot += hipTurn;
        // The leg tops overlap the belt. Small length corrections keep both soles grounded.
        sole(left, stride, weight);
        sole(right, stride, weight);
        float sin = (float) Math.sin(bend), cos = (float) Math.cos(bend);
        b.setPos(0, hipY - 12 * cos, hipZ - 12 * sin);
        var euler = new Quaternionf().rotateX(bend).rotateY(yaw).getEulerAnglesZYX(new Vector3f());
        b.setRotation(euler.x, euler.y, euler.z);
        m.head.x = b.x;
        m.head.y = b.y;
        m.head.z = b.z;
        for (var shoulder : new ModelPart[] {m.rightArm, m.leftArm}) {
            shoulder.y += hipY - 12 + 10 * (1 - cos);
            shoulder.z += hipZ - 10 * sin;
        }
    }

    private static void sole(ModelPart leg, float stride, float weight) {
        float pitch = leg.xRot;
        float bottom = 12 * (float) Math.cos(pitch) + 2 * Math.abs((float) Math.sin(pitch));
        float correction = Math.clamp((24 - leg.y) / Math.max(bottom, 1), .978f, 1.076f);
        leg.yScale = mix(1, correction, weight * stride);
    }

    private static void animate(HumanoidModel<CitizenRenderer.State> m, CitizenRenderer.State s) {
        var r = m.rightArm;
        var l = m.leftArm;
        var a = s.action;
        float age = s.age;
        if (s.hauling) {
            arm(r, -1.07f, -.26f, .08f, 1);
            arm(l, -1.07f, .26f, -.08f, 1);
            m.body.xRot = .068f;
        }
        if (s.kit.weapon().shield() && s.guarding) {
            m.body.xRot = .16f;
            m.head.xRot += .09f;
            m.leftLeg.xRot -= .18f;
            m.rightLeg.xRot += .14f;
        }
        if (s.bobber != null) {
            arm(r, -1.13f, -.04f, .04f, 1);
            arm(l, -.85f, .55f, -.14f, .8f);
        }
        if (a == Motion.STILL || age >= a.duration) return;
        float u = Math.clamp(age / a.impact, 0f, 1f);
        float retreat = step(a.impact, a.duration, age);
        float active = step(-.4f, Math.min(3.2f, a.impact * .63f), age) * (1 - retreat);
        float wind = step(.02f, .57f, u), strike = step(.53f, 1, u);
        float hit = wind * (1 - strike);
        float side = (float) Math.sin(Math.PI * step(0, a.duration, age));
        switch (a) {
            case CAST -> {
                arm(r, -1.12f - 1.42f * hit + .34f * strike, -.06f, .06f, active);
                arm(l, -.8f, .42f, -.12f, active);
                turn(m, .17f * (hit - strike) * active);
            }
            case REEL -> {
                arm(r, -1.05f - .74f * side, -.06f, .09f, active);
                arm(l, -.93f - .21f * (float) Math.sin(age), .66f, -.21f, active);
            }
            case CUT, SLASH -> {
                m.body.xRot += .21f * strike * active;
                m.rightLeg.xRot -= .20f * side;
                m.leftLeg.xRot += .17f * side;
            }
            case SCRAMBLE -> {
                turn(m, (.27f * hit - .26f * strike) * active);
                arm(r, -.94f - .67f * strike, .4f * hit - .21f * strike, .17f, active);
                arm(l, -.91f, .41f, -.06f, active);
                m.body.xRot += .16f * strike * active;
            }
            case THRUST -> {
                m.body.xRot += .24f * active * strike;
                m.leftLeg.xRot -= .13f * side;
                m.rightLeg.xRot += .24f * side;
            }
            case CLEAVE, HAMMER -> {
                m.body.xRot += active * (.32f * strike - .075f * hit);
                m.head.xRot += .12f * side;
                m.leftLeg.xRot -= .09f * side;
                m.rightLeg.xRot += .16f * side;
            }
            case CRANK -> m.head.xRot += .27f * (1 - step(.72f, .98f, u)) * active;
            case MINE, CRAFT -> {
                float clout = (a == Motion.MINE ? 1f : .74f);
                arm(
                        r,
                        -.33f - 1.26f * hit * clout - .48f * (1 - strike),
                        -.21f + .85f * hit,
                        -.08f * hit,
                        active);
                arm(l, -.71f, .28f, -.14f, active);
                m.body.xRot += active * (.34f * strike - .09f * hit);
                m.head.xRot += active * .21f;
                m.rightArm.z -= active * strike * .65f;
            }
            case CHOP -> {
                turn(m, active * (.35f * hit - .31f * strike));
                arm(
                        r,
                        -1.28f - .41f * hit,
                        .65f * hit - .27f * strike,
                        .15f * hit - .09f * strike,
                        active);
                arm(l, -.75f, .41f + .43f * hit, -.25f, active);
                m.body.xRot += active * .19f * strike;
                m.rightArm.z -= .64f * active * strike;
            }
            case HOE, PLANT, BUILD -> {
                boolean down = a != Motion.BUILD;
                float lean = down ? .51f : .19f;
                m.body.xRot += lean * side;
                m.head.xRot += side * (down ? .36f : .10f);
                if (a == Motion.PLANT) arm(r, -.37f - .51f * (1 - strike), -.22f, .13f, active);
                else
                    arm(
                            r,
                            down ? -.14f - 1.45f * hit : -1.18f + m.head.xRot * .43f - .63f * hit,
                            -.26f + hit * .78f,
                            .09f + hit * .05f,
                            active);
                arm(l, down ? -.54f : -.91f, .17f, -.19f, active);
                r.z -= strike * active * .83f;
            }
            case TRANSFER, SERVE, TREAT, WRITE -> {
                float reach =
                        a == Motion.WRITE ? .18f * (float) Math.sin(age * 1.66f) : .32f * side;
                arm(r, -.96f - reach, -.39f, .08f, active);
                arm(l, -1.11f, .43f, -.12f, active);
                m.body.xRot += active * .17f;
                m.head.xRot += active * (a == Motion.WRITE ? .43f : .2f);
                r.z -= active * strike * .7f;
            }
            default -> {}
        }
    }
}
