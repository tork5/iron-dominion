import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;

import javax.imageio.ImageIO;

/** Builds original pixel-art atlases. Run from the project root using java art/Textures.java. */
class Textures {
    static final File ROOT = new File("src/main/resources/assets/iron_dominion");
    static final int[] SKIN = {
        0xd8a074, 0xf5c49f, 0x966049, 0xd78e62, 0xeba773, 0x99583e, 0xc78255, 0xd6987b, 0xf0b876,
        0xae6544, 0xe9aa82, 0xb87a58
    };
    static final int[] HAIR = {
        0x4d3023, 0x8e4625, 0x211c22, 0x412a25, 0xc17b35, 0x282128, 0x684137, 0x3e272e, 0x5e4331,
        0x342625, 0x694129, 0x995438
    };
    static final int[] COAT = {
        0x3a7373, 0x974434, 0x5d8050, 0x496b8b, 0x395b5a, 0x435363, 0x48677f, 0x754133, 0xd8ded5,
        0x704265, 0x3a5746, 0x476267, 0x484f44, 0x455679, 0x75392e, 0x5b4746, 0x937763, 0xe9e1d0
    };
    static final int[] ACCENT = {
        0xf2ba41, 0xe49756, 0xefbf50, 0xdaa56c, 0x70c5b7, 0xf6b845, 0x6ac9c4, 0xd49356, 0x2da58f,
        0xe1b964, 0x81b980, 0xee974b, 0xb2c498, 0x83aacc, 0xf2ac4b, 0xdf6251, 0x83a795, 0x9d4739
    };
    static BufferedImage img;
    static Random rand = new Random(76909);

    static int light(int c, int shift) {
        int n = 0;
        for (int i = 0; i < 24; i += 8) n |= Math.clamp((c >>> i & 255) + shift, 0, 255) << i;
        return n;
    }

    static void px(int x, int y, int c) {
        img.setRGB(x, y, 0xff000000 | c);
    }

    static void rect(int x, int y, int w, int h, int c, int grain) {
        for (int iy = y; iy < y + h; iy++)
            for (int ix = x; ix < x + w; ix++)
                px(ix, iy, light(c, grain == 0 ? 0 : rand.nextInt(2 * grain + 1) - grain));
    }

    static void bar(int x, int y, int w, int h, int c) {
        rect(x, y, w, h, c, 0);
    }

    static void save(String path) throws IOException {
        File file = new File(ROOT, path + ".png");
        file.getParentFile().mkdirs();
        ImageIO.write(img, "png", file);
    }

