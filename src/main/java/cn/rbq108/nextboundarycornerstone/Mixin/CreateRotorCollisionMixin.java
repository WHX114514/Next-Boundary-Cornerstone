package cn.rbq108.nextboundarycornerstone.Mixin;

import cn.rbq108.nextboundarycornerstone.motion.gravity.CreateGravity;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContraptionEntity.class)
abstract class CreateRotorCollisionMixin {
    @Inject(method = "canCollideWith", at = @At("HEAD"), cancellable = true, remap = false)
    private void cornerstone$ownRotorContact(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (entity instanceof Player player && CreateGravity.ownsClientCollision((AbstractContraptionEntity) (Object) this, player)) {
            callback.setReturnValue(false);
        }
    }
}
