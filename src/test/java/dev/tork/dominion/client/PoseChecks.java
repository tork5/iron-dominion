package dev.tork.dominion.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;

import dev.tork.dominion.*;
import dev.tork.dominion.FieldKit.*;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Regression checks running against the client skeleton and the actual generated equipment files.
 */
public final class PoseChecks {
    private static final float RAD = (float) Math.PI / 180;
    private static final Map<String, Integer> errors = new TreeMap<>();
    private static final Map<String, Mesh> meshes = new TreeMap<>();
    private static int sampled, points;
    private static final Map<String, Float> supportDistances = new TreeMap<>();

    private static void support(String name, Vector3f point, Vector3f target) {
        float dist = point.distance(target);
        supportDistances.merge(name, dist, Math::max);
        if (dist > 2.05f) flag("support " + name, dist);
    }

    private static float worst, minSpread = Float.MAX_VALUE, maxSpread = 0;

    private static void flag(String key, Object detail) {
        if (errors.merge(key, 1, Integer::sum) <= 1)
            System.out.println("POSE " + key + " " + detail);
    }

    private static Vector3f vector(JsonArray a, int i) {
        return new Vector3f(
                a.get(i).getAsFloat(), a.get(i + 1).getAsFloat(), a.get(i + 2).getAsFloat());
    }

    private record Mesh(
            List<Vector3f> points, Vector3f angles, Vector3f translation, float scale) {}

    private static Mesh mesh(String file) {
        if (file.equals("tool")) {
            var marks = new ArrayList<Vector3f>();
            for (int i = -4; i <= 6; i++) marks.add(new Vector3f(i, i, 0));
            marks.add(new Vector3f(2, 7, 0));
            marks.add(new Vector3f(7, 2, 0));
            return new Mesh(marks, new Vector3f(0, -90, 55), new Vector3f(0, 4, .5f), .85f);
        }
        try (var stream =
                PoseChecks.class.getResourceAsStream(
                        "/assets/iron_dominion/models/item/" + file + ".json")) {
            JsonObject data =
                    JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                            .getAsJsonObject();
            var corners = new ArrayList<Vector3f>();
            for (var element : data.getAsJsonArray("elements")) {
                var box = element.getAsJsonObject();
                var a = vector(box.getAsJsonArray("from"), 0);
                var b = vector(box.getAsJsonArray("to"), 0);
                var center = new Vector3f(a).lerp(b, .5f);
                var q = new Quaternionf();
                if (box.has("rotation")) {
                    var rotation = box.getAsJsonObject("rotation");
                    float angle = rotation.get("angle").getAsFloat() * RAD;
                    switch (rotation.get("axis").getAsString()) {
                        case "x" -> q.rotateX(angle);
                        case "y" -> q.rotateY(angle);
                        case "z" -> q.rotateZ(angle);
                    }
                }
                for (int i = 0; i < 8; i++) {
                    var v =
                            new Vector3f(
                                    (i & 1) == 0 ? a.x : b.x,
                                    (i & 2) == 0 ? a.y : b.y,
                                    (i & 4) == 0 ? a.z : b.z);
                    corners.add(v.sub(center).rotate(q).add(center).sub(8, 8, 8));
                }
                corners.add(center.sub(8, 8, 8));
            }
            if (data.has("facets"))
                for (var e : data.getAsJsonArray("facets")) {
                    var f = e.getAsJsonArray();
                    for (int i = 1; i < 13; i += 3) corners.add(vector(f, i));
                }
            var display = data.getAsJsonObject("display");
            for (String key : List.of("gui", "fixed", "ground")) {
                var mode = display.getAsJsonObject(key);
                var rot = vector(mode.getAsJsonArray("rotation"), 0).mul(RAD);
                var q = new Quaternionf().rotateXYZ(rot.x, rot.y, rot.z);
                var tr = vector(mode.getAsJsonArray("translation"), 0);
                var scale = vector(mode.getAsJsonArray("scale"), 0);
                for (var pt : corners) {
                    var v = new Vector3f(pt).mul(scale).rotate(q).add(tr);
                    if (Math.abs(v.x) >= 8 || Math.abs(v.y) >= 8)
                        flag("cropped " + key + " " + file, v);
                }
            }
            var display3d = display.getAsJsonObject("thirdperson_righthand");
            return new Mesh(
                    corners,
                    vector(display3d.getAsJsonArray("rotation"), 0),
                    vector(display3d.getAsJsonArray("translation"), 0),
                    display3d.getAsJsonArray("scale").get(0).getAsFloat());
        } catch (Exception e) {
            throw new AssertionError(file, e);
        }
    }

