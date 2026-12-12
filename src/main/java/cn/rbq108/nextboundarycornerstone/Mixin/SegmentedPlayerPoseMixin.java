package cn.rbq108.nextboundarycornerstone.Mixin;

import cn.rbq108.nextboundarycornerstone.body.collision.SegmentedPhysics;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class SegmentedPlayerPoseMixin {
    @WrapOperation(method = "updatePlayerPose", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/world/entity/player/Player;canPlayerFitWithinBlocksAndEntitiesWhen(Lnet/minecraft/world/entity/Pose;)Z"))
    private boolean nextboundary$vanillaPoseFit(Player player, Pose pose, Operation<Boolean> original) {
        // The zero-gravity tick selects the pose. A vertical vanilla box cannot decide whether the rotated body fits.
        return !SegmentedPhysics.enabled(player) && original.call(player, pose);
    }
}