    static void person(int job, int gear, int look) throws IOException {
        img = new BufferedImage(128, 64, BufferedImage.TYPE_INT_ARGB);
        int face = SKIN[look],
                hair = HAIR[look],
                shirt = COAT[job],
                a = ACCENT[job],
                dark = light(shirt, -34),
                leather = 0x5a3826;
        int eye = look % 3 == 0 ? 0x345570 : look % 3 == 1 ? 0x436344 : 0x59372c;
        rect(0, 0, 32, 16, hair, 9);
        rect(8, 8, 8, 8, face, 4);
        rect(16, 0, 8, 8, light(face, -15), 6);
        for (int x = 0; x < 8; x++) {
            int y = 1 + (((x + look) % 5) < 2 ? 1 : 0) + (x == 0 || x == 7 ? 1 : 0);
            rect(8 + x, 8, 1, y, hair, 8);
        }
        for (int x : new int[] {4, 17}) rect(x, 12, 3, 3, face, 4);
        for (int i : new int[] {0, 1}) {
            int off = i == 0 ? 9 : 13;
            bar(off, 11, 2, 1, light(hair, 4));
            bar(off, 12, 2, 1, 0xffeed6);
            px(off + (1 - i), 12, eye);
            px(off, 13, light(face, -10));
        }
        if (look % 4 == 0) {
            rect(8, 14, 8, 2, hair, 7);
            bar(10, 14, 4, 1, light(face, -16));
        }
        bar(11, 14, 2, 1, light(face, -39));
        if (job == 14) rect(0, 13, 32, 3, 0x493435, 5);
        // Hair fringe or the front stitching on a cap.
        boolean cap = gear > 0 || job == 0 || job == 2 || job == 5 || job == 11;
        int head = job == 0 || job == 5 ? 0xd99a34 : job == 2 ? 0xd0a047 : gear > 0 ? dark : shirt;
        if (cap) {
            rect(40, 0, 8, 8, head, 7);
            rect(32, 8, 32, 3, head, 6);
            rect(32, 10, 32, 1, light(head, -17), 2);
            bar(43, 9, 2, 1, a);
        } else {
            for (int i = 0; i < 32; i++)
                if (i < 9 || i > 14) rect(32 + i, 8, 1, rand.nextInt(2) + 1, hair, 5);
        }
        // Waistcoat, sleeves, pockets, shoulder band and resolvable insignia.
        rect(16, 16, 24, 16, shirt, 6);
        rect(40, 16, 16, 16, shirt, 6);
        rect(40, 26, 16, 2, dark, 3);
        rect(40, 28, 16, 4, gear > 0 ? 0x3e312b : face, 4);
        rect(40, 21, 16, 2, a, 4);
        rect(40, 20, 16, 1, dark, 4);
        rect(0, 16, 16, 16, 0x404552, 5);
        rect(0, 28, 16, 4, 0x392c2b, 5);
        bar(0, 27, 16, 1, 0x775840);
        bar(0, 31, 16, 1, 0x201c22);
        rect(16, 29, 24, 2, leather, 3);
        bar(23, 29, 2, 2, 0xe4b165);
        bar(16, 31, 24, 1, dark);
        bar(22, 20, 4, 1, face);
        bar(23, 21, 2, 1, face);
        bar(21, 20, 1, 9, dark);
        bar(26, 20, 1, 9, dark);
        if (gear >= 2) {
            rect(16, 22, 24, 7, 0x353c3b, 4);
            for (int i = 0; i < 6; i++)
                rect(16 + i * 4, 25, 3, 3, job >= 14 ? 0x735049 : 0x536560, 4);
            bar(22, 23, 4, 1, a);
        } else {
            for (int j = 0; j < 3; j++) px(24, 23 + j * 2, 0xf1c57b);
            if (job == 8) {
                bar(25, 23, 3, 1, a);
                bar(26, 22, 1, 3, a);
            } else if (job != 6) for (int y = 0; y < 8; y++) bar(20 + y, 21 + y, 2, 1, leather);
            bar(32, 23, 6, 1, dark);
            bar(34, 22, 2, 3, a);
        }
        int[] patches = {
            head,
            light(head, -27),
            0x44332b,
            0x2d3238,
            0x656960,
            0xd89948,
            0x835134,
            shirt,
            0x39464d,
            a,
            0xdec99d
        };
        for (int i = 0; i < patches.length; i++)
            rect(i % 4 * 32, 32 + i / 4 * 10, 32, 10, patches[i], 4);
        rect(64, 0, 64, 16, 0x273033, 6);
        rect(64, 16, 64, 16, 0x815130, 5);
        // Dedicated UV island for the full rim and underside of the work hat.
        rect(0, 48, 53, 15, head, 7);
        bar(0, 61, 53, 1, light(head, -29));
        rect(32, 42, 16, 5, 0xd89948, 3);
        rect(48, 46, 16, 3, gear > 0 ? a : 0xf1c780, 5);
        if (gear >= 4) {
            int plate =
                    gear == 5
                            ? (job >= 14 ? 0x493533 : 0x303f40)
                            : (job >= 14 ? 0x784c36 : 0x577060);
            rect(40, 18, 16, 4, plate, 6);
            bar(40, 20, 16, 1, a);
            rect(32, 8, 32, 3, plate, 7);
            bar(32, 10, 32, 1, light(plate, -33));
            bar(42, 8, 4, 1, a);
            bar(43, 9, 2, 1, a);
            rect(0, 20, 16, 7, plate, 7);
            bar(0, 24, 16, 1, light(plate, 24));
            if (gear == 5) {
                bar(40, 11, 8, 2, 0x122729);
                bar(41, 11, 6, 1, job >= 14 ? 0xfa815c : 0x6bb2b4);
                bar(42, 11, 1, 1, 0xdef2cf);
                bar(45, 11, 1, 1, 0xdef2cf);
                bar(8, 14, 8, 2, plate);
                bar(10, 14, 4, 1, 0x2a2a27);
                for (int j = 0; j < 3; j++) bar(44 + j, 22 + j, 2, 1, a);
            }
        }
        save("textures/entity/citizen/" + (job * 100 + gear * 16 + look));
    }