    private static Matrix4f frame(ModelPart part) {
        var pose = new PoseStack();
        part.translateAndRotate(pose);
        return new Matrix4f(pose.last().pose());
    }

    private static String asset(CitizenRenderer.State s, boolean left) {
        return switch (s.kit.weapon()) {
            case GUN -> "iskra";
            case PIKE -> "diamond_pike";
            case AXE -> "diamond_battleaxe";
            case MAUL -> "diamond_warhammer";
            case BRANDSWORD -> left ? "kite_shield" : "diamond_broadsword";
            case SABRE -> left ? "buckler" : "diamond_sabre";
            case BOW -> "recurve" + (s.isUsingItem ? "_" + Grips.bowStage(s.age) : "");
            case CROSSBOW ->
                    "windlass"
                            + (s.isUsingItem ? "_" + Math.clamp((int) (s.age * 9 / 27), 0, 9) : "");
            default -> "tool";
        };
    }

    private static Matrix4f heldPose(
            CitizenRenderer.Figure fig, CitizenRenderer.State s, boolean left) {
        String name = asset(s, left);
        var mesh = meshes.computeIfAbsent(name, PoseChecks::mesh);
        var arm = left ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        float sign = left ? -1 : 1;
        PoseStack pose = new PoseStack();
        fig.translateToHand(s, arm, pose);
        var tr = mesh.translation;
        var rot = mesh.angles;
        var item =
                new Matrix4f(pose.last().pose())
                        .rotateX(-90 * RAD)
                        .rotateY(180 * RAD)
                        .translate(sign * (1 + tr.x) / 16, (2 + tr.y) / 16, (-10 + tr.z) / 16)
                        .rotateXYZ(rot.x * RAD, rot.y * sign * RAD, rot.z * sign * RAD)
                        .scale(mesh.scale / 16);
        return item;
    }

