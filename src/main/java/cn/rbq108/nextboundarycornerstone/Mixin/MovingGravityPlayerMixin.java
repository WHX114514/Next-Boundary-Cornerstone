package cn.rbq108.nextboundarycornerstone.Mixin;

import cn.rbq108.nextboundarycornerstone.motion.gravity.MovingGravity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MovingGravityPlayerMixin {
    @Shadow public ServerPlayer player;

    // The server owns translation while the deck supports the player. The packet still carries
    // orientation, and vanilla still validates the original packet coordinates.
    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getX(D)D", ordinal = 1))
    private double cornerstone$deckX(double input, ServerboundMovePlayerPacket packet) {
        if (!MovingGravity.supportedPlayer(player)) return input;
        if (packet.hasPosition()) {
            MovingGravity.noteClientPosition(player, input, packet.getY(player.getY()), packet.getZ(player.getZ()));
        }
        return player.getX();
    }

    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getY(D)D", ordinal = 1))
    private double cornerstone$deckY(double input) {
        return MovingGravity.supportedPlayer(player) ? player.getY() : input;
    }

    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getZ(D)D", ordinal = 1))
    private double cornerstone$deckZ(double input) {
        return MovingGravity.supportedPlayer(player) ? player.getZ() : input;
    }

    @Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"))
    private void cornerstone$clearSupportOnTeleport(CallbackInfo callback) {
        MovingGravity.reset(player);
    }
}
