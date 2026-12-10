package cn.rbq108.nextboundarycornerstone.motion.gravity;

import cn.rbq108.nextboundarycornerstone.main;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

final class RotorNetwork {
    private RotorNetwork() {}

    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(State.TYPE, State.CODEC, (state, context) ->
                MovingGravity.receive(context.player(), state));
        registrar.playToServer(Kick.TYPE, Kick.CODEC, (kick, context) -> {
            if (context.player() instanceof ServerPlayer player) MovingGravity.kick(player, kick.rotor());
        });
        registrar.playToServer(Walk.TYPE, Walk.CODEC, (walk, context) -> {
            if (context.player() instanceof ServerPlayer player) MovingGravity.walk(player, walk);
        });
    }

    static boolean connected(ICommonPacketListener connection) {
        return NetworkRegistry.hasChannel(connection, State.TYPE.id());
    }

    static boolean canWalk(ICommonPacketListener connection) {
        return NetworkRegistry.hasChannel(connection, Walk.TYPE.id());
    }

    /** A deck contact on entry, or world velocity on exit. Position corrects transition drift. */
    record State(UUID rotor, Vec3 contactOrVelocity, Direction face, Vec3 position) implements CustomPacketPayload {
        static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(main.MODID, "rotor_state"));
        static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.ofMember(State::write, State::read);

        @Override public Type<State> type() { return TYPE; }

        private void write(FriendlyByteBuf buffer) {
            buffer.writeBoolean(rotor != null);
            if (rotor != null) {
                buffer.writeUUID(rotor);
                buffer.writeEnum(face);
            }
            buffer.writeVec3(contactOrVelocity);
            buffer.writeVec3(position);
        }

        private static State read(FriendlyByteBuf buffer) {
            boolean standing = buffer.readBoolean();
            UUID rotor = standing ? buffer.readUUID() : null;
            Direction face = standing ? buffer.readEnum(Direction.class) : null;
            return new State(rotor, buffer.readVec3(), face, buffer.readVec3());
        }
    }

    record Kick(UUID rotor) implements CustomPacketPayload {
        static final Type<Kick> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(main.MODID, "rotor_kick"));
        static final StreamCodec<FriendlyByteBuf, Kick> CODEC = StreamCodec.ofMember(
                (kick, buffer) -> buffer.writeUUID(kick.rotor), buffer -> new Kick(buffer.readUUID()));

        @Override public Type<Kick> type() { return TYPE; }
    }

    /** Signed, quantized input direction in the current deck's coordinates. */
    record Walk(UUID rotor, byte x, byte y, byte z) implements CustomPacketPayload {
        static final Type<Walk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(main.MODID, "rotor_walk"));
        static final StreamCodec<FriendlyByteBuf, Walk> CODEC = StreamCodec.ofMember(Walk::write,
                buffer -> new Walk(buffer.readUUID(), buffer.readByte(), buffer.readByte(), buffer.readByte()));

        static Walk from(UUID rotor, Vec3 direction) {
            return new Walk(rotor, (byte) Math.round(direction.x * 127), (byte) Math.round(direction.y * 127),
                    (byte) Math.round(direction.z * 127));
        }

        Vec3 direction(Direction face) {
            Vec3 input = DeckWalk.tangent(new Vec3(x / 127.0, y / 127.0, z / 127.0), RotorContact.face(face));
            return input.lengthSqr() > 1 ? input.normalize() : input;
        }

        @Override public Type<Walk> type() { return TYPE; }

        private void write(FriendlyByteBuf buffer) {
            buffer.writeUUID(rotor);
            buffer.writeByte(x);
            buffer.writeByte(y);
            buffer.writeByte(z);
        }
    }
}
