package dev.tork.dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;

/** Slack line and a two-tone float. Only the water cell needs to be synced to observers. */
final class FishingLine {
    private FishingLine() {}

    static void submit(CitizenRenderer.State s, PoseStack pose, SubmitNodeCollector out) {
        var at = s.bobber;
        if (at == null || s.isInvisible || s.distanceToCameraSq > 48 * 48) return;
        var forward = new Vec3(at.x, 0, at.z).normalize();
        Vec3 tip = forward.scale(.84).add(-forward.z * .33, 1.37, forward.x * .33);
        double cast =
                s.action == dev.tork.dominion.Motion.CAST
                        ? Math.clamp((s.age - 6) / 7., 0., 1.)
                        : 1;
        if (cast == 0) return;
        var end = tip.lerp(at, cast).add(0, cast * (1 - cast) * 1.5, 0);
        out.submitCustomGeometry(
                pose,
                RenderTypes.lines(),
                (mat, buf) -> {
                    Vec3 from = tip;
                    for (int i = 1; i <= 12; i++) {
                        double t = i / 12.;
                        Vec3 to = tip.lerp(end, t).add(0, -.55 * t * (1 - t), 0);
                        segment(mat, buf, from, to, 0xff292f31, 1.32f);
                        from = to;
                    }
                    segment(mat, buf, end, end.add(0, .085, 0), 0xfff9f1ce, 3.8f);
                    segment(mat, buf, end.add(0, .085, 0), end.add(0, .165, 0), 0xffda4821, 3.4f);
                });
    }

    private static void segment(
            PoseStack.Pose mat, VertexConsumer buf, Vec3 a, Vec3 b, int color, float width) {
        Vec3 d = b.subtract(a).normalize();
        buf.addVertex(mat, (float) a.x, (float) a.y, (float) a.z)
                .setColor(color)
                .setNormal(mat, (float) d.x, (float) d.y, (float) d.z)
                .setLineWidth(width);
        buf.addVertex(mat, (float) b.x, (float) b.y, (float) b.z)
                .setColor(color)
                .setNormal(mat, (float) d.x, (float) d.y, (float) d.z)
                .setLineWidth(width);
    }
}
