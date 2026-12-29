package dev.tork.dominion;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.*;

/**
 * Only an intent crosses from a client. Prices, membership and results are resolved on the server.
 */
public final class Wire {
    private Wire() {}

    public record Intent(String action, int a, int b, String extra, BlockPos block, UUID city)
            implements CustomPacketPayload {
        public static final Type<Intent> TYPE = new Type<>(Dominion.id("order"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Intent> CODEC =
                StreamCodec.ofMember(Intent::encode, Intent::decode);

        public Intent(String action, int a, int b, String extra, BlockPos block) {
            this(action, a, b, extra, block, null);
        }

        public Intent(String action, int a, int b, String extra) {
            this(action, a, b, extra, BlockPos.ZERO);
        }

        public Intent(String action) {
            this(action, 0, 0, "");
        }

        void encode(RegistryFriendlyByteBuf b) {
            b.writeUtf(action, 24);
            b.writeInt(a);
            b.writeInt(this.b);
            b.writeUtf(extra, 256);
            b.writeBlockPos(block);
            b.writeBoolean(city != null);
            if (city != null) b.writeUUID(city);
        }

        static Intent decode(RegistryFriendlyByteBuf b) {
            return new Intent(
                    b.readUtf(24),
                    b.readInt(),
                    b.readInt(),
                    b.readUtf(256),
                    b.readBlockPos(),
                    b.readBoolean() ? b.readUUID() : null);
        }

        public Type<Intent> type() {
            return TYPE;
        }
    }

    public record Preview(
            UUID owner,
            int kind,
            BlockPos origin,
            int turn,
            int color,
            int region,
            int form,
            boolean valid)
            implements CustomPacketPayload {
        public static final Type<Preview> TYPE = new Type<>(Dominion.id("preview"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Preview> CODEC =
                StreamCodec.ofMember(
                        (v, b) -> {
                            b.writeUUID(v.owner);
                            b.writeByte(v.kind);
                            b.writeBlockPos(v.origin);
                            b.writeByte(v.turn);
                            b.writeByte(v.color);
                            b.writeByte(v.region);
                            b.writeByte(v.form);
                            b.writeBoolean(v.valid);
                        },
                        b ->
                                new Preview(
                                        b.readUUID(),
                                        b.readByte(),
                                        b.readBlockPos(),
                                        b.readUnsignedByte(),
                                        b.readUnsignedByte(),
                                        b.readUnsignedByte(),
                                        b.readUnsignedByte(),
                                        b.readBoolean()));

        public Type<Preview> type() {
            return TYPE;
        }
    }

    public record View(
            UUID self,
            Colony city,
            Map<UUID, String> online,
            String invitation,
            String message,
            String event,
            List<CityNetwork.Town> towns,
            List<CityNetwork.ShipmentView> shipments,
            String expansionIssue,
            boolean expedition,
            boolean traditional) {}

    public record Snapshot(String data) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(Dominion.id("view"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC =
                StreamCodec.ofMember(
                        (v, b) -> b.writeByteArray(SnapshotBytes.encode(v.data)),
                        b ->
                                new Snapshot(
                                        SnapshotBytes.decode(
                                                b.readByteArray(SnapshotBytes.WIRE_LIMIT))));

        public Type<Snapshot> type() {
            return TYPE;
        }
    }

    /**
     * Compact HUD updates; opening a tablet or continuously streaming the roster is unnecessary.
     */
    public record Site(
            int id, int kind, BlockPos pos, int turn, int tier, int percent, String candidate) {}

    public record Works(
            UUID city, List<Site> sites, int pin, boolean pending, Map<String, Integer> delivered)
            implements CustomPacketPayload {
        public static final Type<Works> TYPE = new Type<>(Dominion.id("works"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Works> CODEC =
                StreamCodec.ofMember(Works::encode, Works::decode);

        private void encode(RegistryFriendlyByteBuf out) {
            out.writeUUID(city);
            out.writeVarInt(sites.size());
            for (var s : sites) {
                out.writeVarInt(s.id());
                out.writeVarInt(s.kind());
                out.writeBlockPos(s.pos());
                out.writeByte(s.turn() & 3);
                out.writeVarInt(s.tier());
                out.writeByte(s.percent());
                out.writeUtf(s.candidate(), 128);
            }
            out.writeVarInt(pin);
            out.writeBoolean(pending);
            out.writeVarInt(delivered.size());
            delivered.forEach(
                    (key, n) -> {
                        out.writeUtf(key, 256);
                        out.writeVarInt(n);
                    });
        }

        private static Works decode(RegistryFriendlyByteBuf buf) {
            var city = buf.readUUID();
            List<Site> sites = new ArrayList<>();
            int n = buf.readVarInt();
            if (n < 0 || n > 256) throw new IllegalArgumentException("Invalid construction count");
            for (int i = 0; i < n; i++) {
                var site =
                        new Site(
                                buf.readVarInt(),
                                buf.readVarInt(),
                                buf.readBlockPos(),
                                buf.readUnsignedByte(),
                                buf.readVarInt(),
                                buf.readUnsignedByte(),
                                buf.readUtf(128));
                if (site.turn() > 3
                        || site.tier() < 1
                        || site.tier() > 5
                        || site.kind() < 0
                        || site.kind() >= Kind.values().length
                        || site.percent() > 100)
                    throw new IllegalArgumentException("Invalid construction status");
                sites.add(site);
            }
            int id = buf.readVarInt();
            boolean pending = buf.readBoolean();
            Map<String, Integer> delivered = new LinkedHashMap<>();
            int rows = buf.readVarInt();
            if (rows < 0 || rows > 512) throw new IllegalArgumentException("Invalid supply count");
            for (int i = 0; i < rows; i++) delivered.put(buf.readUtf(256), buf.readVarInt());
            return new Works(city, sites, id, pending, delivered);
        }

        public Type<Works> type() {
            return TYPE;
        }
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Intent.TYPE, Intent.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Snapshot.TYPE, Snapshot.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Preview.TYPE, Preview.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Works.TYPE, Works.CODEC);
    }
}
