package dev.tork.dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.tork.dominion.*;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Text is fixed to the front of a physical board. Normal depth testing hides it behind walls. It
 * does not follow the viewer or occupy a HUD layer.
 */
final class BoardText {
    private static final int CREAM = 0xFFFFF1CA, MINT = 0xFF92F0C8, GOLD = 0xFFFFCE70;
    private static final int LIGHT = 0xF000F0;

    private BoardText() {}

    static void draw(LevelSubmitContext context, List<Wire.Site> sites) {
        var client = Minecraft.getInstance();
        var camera = context.levelState().cameraRenderState.pos;
        var pose = context.poseStack();
        var out = context.submitNodeCollector();
        for (var site : sites) {
            var at = site.pos();
            if (!at.closerToCenterThan(camera, 18)
                    || !client.level.isLoaded(at)
                    || !client.level.getBlockState(at).is(Dominion.SITE_BOARD)
                    || !client.level.getBlockState(at.above()).is(Dominion.SITE_BOARD)) continue;
            var face = net.minecraft.core.Direction.from2DDataValue(site.turn());
            if ((camera.x - at.getX() - .5) * face.getStepX()
                            + (camera.z - at.getZ() - .5) * face.getStepZ()
                    <= .08) continue;
            pose.pushPose();
            pose.translate(
                    at.getX() + .5 - camera.x,
                    at.getY() + 1.775 - camera.y,
                    at.getZ() + .5 - camera.z);
            pose.rotate(Axis.YP.rotationDegrees(-90 * site.turn()));
            pose.translate(0, 0, .082);
            pose.scale(.0078f, -.0078f, .0078f);
            var kind = Kind.values()[site.kind()];
            line(
                    out,
                    pose,
                    client.font,
                    "ПЛАН  №" + site.id() + "  /  " + Tech.ROMAN[site.tier()],
                    0,
                    GOLD);
            int y = 17;
            for (var part : client.font.split(Component.literal(kind.title), 100)) {
                if (y > 29) break;
                text(out, pose, client.font, part, y, CREAM);
                y += 12;
            }
            line(out, pose, client.font, "Готово  " + site.percent() + "%", 46, MINT);
            out.submitTextBackground(
                    pose, -45, 60, 45, 64, 0xFF59655B, Font.DisplayMode.NORMAL, LIGHT);
            if (site.percent() > 0)
                out.submitTextBackground(
                        pose,
                        -45,
                        60,
                        -45 + .9f * site.percent(),
                        64,
                        0xFF76D7AA,
                        Font.DisplayMode.POLYGON_OFFSET,
                        LIGHT);
            Job job = SiteBoard.job(kind);
            if (job != null) {
                line(out, pose, client.font, job.title, 77, GOLD);
                var stats = Stats.forJob(job);
                line(out, pose, client.font, stats[0].title, 91, CREAM);
                line(out, pose, client.font, stats[1].title, 103, CREAM);
                line(
                        out,
                        pose,
                        client.font,
                        site.candidate().isEmpty() ? "Нет свободных" : site.candidate(),
                        121,
                        MINT);
            } else {
                y = 77;
                for (var part : client.font.split(Component.literal(kind.hint), 98)) {
                    if (y > 126) break;
                    text(out, pose, client.font, part, y, CREAM);
                    y += 12;
                }
            }
            line(out, pose, client.font, "ПКМ · подробнее", 144, GOLD);
            pose.popPose();
        }
    }

    private static void line(
            OrderedSubmitNodeCollector out,
            PoseStack pose,
            Font font,
            String msg,
            int y,
            int color) {
        var label = font.width(msg) <= 101 ? msg : font.plainSubstrByWidth(msg, 94) + "…";
        text(out, pose, font, Component.literal(label).getVisualOrderText(), y, color);
    }

    private static void text(
            OrderedSubmitNodeCollector out,
            PoseStack pose,
            Font font,
            FormattedCharSequence label,
            int y,
            int color) {
        out.submitText(
                pose,
                -font.width(label) * .5f,
                y,
                label,
                false,
                Font.DisplayMode.NORMAL,
                LIGHT,
                color,
                0,
                0);
    }
}