    private static void weapon(CitizenRenderer.Figure fig, CitizenRenderer.State s, boolean left) {
        String name = asset(s, left);
        var mesh = meshes.computeIfAbsent(name, PoseChecks::mesh);
        var arm = left ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        var item = heldPose(fig, s, left);
        var head = frame(fig.head).invert().mul(item);
        var chest = frame(fig.body).invert().mul(item);
        var w = s.kit.weapon();
        if (w.shield() && !left) {
            var blade = item.transformDirection(new Vector3f(0, 1, 0)).normalize();
            var against = heldPose(fig, s, true).invert().mul(item);
            for (float y = 3; y <= (w == Weapon.SABRE ? 15.49f : 19.64f); y += .3f) {
                var point =
                        against.transformPosition(
                                new Vector3f(w == Weapon.SABRE ? y * y * .0041f : 0, y, 0));
                if (Math.abs(point.x) < (w == Weapon.SABRE ? 5.5f : 6.25f)
                        && Math.abs(point.y) < (w == Weapon.SABRE ? 5.5f : 8.85f)
                        && point.z > -4.20f
                        && point.z < -1.87f) {
                    flag(
                            "shield occlusion " + name,
                            "t="
                                    + s.age
                                    + " shield point="
                                    + point
                                    + " y="
                                    + y
                                    + " guard="
                                    + s.guarding);
                    break;
                }
            }
            // A guard, a resting blade and the last upright frame of the wind-up
            // all point up through the centre of the hand. At contact the tip leads.
            if (w == Weapon.SABRE && !s.guarding && (s.action == Motion.STILL || s.age == 0)) {
                if (blade.x < .61f
                        || blade.x > .86f
                        || blade.y > -.36f
                        || blade.y < -.60f
                        || blade.z > -.37f) flag("diagonal guard " + name, "axis " + blade);
            } else if (s.guarding
                    || s.action == Motion.STILL
                    || Math.abs(s.age - s.action.impact * .82f) < .03f) {
                if (blade.y > -.99995f) flag("upright " + name, "t=" + s.age + " blade " + blade);
            } else if (Math.abs(s.age - s.action.impact) < .01f && blade.z > -.85f)
                flag("blade contact " + name, "t=" + s.age + " blade " + blade);
        }
        if (w == Weapon.BOW && s.action == Motion.STILL && !left) {
            var limb = item.transformDirection(new Vector3f(0, 1, 0)).normalize();
            var top = item.transformDirection(new Vector3f(0, 11.23f, 2.53f));
            var bottom = item.transformDirection(new Vector3f(0, -11.23f, 2.53f));
            var inner = item.transformDirection(new Vector3f(0, 0, 2.55f));
            var curve = item.transformDirection(new Vector3f(0, 5.06f, -.53f));
            if (Math.abs(limb.x) > .001f
                    || limb.y > -.99999f
                    || Math.abs(top.x - bottom.x) > .0005f
                    || Math.abs(top.x - inner.x) > .005f
                    || inner.x < .13f
                    || curve.x >= 0)
                flag(
                        "inward bowstring",
                        "axis " + limb + " ends " + top + " and " + bottom + " nock " + inner);
        }
        boolean doubleHand = w == Weapon.PIKE || w == Weapon.AXE || w == Weapon.MAUL;
        var pos = new Vector3f();
        String key = name.equals("tool") ? s.action.name() : name;
        for (var pt : mesh.points) {
            points++;
            head.transformPosition(pt, pos).mul(16);
            if (!pos.isFinite()) throw new AssertionError("bad pose matrix " + name);
            if (Math.abs(pos.x) < 4.88 && pos.y < .18 && pos.y > -8.95 && Math.abs(pos.z) < 4.88)
                flag(
                        "head " + key,
                        "t=" + s.age + " pitch=" + s.xRot + " xyz " + pos + " src " + pt);
            chest.transformPosition(pt, pos).mul(16);
            if (Math.abs(pos.x) < 4.27 && pos.y > .1 && pos.y < 11.95 && Math.abs(pos.z) < 2.57)
                flag("chest " + key, "t=" + s.age + " xyz " + pos + " src " + pt);
        }
        if (!name.equals("tool")) {
            Matrix4f inverse = item.invert();
            var grip = Grips.hand(fig.getArm(arm), left);
            var point = inverse.transformPosition(grip.div(16));
            if (Math.hypot(point.x, point.z) > .02 || (!doubleHand && Math.abs(point.y) > .02))
                flag("grip " + name, "t=" + s.age + " " + point);
            if (!left && (w == Weapon.BOW || w == Weapon.CROSSBOW || w == Weapon.GUN)) {
                var front = inverse.transformPosition(Grips.hand(fig.leftArm, true).div(16));
                if (w == Weapon.BOW && s.isUsingItem && s.age >= 3.2f) {
                    float depth = 2.55f + Grips.bowStage(s.age) * 5.45f / 9;
                    support("nock", front, new Vector3f(-.51f, .12f, depth));
                }
                if (w == Weapon.CROSSBOW && s.age > 27 && s.age <= 30)
                    support("stock", front, new Vector3f(-1.94f, -1.01f, -3.95f));
                if (w == Weapon.GUN) support("carbine", front, new Vector3f(-1.48f, 1.69f, -6.88f));
            }
            if (doubleHand) {
                var support = inverse.transformPosition(Grips.hand(fig.leftArm, true).div(16));
                if (Math.hypot(support.x, support.z) > .02)
                    flag("support " + name, "t=" + s.age + " " + support);
                float diff = (support.y - point.y) * mesh.scale;
                minSpread = Math.min(minSpread, diff);
                maxSpread = Math.max(maxSpread, diff);
                if (diff < 5.2 || support.y > (w == Weapon.PIKE ? 13.5 : 9.55))
                    flag("crossed " + name, "t=" + s.age + " " + point + " " + support);
            }
        }
    }

