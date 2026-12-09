package cn.rbq108.nextboundarycornerstone.motion.gravity;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.AxisAngle4d;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Rigid poses sampled at game tick boundaries. Distance is in blocks and time is in ticks. */
final class FrameKinematics {
    static final Vec3 LOCAL_CENTER = new Vec3(.5, .5, .5);

    private FrameKinematics() {}

    static final class Pose {
        final Vec3 origin;
        private final Quaterniond rotation;
        private final Matrix3d inverse;

        Pose(Vec3 origin, Vec3 x, Vec3 y, Vec3 z) {
            this.origin = origin;
            var axes = new Matrix3d(x.x, x.y, x.z, y.x, y.y, y.z, z.x, z.y, z.z);
            this.rotation = axes.getNormalizedRotation(new Quaterniond()).normalize();
            this.inverse = axes.transpose();
        }

        Vec3 toWorld(Vec3 point) { return origin.add(worldDirection(point.subtract(LOCAL_CENTER))); }

        Vec3 toLocal(Vec3 point) { return LOCAL_CENTER.add(localDirection(point.subtract(origin))); }

        Vec3 worldDirection(Vec3 v) { return vec(rotation.transform(new Vector3d(v.x, v.y, v.z))); }

        Vec3 localDirection(Vec3 v) { return vec(inverse.transform(v.x, v.y, v.z, new Vector3d())); }

        AABB localBox(AABB world) {
            Vec3 center = toLocal(world.getCenter());
            double x = world.getXsize() / 2;
            double y = world.getYsize() / 2;
            double z = world.getZsize() / 2;
            return AABB.ofSize(center,
                    2 * (Math.abs(inverse.m00) * x + Math.abs(inverse.m10) * y + Math.abs(inverse.m20) * z),
                    2 * (Math.abs(inverse.m01) * x + Math.abs(inverse.m11) * y + Math.abs(inverse.m21) * z),
                    2 * (Math.abs(inverse.m02) * x + Math.abs(inverse.m12) * y + Math.abs(inverse.m22) * z));
        }
    }

    static final class History {
        long tick = Long.MIN_VALUE;
        Pose current;
        Pose previous;
        private Pose oldest;
        private Vec3 angularVelocity;
        private Vec3 linearVelocity;

        void sample(long time, Pose pose) {
            if (tick == time) return;
            boolean consecutive = current != null && time == tick + 1 && pose.origin.distanceToSqr(current.origin) <= 64;
            oldest = consecutive ? previous : null;
            previous = consecutive ? current : null;
            current = pose;
            tick = time;
            angularVelocity = null;
        }

        boolean ready() { return oldest != null; }

        Vec3 down(Vec3 local) {
            if (!ready()) return Vec3.ZERO;
            Vec3 point = local.subtract(LOCAL_CENTER);
            Vec3 spin = secondDifference(oldest.worldDirection(point), previous.worldDirection(point), current.worldDirection(point));
            Vec3 translation = secondDifference(oldest.origin, previous.origin, current.origin);
            // The central difference represents the middle sample. Compare it with the deck
            // normal in that frame, which uses the same local coordinates throughout.
            return previous.localDirection(spin.add(translation)).scale(-1);
        }

        Vec3 velocity(Vec3 local) {
            if (previous == null) return Vec3.ZERO;
            if (angularVelocity == null) measureVelocity();
            return linearVelocity.add(angularVelocity.cross(current.worldDirection(local.subtract(LOCAL_CENTER))));
        }

        private void measureVelocity() {
            // Recover the rotation between the measured poses for the end-of-tick tangent.
            // The chord between contact positions would point slightly into the deck.
            var step = new Quaterniond(current.rotation).mul(new Quaterniond(previous.rotation).conjugate());
            if (step.w < 0) step.set(-step.x, -step.y, -step.z, -step.w);
            var angle = new AxisAngle4d().set(step);
            linearVelocity = oldest == null ? current.origin.subtract(previous.origin)
                    : current.origin.subtract(previous.origin).add(secondDifference(oldest.origin, previous.origin, current.origin).scale(.5));
            angularVelocity = angle.angle < 1.0e-9 ? Vec3.ZERO : new Vec3(angle.x, angle.y, angle.z).scale(angle.angle);
        }
    }

    private static Vec3 secondDifference(Vec3 a, Vec3 b, Vec3 c) {
        return c.subtract(b).subtract(b.subtract(a));
    }

    private static Vec3 vec(Vector3d v) { return new Vec3(v.x, v.y, v.z); }
}
