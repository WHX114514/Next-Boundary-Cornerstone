package cn.rbq108.nextboundarycornerstone.ServeMiao.communication;

import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Quaternionf;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NetworkHandler {

    //其他玩家的姿态记忆库：UUID转旋转四元数
    public static final ConcurrentHashMap<UUID, Quaternionf> REMOTE_ROTATIONS = new ConcurrentHashMap<>();
    //其他玩家的失重状态库
    public static final ConcurrentHashMap<UUID, Boolean> REMOTE_GRAVITY_STATES = new ConcurrentHashMap<>();

    // 缓存服务器的“旁观者模式原版恢复”配置（默认关闭，联机连接时由服务器包更新）
    public static boolean SERVER_RESTORE_VANILLA_SPECTATOR = false;

    // 客户端收到服务器配置同步包时的处理
    public static void handleConfigOnClient(final SyncConfigPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
            SERVER_RESTORE_VANILLA_SPECTATOR = payload.restoreVanillaSpectator();
        });
    }

    public static boolean isSpectatorAndRestored(net.minecraft.world.entity.player.Player player) {
        if (player.isSpectator()) {
            if (player.level().isClientSide()) {
                return SERVER_RESTORE_VANILLA_SPECTATOR;
            } else {
                return cn.rbq108.nextboundarycornerstone.VariableLibrary.Config.PHYSICS.restoreVanillaSpectator.get();
            }
        }
        return false;
    }

    //客户端收到包后的动作（画别人的时候用）
    public static void handleDataOnClient(final SyncRotationPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
            // 记录下这个玩家的旋转和状态
            REMOTE_ROTATIONS.put(payload.playerId(), payload.quat());
            REMOTE_GRAVITY_STATES.put(payload.playerId(), payload.lowGravity());
            var local = context.player();
            var target = local.level().getPlayerByUUID(payload.playerId());
            if (target != null && target != local) {
                var attachment = target.getData(cn.rbq108.nextboundarycornerstone.main.PLAYER_ROTATION);
                attachment.setQuaternion(payload.quat());
                attachment.setLowGravity(payload.lowGravity());
                attachment.setRemoteHitboxPose(payload.hitboxPose());
                attachment.setBodyBlocked(payload.bodyConstrained());
            } else if (target == local && payload.bodyConstrained()) {
                PlayerSent.acceptServerConstraint(payload.hitboxPose());
            }
        });
    }

    //服务端收到包后的动作（负责转发给所有人）
    public static void handleDataOnServer(final SyncRotationPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
            net.minecraft.world.entity.player.Player player = context.player();
            if (player != null && player.getUUID().equals(payload.playerId())) {
                boolean lowGravity = player.isNoGravity() && !isSpectatorAndRestored(player);
                if (lowGravity != payload.lowGravity()) return;
                cn.rbq108.nextboundarycornerstone.attachment.PlayerRotationAttachment attachment = player.getData(cn.rbq108.nextboundarycornerstone.main.PLAYER_ROTATION);
                attachment.setLowGravity(lowGravity);
                boolean constrained = false;
                var accepted = payload.hitboxPose();
                if (lowGravity) {
                    var result = cn.rbq108.nextboundarycornerstone.body.collision.SegmentedPhysics.acceptPose(player, accepted);
                    accepted = result.pose();
                    // Only replace local animation when the server actually rejects its pose.
                    // A predicted nudge keeps the requested pose; echoing it as a constraint
                    // would rewind the client's limbs by one network round trip.
                    constrained = result.bodyBlocked() && !accepted.equals(payload.hitboxPose());
                    if (result.offset().lengthSqr() > 1.0e-12 && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                        // This is server-owned physical movement, already predicted by the client. Advance the
                        // validator baseline rather than teleporting every tick and clearing surface contact.
                        // A genuinely divergent client position still goes through vanilla collision validation.
                        serverPlayer.connection.resetPosition();
                    }
                } else {
                    attachment.setHitboxPose(null);
                    attachment.setBodyBlocked(false);
                }
                attachment.setQuaternion(payload.quat());
                if (lowGravity) cn.rbq108.nextboundarycornerstone.motion.FlightAim.publishAngles(player);
                net.neoforged.neoforge.network.PacketDistributor.sendToAllPlayers(
                        new SyncRotationPayload(player.getUUID(), payload.quat(), lowGravity, accepted, constrained));
            }
        });
    }
}
