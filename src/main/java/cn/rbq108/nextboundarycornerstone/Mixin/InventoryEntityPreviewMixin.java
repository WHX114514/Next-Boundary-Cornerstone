package cn.rbq108.nextboundarycornerstone.Mixin;

import cn.rbq108.nextboundarycornerstone.body.InventoryRenderContext;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(InventoryScreen.class)
public abstract class InventoryEntityPreviewMixin {
    @WrapMethod(method = "renderEntityInInventory")
    private static void nextboundary$previewPose(GuiGraphics graphics, float x, float y, float scale,
                                                 Vector3f translation, Quaternionf rotation, Quaternionf cameraRotation,
                                                 LivingEntity entity, Operation<Void> original) {
        InventoryRenderContext.during(entity,
                () -> original.call(graphics, x, y, scale, translation, rotation, cameraRotation, entity));
    }
}
