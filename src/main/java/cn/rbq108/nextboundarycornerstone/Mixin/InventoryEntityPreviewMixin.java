package cn.rbq108.nextboundarycornerstone.Mixin;

import cn.rbq108.nextboundarycornerstone.body.InventoryRenderContext;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryScreen.class)
public abstract class InventoryEntityPreviewMixin {
    @Inject(method = "renderEntityInInventory", at = @At("HEAD"))
    private static void nextboundary$enterPreviewPose(GuiGraphics graphics, int x, int y, int scale,
                                                      Quaternionf rotation, Quaternionf cameraRotation,
                                                      LivingEntity entity, CallbackInfo ci) {
        InventoryRenderContext.push(entity);
    }

    @Inject(method = "renderEntityInInventory", at = @At("RETURN"))
    private static void nextboundary$exitPreviewPose(GuiGraphics graphics, int x, int y, int scale,
                                                     Quaternionf rotation, Quaternionf cameraRotation,
                                                     LivingEntity entity, CallbackInfo ci) {
        InventoryRenderContext.pop();
    }
}
