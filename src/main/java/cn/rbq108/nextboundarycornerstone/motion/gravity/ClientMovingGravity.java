package cn.rbq108.nextboundarycornerstone.motion.gravity;

import cn.rbq108.nextboundarycornerstone.VariableLibrary.GlobalVariables;
import cn.rbq108.nextboundarycornerstone.body.trunk;
import cn.rbq108.nextboundarycornerstone.core.KeyPollingHandler;
import cn.rbq108.nextboundarycornerstone.core.Keybinds;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ClientMovingGravity {
    private static LocalPlayer owner;
    private static Vector3f cameraUp;
    private static Vec3 previousUp;

    private ClientMovingGravity() {}

    static boolean connected(Player player) {
        return player instanceof LocalPlayer client && RotorNetwork.connected(client.connection);
    }

    static boolean canWalk(Player player) {
        return player instanceof LocalPlayer client && RotorNetwork.canWalk(client.connection);
    }

    public static Vec3 tick(LocalPlayer player) {
        if (!MovingGravity.hasProvider(player.level()) || !RotorNetwork.connected(player.connection)) {
            if (owner != null) reset();
            return null;
        }
        if (owner != player) {
            owner = player;
            cameraUp = null;
            previousUp = null;
        }
        boolean enabled = !GlobalVariables.blockMovementUntilRelease;
        int forward = enabled ? axis(Keybinds.B_FORWARD, Keybinds.B_BACK) : 0;
        int strafe = enabled ? axis(Keybinds.B_RIGHT, Keybinds.B_LEFT) : 0;
        MovingGravity.clientTick(player, enabled && KeyPollingHandler.isPressed(Keybinds.B_UP), forward, strafe);
        Vec3 up = MovingGravity.clientUp(player);
        if (up == null) {
            cameraUp = null;
            previousUp = null;
        } else {
            player.walkAnimation.update(Math.min(1, MovingGravity.walkingSpeed(player) * 4), .4f);
        }
        return up;
    }

    private static int axis(net.minecraft.client.KeyMapping positive, net.minecraft.client.KeyMapping negative) {
        return (KeyPollingHandler.isPressed(positive) ? 1 : 0) - (KeyPollingHandler.isPressed(negative) ? 1 : 0);
    }

    public static boolean hasDeckView() {
        return cameraUp != null;
    }

    public static boolean turnView(float yaw, float pitch) {
        if (!hasDeckView()) return false;
        DeckLook.turn(GlobalVariables.currentQuat, cameraUp, yaw, pitch);
        return true;
    }

    /** Transport the view with the deck and retain the player's look input relative to it. */
    public static void alignView(Vec3 up) {
        var view = GlobalVariables.currentQuat;
        var target = new Vector3f((float) up.x, (float) up.y, (float) up.z);
        if (cameraUp == null) cameraUp = view.transform(new Vector3f(0, 1, 0)).normalize();
        if (previousUp != null) {
            var last = new Vector3f((float) previousUp.x, (float) previousUp.y, (float) previousUp.z);
            var transport = new Quaternionf().rotationTo(last, target);
            transport.transform(cameraUp);
            view.premul(transport);
        }
        var settle = new Quaternionf().slerp(new Quaternionf().rotationTo(cameraUp, target), .4f);
        settle.transform(cameraUp).normalize();
        view.premul(settle).normalize();
        previousUp = up;
    }

    public static void alignBody(Vec3 up) {
        var view = GlobalVariables.currentQuat;
        var target = new Vector3f((float) up.x, (float) up.y, (float) up.z);
        var viewUp = view.transform(new Vector3f(0, 1, 0));
        trunk.constrainTo(new Quaternionf().rotationTo(viewUp, target).mul(view).normalize());
    }

    public static void reset() {
        if (owner != null) MovingGravity.reset(owner);
        owner = null;
        cameraUp = null;
        previousUp = null;
    }
}