    static void machines(boolean hostile) throws IOException {
        img = new BufferedImage(1024, 512, BufferedImage.TYPE_INT_ARGB);
        int[] colors = {
            0x202827, 0x3e4744, 0x697467, 0x586752, 0x344537, 0x76835f, 0x9ca776, 0xe7d59e,
            0xf2b547, 0x263e48, 0x4e8993, 0x80b9bb, 0xb45038, 0x172125, 0x5c4941, 0x215f65
        };
        if (hostile) {
            colors[3] = 0x6e5147;
            colors[4] = 0x4c3a36;
            colors[5] = 0x97644c;
            colors[6] = 0xb27c55;
            colors[15] = 0xba4135;
        }
        for (int index = 0; index < 16; index++) {
            int u = index % 4 * 256, v = index / 4 * 128;
            int c = colors[index];
            rect(u, v, 256, 128, c, index == 9 || index == 10 ? 2 : 5);
            if (index == 3 || index == 5 || index == 4)
                for (int j = 0; j < 200; j++) {
                    int x = rand.nextInt(124) * 2 + u, y = rand.nextInt(60) * 2 + v;
                    rect(
                            x,
                            y,
                            2 + rand.nextInt(6),
                            2 + rand.nextInt(5),
                            light(c, rand.nextBoolean() ? 9 : -9),
                            3);
                }
            if (index == 1 || index == 2 || index == 3 || index == 4) {
                for (int i = 0; i < 256; i += 12)
                    for (int k = 0; k < 128; k += 12) {
                        px(i + u + 1, k + v + 1, light(c, 19));
                        px(i + u + 1, k + v + 2, light(c, -22));
                    }
            }
            if (index == 10)
                for (int j = 0; j < 128; j++)
                    for (int i = 0; i < 256; i++) {
                        int a = (i + j / 2) % 21;
                        if (a < 3) px(u + i, v + j, light(c, a == 0 ? 34 : 14));
                    }
        }
        save("textures/entity/" + (hostile ? "ember" : "jade"));
    }

    static void logo() throws IOException {
        img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        rect(0, 0, 128, 128, 0x102529, 4);
        for (int x = 0; x < 20; x++) {
            int h = x < 2 || x >= 18 ? 52 : x > 7 && x < 12 ? 84 : x % 4 < 2 ? 43 : 32;
            bar(24 + x * 4, 98 - h, 4, h, x < 10 ? 0xe5bc6d : 0xc07b40);
            bar(24 + x * 4, 98 - h, 4, 3, 0xffdb87);
        }
        for (int x = 0; x < 10; x++) bar(24 + x * 4, 98 + x * 2, 80 - x * 8, 2, 0xd39b57);
        bar(55, 69, 18, 30, 0x10363d);
        bar(59, 64, 10, 8, 0x10363d);
        bar(63, 6, 29, 12, 0x62c5b6);
        save("icon");
    }

    public static void main(String[] args) throws Exception {
        for (int i = 0; i < 16; i++)
            for (int p = 0; p < 12; p++) {
                if (i == 4 || i == 10 || i >= 12)
                    for (int gear = 1; gear <= 5; gear++) person(i, gear, p);
                else person(i, 0, p);
            }
        logo();
        machines(false);
        machines(true);
        img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        int[] palette = {
            0x1b2428, 0x354347, 0x647476, 0x915e3c, 0xd6ac53, 0x51c4bf, 0x3c8477, 0x705038
        };
        for (int i = 0; i < palette.length; i++) {
            int u = i % 4 * 16, v = i / 4 * 16, base = palette[i];
            rect(u, v, 16, 16, base, 6);
            bar(u, v, 16, 1, light(base, 23));
            bar(u, v + 15, 16, 1, light(base, -24));
            if (i == 3)
                for (int j = 0; j < 16; j++)
                    rect(
                            u + rand.nextInt(8),
                            v + rand.nextInt(16),
                            6,
                            1,
                            light(base, j % 2 == 0 ? 16 : -19),
                            5);
            if (i == 5) for (int j = 0; j < 14; j++) bar(u + j, v + 14 - j, 1, 2, 0xa0f3db);
        }
        save("textures/item/iskra");
        for (int i = 0; i < 12; i++) person(16, 0, i);
        for (int i = 0; i < 12; i++) person(17, 0, i);
    }
}
