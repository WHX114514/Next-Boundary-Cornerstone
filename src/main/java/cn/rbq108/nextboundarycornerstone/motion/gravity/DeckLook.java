package cn.rbq108.nextboundarycornerstone.motion.gravity;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Mouse look with yaw and pitch measured from the deck. */
final class DeckLook {
    private static final float MAX_PITCH = 89;

    private DeckLook() {}

    static void turn(Quaternionf view, Vector3fc up, float yaw, float pitch) {
        var forward = view.transform(new Vector3f(0, 0, 1));
        float vertical = forward.dot(up);
        var heading = new Vector3f(forward).fma(-vertical, up);
        float horizontal = heading.length();
        if (horizontal < 1e-5f) heading.set(view.transform(new Vector3f(1, 0, 0))).cross(up);
        heading.normalize().rotateAxis((float) Math.toRadians(-yaw), up.x(), up.y(), up.z());

        float angle = Math.clamp((float) Math.toDegrees(Math.atan2(-vertical, horizontal)) + pitch,
                -MAX_PITCH, MAX_PITCH);
        var right = new Vector3f(up).cross(heading).normalize();
        forward.set(heading).rotateAxis((float) Math.toRadians(angle), right.x, right.y, right.z);
        var viewUp = new Vector3f(forward).cross(right);
        view.setFromNormalized(new Matrix3f().setColumn(0, right).setColumn(1, viewUp).setColumn(2, forward));
    }
}
