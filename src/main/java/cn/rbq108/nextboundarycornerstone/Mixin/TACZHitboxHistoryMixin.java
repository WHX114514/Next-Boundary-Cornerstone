package cn.rbq108.nextboundarycornerstone.Mixin;

import cn.rbq108.nextboundarycornerstone.TACZ.TACZHitboxSnapshot;
import cn.rbq108.nextboundarycornerstone.body.SegmentedHitboxes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.tacz.guns.util.HitboxHelper", remap = false)
public abstract class TACZHitboxHistoryMixin {
    @WrapOperation(method = "onPlayerTick", at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/entity/player/Player;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private static AABB nextboundary$saveSegments(Player player, Operation<AABB> original) {
        AABB box = original.call(player);
        return SegmentedHitboxes.enabled(player) ? new TACZHitboxSnapshot(player, box) : box;
    }
}
