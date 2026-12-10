package cn.rbq108.nextboundarycornerstone.motion.gravity;

import cn.rbq108.nextboundarycornerstone.body.collision.CompoundCollisionMath;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Step-and-slide in deck coordinates. The same normal owns the entire step. */
final class DeckWalk {
    static final double SPEED = .215;
    private static final double EPSILON = 1.0e-6;
    private static final double PROBE = 2 * RotorContact.SKIN;

    private DeckWalk() {}

    record Step(Vec3 movement, boolean supported) {}

    static Vec3 tangent(Vec3 vector, Vec3 normal) {
        return vector.subtract(normal.scale(vector.dot(normal)));
    }

    static Vec3 intent(Vec3 look, Vec3 right, Vec3 normal, int forward, int strafe) {
        Vec3 forwardOnDeck = tangent(look, normal);
        if (forwardOnDeck.lengthSqr() < EPSILON) forwardOnDeck = normal.cross(tangent(right, normal));
        forwardOnDeck = forwardOnDeck.normalize();
        Vec3 direction = forwardOnDeck.scale(forward).add(forwardOnDeck.cross(normal).scale(strafe));
        return direction.normalize();
    }

    static AABB box(Vec3 center, Vec3 normal, double width, double height) {
        return AABB.ofSize(center, normal.x == 0 ? width : height, normal.y == 0 ? width : height,
                normal.z == 0 ? width : height);
    }

    static Step walk(AABB body, List<AABB> obstacles, Vec3 desired, Vec3 normal, double stepHeight) {
        var shapes = obstacles.stream().map(Shapes::create).toList();
        Vec3 flat = clip(body, shapes, desired);
        Step best = settle(body, shapes, flat, normal, stepHeight);
        if (stepHeight <= 0 || flat.distanceToSqr(desired) < EPSILON) return best;

        Vec3 lift = clip(body, shapes, normal.scale(stepHeight));
        if (lift.lengthSqr() < EPSILON) return best;
        Vec3 raised = clip(body.move(lift), shapes, desired);
        if (raised.dot(desired) <= flat.dot(desired) + EPSILON) return best;
        Step stepped = settle(body, shapes, lift.add(raised), normal, stepHeight + lift.length());
        return stepped.supported() ? stepped : best;
    }

    private static Step settle(AABB body, List<VoxelShape> shapes, Vec3 motion, Vec3 normal, double range) {
        Vec3 probe = normal.scale(-range - PROBE);
        Vec3 down = clip(body.move(motion), shapes, probe);
        if (down.distanceToSqr(probe) < EPSILON * EPSILON) return new Step(motion, false);
        return new Step(motion.add(down).add(normal.scale(RotorContact.SKIN)), true);
    }

    private static Vec3 clip(AABB body, List<VoxelShape> shapes, Vec3 motion) {
        return CompoundCollisionMath.clip(List.of(body), shapes, motion);
    }
}
