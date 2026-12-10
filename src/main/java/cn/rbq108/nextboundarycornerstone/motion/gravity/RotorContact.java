package cn.rbq108.nextboundarycornerstone.motion.gravity;

import cn.rbq108.nextboundarycornerstone.api.MovingGravityReading;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class RotorContact {
    static final double SKIN = .001;
    private static final double LANDING_LOAD = .008;
    private static final double HOLDING_LOAD = .004;
    private static final double STATIC_FRICTION = 1;
    private static final double GRAVITY = .08;
    private static final double WARNING_LOAD = 2.4 * GRAVITY;
    private static final double MAX_LOAD = 3 * GRAVITY;
    private static final double REATTACH_LOAD = 2.7 * GRAVITY;

    private RotorContact() {}

    record Hit(double time, Vec3 correction, Vec3 surfacePoint, Direction face) {}

    static boolean supports(Vec3 down, Direction face, boolean standing) {
        Vec3 normal = face(face);
        double load = -down.dot(normal);
        return load >= (standing ? HOLDING_LOAD : LANDING_LOAD)
                && (standing ? load < MAX_LOAD : load < REATTACH_LOAD)
                && hasTraction(down, normal, load);
    }

    static MovingGravityReading reading(Vec3 down, Direction face) {
        Vec3 normal = face(face);
        double load = Math.max(0, -down.dot(normal));
        var status = MovingGravityReading.Status.STABLE;
        if (load >= MAX_LOAD) status = MovingGravityReading.Status.OVERLOAD;
        else if (load < LANDING_LOAD || !hasTraction(down, normal, load)) status = MovingGravityReading.Status.NO_SUPPORT;
        else if (load >= WARNING_LOAD) status = MovingGravityReading.Status.NEAR_LIMIT;
        return new MovingGravityReading(down.length() / GRAVITY, load / GRAVITY, status);
    }

    private static boolean hasTraction(Vec3 down, Vec3 normal, double load) {
        return down.add(normal.scale(load)).lengthSqr() <= load * load * STATIC_FRICTION * STATIC_FRICTION;
    }

    static Vec3 face(Direction face) { return Vec3.atLowerCornerOf(face.getNormal()); }

    /** Sweep the local movement boxes against real voxel shapes, including a rotor moving past a still player. */
    static Hit collide(List<AABB> bodies, List<AABB> obstacles, Vec3 motion) {
        Hit first = null;
        for (AABB body : bodies) {
            AABB sweep = body.expandTowards(motion.scale(-1)).inflate(SKIN);
            for (AABB obstacle : obstacles) {
                if (!sweep.intersects(obstacle)) continue;
                Hit hit = collide(body, obstacle, motion, obstacles);
                if (hit != null && (first == null || hit.time < first.time
                        || hit.time == first.time && hit.correction.lengthSqr() < first.correction.lengthSqr())) first = hit;
            }
        }
        return first;
    }

    private static Hit collide(AABB body, AABB obstacle, Vec3 motion, List<AABB> obstacles) {
        Vec3 end = body.getCenter();
        Vec3 start = end.subtract(motion);
        AABB expanded = obstacle.inflate(body.getXsize() / 2, body.getYsize() / 2, body.getZsize() / 2);
        BlockHitResult ray = AABB.clip(List.of(expanded), start, end, BlockPos.ZERO);
        if (ray != null) {
            Vec3 point = ray.getLocation();
            Direction face = ray.getDirection();
            Vec3 normal = face(face);
            Vec3 surface = surface(obstacle, point, face);
            if (exposed(surface, normal, obstacles)) {
                double remaining = Math.max(0, point.subtract(end).dot(normal));
                double fraction = point.subtract(start).dot(motion) / motion.lengthSqr();
                return new Hit(fraction, normal.scale(remaining + SKIN), surface, face);
            }
        }
        if (!expanded.contains(end)) return null;
        // Already overlapping, for example when a synced assembly first becomes visible.
        Hit nearest = null;
        double depth = Double.POSITIVE_INFINITY;
        for (Direction face : Direction.values()) {
            double coordinate = face.getAxis().choose(end.x, end.y, end.z);
            double distance = face.getAxisDirection() == Direction.AxisDirection.POSITIVE
                    ? expanded.max(face.getAxis()) - coordinate : coordinate - expanded.min(face.getAxis());
            if (distance < depth) {
                Vec3 normal = face(face);
                Vec3 surface = surface(obstacle, end, face);
                if (exposed(surface, normal, obstacles)) {
                    depth = distance;
                    nearest = new Hit(0, normal.scale(depth + SKIN), surface, face);
                }
            }
        }
        return nearest;
    }

    private static boolean exposed(Vec3 surface, Vec3 normal, List<AABB> obstacles) {
        // Touching voxel shapes share interior faces that cannot supply a contact normal.
        Vec3 outside = surface.add(normal.scale(SKIN));
        double margin = 1.0e-7;
        for (AABB box : obstacles) {
            if (outside.x > box.minX - margin && outside.x < box.maxX + margin
                    && outside.y > box.minY - margin && outside.y < box.maxY + margin
                    && outside.z > box.minZ - margin && outside.z < box.maxZ + margin) return false;
        }
        return true;
    }

    private static Vec3 surface(AABB obstacle, Vec3 point, Direction face) {
        double x = Mth.clamp(point.x, obstacle.minX, obstacle.maxX);
        double y = Mth.clamp(point.y, obstacle.minY, obstacle.maxY);
        double z = Mth.clamp(point.z, obstacle.minZ, obstacle.maxZ);
        boolean positive = face.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        return switch (face.getAxis()) {
            case X -> new Vec3(positive ? obstacle.maxX : obstacle.minX, y, z);
            case Y -> new Vec3(x, positive ? obstacle.maxY : obstacle.minY, z);
            case Z -> new Vec3(x, y, positive ? obstacle.maxZ : obstacle.minZ);
        };
    }
}
