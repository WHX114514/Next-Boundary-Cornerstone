package cn.rbq108.nextboundarycornerstone.Mixin;

import cn.rbq108.nextboundarycornerstone.VariableLibrary.GlobalVariables;
import cn.rbq108.nextboundarycornerstone.body.FreeLookMath;
import cn.rbq108.nextboundarycornerstone.camera.CollisionFreeLook;
import cn.rbq108.nextboundarycornerstone.motion.gravity.ClientMovingGravity;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import cn.rbq108.nextboundarycornerstone.api.RollEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import cn.rbq108.nextboundarycornerstone.motion.FlightVelocity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.phys.Vec3;

@Mixin(Entity.class)
public abstract class EntityMixin implements RollEntity {

    // DDD, push and lerpMotion delegate here; capture the final world velocity once.
    @Inject(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("TAIL"))
    private void cornerstone$externalVelocity(net.minecraft.world.phys.Vec3 velocity, CallbackInfo ci) {
        cn.rbq108.nextboundarycornerstone.motion.FlightVelocity.capture((Entity)(Object)this, velocity);
    }

    // Collision clipping/friction belong to vanilla movement, not an external impulse.
    // Guard only the setter: block callbacks inside move can still apply mod forces.
    @WrapOperation(method = {"move", "moveRelative"}, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/Entity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private void cornerstone$movementVector(Entity entity, Vec3 motion, Operation<Void> original) {
        if (FlightVelocity.controls(entity)) FlightVelocity.internal(() -> original.call(entity, motion));
        else original.call(entity, motion);
    }

    @WrapOperation(method = "move", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/Entity;setDeltaMovement(DDD)V"))
    private void cornerstone$collisionComponents(Entity entity, double x, double y, double z, Operation<Void> original) {
        if (FlightVelocity.controls(entity)) FlightVelocity.internal(() -> original.call(entity, x, y, z));
        else original.call(entity, x, y, z);
    }

    @Unique
    private static boolean isLocalPlayerClass_testMod(Player player) {
        return player.getClass().getName().equals("net.minecraft.client.player.LocalPlayer");
    }

    @Inject(method = "getViewVector(F)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void doABarrelRoll$overrideGetViewVector(float partialTicks, CallbackInfoReturnable<net.minecraft.world.phys.Vec3> cir) {
        if ((Object)this instanceof Player player && player.isNoGravity()) {
            if (isLocalPlayerClass_testMod(player)) {
                org.joml.Quaternionf smoothedQuat = new org.joml.Quaternionf(cn.rbq108.nextboundarycornerstone.VariableLibrary.GlobalVariables.prevQuat)
                        .slerp(cn.rbq108.nextboundarycornerstone.VariableLibrary.GlobalVariables.currentQuat, partialTicks);
                org.joml.Vector3f fwd = new org.joml.Vector3f(0, 0, 1).rotate(smoothedQuat);
                cir.setReturnValue(new net.minecraft.world.phys.Vec3(fwd.x, fwd.y, fwd.z));
            }
        }
    }

    @Unique
    private boolean isRolling_testMod;
    @Unique
    private float roll_testMod;
    @Unique
    private float customYaw_testMod;
    @Unique
    private float customPitch_testMod;

    @Override
    public boolean doABarrelRoll$isRolling() {
        isRolling_testMod = true;
        return this.isRolling_testMod;
    }

    @Override
    public float doABarrelRoll$getRoll(float tickDelta) {
        if (this.isRolling_testMod) {
            return cn.rbq108.nextboundarycornerstone.camera.CameraManager.prevRoll +
                    (cn.rbq108.nextboundarycornerstone.camera.CameraManager.currentRoll - cn.rbq108.nextboundarycornerstone.camera.CameraManager.prevRoll) * tickDelta;
        }
        return 0.0f;
    }

    @Override
    public float doABarrelRoll$getYaw(float tickDelta) {
        return 0.0f;
    }

    @Override
    public float doABarrelRoll$getPitch(float tickDelta) {
        return 0.0f;
    }

    @Inject(method = "turn(DD)V", at = @At("HEAD"), cancellable = true)
    private void doABarrelRoll$quaternionTurn(double yRot, double xRot, CallbackInfo ci) {
        if ((Object)this instanceof Player player && player.isNoGravity()) {
            if (!isLocalPlayerClass_testMod(player)) {
                return;
            }
            ci.cancel();

            // 提取鼠标输入的增量
            float dy = (float) yRot * 0.15f; // 鼠标横向移动 (控制 Yaw)
            float dx = (float) xRot * 0.15f; // 鼠标纵向移动 (控制 Pitch)

            // 记录原始鼠标增量，供 GameRenderer.bobView 的 Mixin 使用
            // 这样手臂摆动就能用干净的鼠标输入驱动，而不是有死锁隐患的欧拉角差值
            GlobalVariables.mouseDeltaX = dx;
            GlobalVariables.mouseDeltaY = dy;

            if (GlobalVariables.B_FreeCameraActive && !GlobalVariables.B_HeadRotationLocked) {
                boolean firstPerson = net.minecraft.client.Minecraft.getInstance().options.getCameraType().isFirstPerson();
                GlobalVariables.B_freeLookYaw = FreeLookMath.limitYaw(GlobalVariables.B_freeLookYaw + dy, firstPerson);
                GlobalVariables.B_freeLookPitch = FreeLookMath.clamp(GlobalVariables.B_freeLookPitch + dx, FreeLookMath.PITCH);
            } else {
                Quaternionf view = GlobalVariables.currentQuat;
                Quaternionf beforeMouse = new Quaternionf(view);
                if (!ClientMovingGravity.turnView(dy, dx) && !CollisionFreeLook.turn(dy, dx, 0)) {
                    view.rotateX((float) Math.toRadians(dx)).rotateY((float) Math.toRadians(-dy));
                }
                // Mouse input arrives after the tick. Carry it into both interpolation endpoints
                // so only tick-driven rotation is interpolated, even if collision limits the turn.
                GlobalVariables.prevQuat.mul(beforeMouse.invert().mul(view)).normalize();
            }

            cn.rbq108.nextboundarycornerstone.camera.HandSway.turn((net.minecraft.client.player.LocalPlayer)player, dx, dy);
            cn.rbq108.nextboundarycornerstone.motion.FlightAim.publishAngles(player);
        }
    }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "setNoGravity(Z)V", at = @org.spongepowered.asm.mixin.injection.At("HEAD"), argsOnly = true)
    private boolean nextboundary$modifyNoGravity(boolean noGravity) {
        if ((Object)this instanceof Player player) {
            if (cn.rbq108.nextboundarycornerstone.ServeMiao.communication.NetworkHandler.isSpectatorAndRestored(player)) {
                return false;
            }
        }
        return noGravity;
    }
}