    private static void sample(
            CitizenRenderer.Figure fig, Weapon weapon, Motion action, int walk, boolean guarding) {
        var s = new CitizenRenderer.State();
        s.mainArm = HumanoidArm.RIGHT;
        s.speedValue = 1;
        s.kit = new FieldKit(weapon, Suit.HEAVY, Finish.DIAMOND, 5);
        s.rightArmPose = HumanoidModel.ArmPose.ITEM;
        s.leftArmPose = weapon.shield() ? HumanoidModel.ArmPose.ITEM : HumanoidModel.ArmPose.EMPTY;
        s.useItemHand = InteractionHand.MAIN_HAND;
        s.action = action;
        s.guarding = guarding;
        s.walkAnimationSpeed = walk == 0 ? 0 : .74f;
        s.walkAnimationPos = walk == 1 ? 1.66f : walk == 2 ? 7.3f : 0;
        s.xRot = walk == 1 ? 12 : walk == 2 ? -13 : walk > 2 ? (walk - 3) * 5 - 45 : 0;
        for (int i = 0; i < Math.max(1, action.duration * 5); i++) {
            sampled++;
            s.age = i * .2f; // Includes CUT 7.4, between windup and contact.
            s.ageInTicks = 73 + s.age;
            s.aiming =
                    s.isUsingItem =
                            weapon.ranged() && action != Motion.STILL && s.age < action.impact;
            fig.setupAnim(s);
            var belt = frame(fig.body).transformPosition(new Vector3f(0, 12f / 16, 0)).mul(16);
            var left = fig.leftLeg;
            var right = fig.rightLeg;
            var hips = new Vector3f(left.x + right.x, left.y + right.y, left.z + right.z).mul(.5f);
            float mismatch = belt.distance(hips);
            worst = Math.max(worst, mismatch);
            if (!Float.isFinite(mismatch) || mismatch > .55)
                flag("waist " + action, "t=" + s.age + " offset=" + mismatch);
            if (!frame(fig.head).isFinite()
                    || !frame(fig.rightArm).isFinite()
                    || !frame(fig.leftArm).isFinite()) throw new AssertionError("invalid pose");
            if (weapon != Weapon.EMPTY
                    || action == Motion.MINE
                    || action == Motion.CHOP
                    || action == Motion.BUILD
                    || action == Motion.HOE) weapon(fig, s, false);
            if (weapon.shield()) weapon(fig, s, true);
        }
    }

    public static void verify() {
        var fig = new CitizenRenderer.Figure();
        for (int mode = 0; mode < 22; mode++) {
            for (var w : FieldKit.WEAPONS) {
                if (w == Weapon.AUTO
                        || mode > 2
                                && w != Weapon.BOW
                                && !w.shield()
                                && !(w.ranged() && (mode == 5 || mode == 19))) continue;
                sample(fig, w, Motion.STILL, mode, false);
                if (w.shield()) sample(fig, w, Motion.STILL, mode, true);
                sample(fig, w, Motion.combat(w), mode, false);
            }
            if (mode > 2 && mode != 5 && mode != 19) continue;
            sample(fig, Weapon.GUN, Motion.STILL, mode, false);
            sample(fig, Weapon.GUN, Motion.FIRE, mode, false);
            if (mode > 2) continue;
            for (var motion : Motion.values())
                if (motion.ordinal() >= Motion.BUILD.ordinal())
                    sample(fig, Weapon.EMPTY, motion, mode, false);
        }
        System.out.println("POSE support " + supportDistances);
        System.out.println(
                "POSECHECK "
                        + sampled
                        + " frames "
                        + points
                        + " positions, worst waist="
                        + worst
                        + " hand separation "
                        + minSpread
                        + " to "
                        + maxSpread
                        + " issues "
                        + errors);
        if (!errors.isEmpty()) throw new AssertionError("Pose checks failed");
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        verify();
    }
}
