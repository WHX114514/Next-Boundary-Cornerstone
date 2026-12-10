package cn.rbq108.nextboundarycornerstone.motion.gravity;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.List;

public final class ArtificialGravityTests {
    private static final Vec3 CENTER = FrameKinematics.LOCAL_CENTER;
    private static final Vec3 FOUR = CENTER.add(4, 0, 0);
    private static final Vec3 EIGHT = CENTER.add(8, 0, 0);
    private static final double EPSILON = 1.0e-8;

    public static void main(String[] args) {
        constantRotation();
        tiltedRotation();
        acceleratingAndBraking();
        translationAndSampling();
        movingSurfaceContacts();
        walkAcrossDeck();
        turnOnDeck();
        overload();
        System.out.println("Artificial gravity kinematics and contact checks passed");
    }

    private static void turnOnDeck() {
        var up = new Vector3f(-2, .35f, 1).normalize();
        var view = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), up).rotateX((float) Math.toRadians(35));
        var initial = view.transform(new Vector3f(0, 0, 1));
        for (int step = 0; step < 18; step++) {
            DeckLook.turn(view, up, 10, 0);
            require(Math.abs(view.transform(new Vector3f(1, 0, 0)).dot(up)) < 1e-5,
                    "a mouse turn never rolls the view relative to the deck");
        }
        var turned = view.transform(new Vector3f(0, 0, 1));
        require(Math.abs(turned.dot(up) - initial.dot(up)) < 1e-5, "yaw preserves pitch");
        var oldHeading = new Vector3f(initial).fma(-initial.dot(up), up).normalize();
        var newHeading = new Vector3f(turned).fma(-turned.dot(up), up).normalize();
        require(oldHeading.dot(newHeading) < -.99999f, "a 180 degree turn reverses the walking heading");

        DeckLook.turn(view, up, 0, 180);
        var down = view.transform(new Vector3f(0, 0, 1));
        require(Math.abs(down.dot(up) + Math.sin(Math.toRadians(89))) < 1e-5,
                "looking down stops at the deck-relative pitch limit");
        DeckLook.turn(view, up, 0, -180);
        var sky = view.transform(new Vector3f(0, 0, 1));
        require(Math.abs(sky.dot(up) - Math.sin(Math.toRadians(89))) < 1e-5,
                "looking back up does not invert the view");
    }

    private static void constantRotation() {
        double step = Math.toRadians(6);
        var history = new FrameKinematics.History();
        var origin = new Vec3(10_000_000, 64, 10_000_000);
        history.sample(10, pose(origin, 0));
        history.sample(11, pose(origin, step));
        history.sample(12, pose(origin, step * 2));
        double factor = 2 * (1 - Math.cos(step));
        close(history.down(CENTER), Vec3.ZERO);
        close(history.down(FOUR), new Vec3(4 * factor, 0, 0));
        close(history.down(EIGHT), new Vec3(8 * factor, 0, 0));
        close(history.velocity(EIGHT), new Vec3(-Math.sin(step * 2), 0, -Math.cos(step * 2)).scale(8 * step));
        close(history.current.toLocal(history.current.toWorld(EIGHT)), EIGHT);
    }

    private static void acceleratingAndBraking() {
        var start = new FrameKinematics.History();
        start.sample(0, pose(Vec3.ZERO, 0));
        start.sample(1, pose(Vec3.ZERO, 0));
        start.sample(2, pose(Vec3.ZERO, .15));
        require(start.down(EIGHT).z > 1, "spin-up gives acceleration opposite the deck's turn");
        var stop = new FrameKinematics.History();
        stop.sample(0, pose(Vec3.ZERO, -.15));
        stop.sample(1, pose(Vec3.ZERO, 0));
        stop.sample(2, pose(Vec3.ZERO, 0));
        require(stop.down(EIGHT).z < -1, "braking reverses the tangential apparent load");
        stop.sample(3, pose(Vec3.ZERO, 0));
        close(stop.down(EIGHT), Vec3.ZERO);
        close(stop.velocity(EIGHT), Vec3.ZERO);
    }

    private static void tiltedRotation() {
        var direction = new Vec3(2, -1, 3).normalize();
        var point = new Vec3(3, 5, -2);
        var radial = point.subtract(direction.scale(point.dot(direction)));
        double step = .13;
        var motion = new FrameKinematics.History();
        for (int i = 0; i < 3; i++) {
            var rotation = new Quaterniond().rotationAxis(i * step, direction.x, direction.y, direction.z);
            motion.sample(i, new FrameKinematics.Pose(Vec3.ZERO,
                    rotate(rotation, 1, 0, 0), rotate(rotation, 0, 1, 0), rotate(rotation, 0, 0, 1)));
        }
        close(motion.down(CENTER.add(point)), radial.scale(2 * (1 - Math.cos(step))));
        require(Math.abs(motion.velocity(CENTER.add(point)).dot(direction)) < EPSILON, "detach velocity stays in the rotation plane");
    }

    private static void translationAndSampling() {
        var motion = new FrameKinematics.History();
        motion.sample(4, pose(Vec3.ZERO, 0));
        motion.sample(5, pose(new Vec3(1, 0, 0), 0));
        motion.sample(6, pose(new Vec3(2, 0, 0), 0));
        motion.sample(6, pose(new Vec3(5, 0, 0), .2));
        close(motion.down(EIGHT), Vec3.ZERO);
        close(motion.velocity(EIGHT), new Vec3(1, 0, 0));
        motion.sample(7, pose(new Vec3(4, 0, 0), 0));
        close(motion.down(EIGHT), new Vec3(-1, 0, 0));
        motion.sample(9, pose(new Vec3(5, 0, 0), 0));
        require(!motion.ready(), "missing tick discards the two derivatives");
        close(motion.velocity(EIGHT), Vec3.ZERO);
        motion.sample(10, pose(new Vec3(20, 0, 0), 0));
        require(motion.previous == null, "discontinuous origin clears the history");
    }

    private static void movingSurfaceContacts() {
        AABB wall = new AABB(5, 0, 0, 5.25, 3, 1);
        AABB body = new AABB(5.75, 1, .1, 6.25, 2, .9);
        var hit = RotorContact.collide(List.of(body), List.of(wall), new Vec3(1.5, 0, 0));
        require(hit != null && hit.face() == Direction.WEST, "sweep catches a thin wall even after crossing it");
        require(hit.correction().x < -1, "clipping puts the body back on its incoming side");
        require(RotorContact.supports(new Vec3(.08, 0, 0), hit.face(), false), "outward acceleration loads the inner wall");
        require(!RotorContact.supports(new Vec3(-.08, 0, 0), hit.face(), false), "the wall cannot pull a player");
        require(!RotorContact.supports(new Vec3(.08, .2, 0), hit.face(), true), "a tangential spike releases the player");
        require(!RotorContact.supports(new Vec3(.006, 0, 0), hit.face(), false)
                && RotorContact.supports(new Vec3(.006, 0, 0), hit.face(), true), "contact hysteresis");
        require(RotorContact.collide(List.of(body.move(0, 0, 2)), List.of(wall), new Vec3(1.5, 0, 0)) == null,
                "broad-phase enclosure alone never creates support");
        var a = new AABB(7, 0, 0, 8, 1, 1);
        var b = a.move(0, 1, 0);
        var acrossSeam = new AABB(6.7, .83, .3, 7.2, 1.03, .7);
        var seamHit = RotorContact.collide(List.of(acrossSeam), List.of(a, b), Vec3.ZERO);
        require(seamHit != null && seamHit.face() == Direction.WEST,
                "an overlap at an internal block seam uses the exterior deck normal");
    }

    private static void walkAcrossDeck() {
        var up = new Vec3(0, 1, 0);
        var look = new Vec3(0, .8, .6);
        var right = new Vec3(-1, 0, 0);
        close(DeckWalk.intent(look, right, up, 1, 0), new Vec3(0, 0, 1));
        require(Math.abs(DeckWalk.intent(look, right, up, 1, 1).length() - 1) < EPSILON,
                "diagonal input keeps the same walking speed");
        close(DeckWalk.intent(up, right, up, 1, 0), new Vec3(0, 0, 1));

        var floor = new AABB(0, 0, 0, 1, 1, 2);
        var adjacent = floor.move(1, 0, 0);
        var step = new AABB(1, 0, 0, 2, 1.5, 2);
        var wall = new AABB(1, 0, 0, 2, 4, 2);
        var body = DeckWalk.box(new Vec3(.69, 1.901, .5), up, .6, 1.8);
        var move = new Vec3(DeckWalk.SPEED, 0, 0);
        var seam = DeckWalk.walk(body, List.of(floor, adjacent), move, up, .5);
        require(seam.supported(), "walking crosses a seam");
        close(seam.movement(), move);
        var climb = DeckWalk.walk(body, List.of(floor, step), move, up, .5);
        require(climb.supported(), "walking climbs a half slab");
        close(climb.movement(), move.add(0, .5, 0));
        var fromStep = body.move(.75, .5, 0);
        var descent = DeckWalk.walk(fromStep, List.of(floor, step), new Vec3(-.76, 0, 0), up, .5);
        require(descent.supported(), "walking descends onto the lower deck");
        close(descent.movement(), new Vec3(-.76, -.5, 0));
        var slide = DeckWalk.walk(body, List.of(floor, wall), move.add(0, 0, .15), up, .5);
        require(slide.supported() && slide.movement().x < .011 && slide.movement().z > .149, "wall clipping preserves slide");
        var edge = DeckWalk.walk(body, List.of(floor), new Vec3(.7, 0, 0), up, .5);
        require(!edge.supported() && edge.movement().x > .69, "walk beyond the footprint releases support");
    }

    private static void overload() {
        var history = new FrameKinematics.History();
        for (int i = 0; i < 3; i++) history.sample(i, pose(Vec3.ZERO, i * .2));
        var inner = history.down(FOUR);
        var outer = history.down(EIGHT);
        require(RotorContact.supports(inner, Direction.WEST, true), "the inner deck stays below its load limit");
        require(!RotorContact.supports(outer, Direction.WEST, true), "the outer deck overloads at the same rotation rate");
        require(RotorContact.reading(outer, Direction.WEST).status()
                == cn.rbq108.nextboundarycornerstone.api.MovingGravityReading.Status.OVERLOAD, "instrument agrees with overload");
        var nearLimit = new Vec3(.22, 0, 0);
        require(RotorContact.supports(nearLimit, Direction.WEST, true)
                && !RotorContact.supports(nearLimit, Direction.WEST, false), "overload has a lower reacquisition limit");
    }

    private static FrameKinematics.Pose pose(Vec3 origin, double angle) {
        double sin = Math.sin(angle);
        double cos = Math.cos(angle);
        return new FrameKinematics.Pose(origin, new Vec3(cos, 0, -sin), new Vec3(0, 1, 0), new Vec3(sin, 0, cos));
    }

    private static Vec3 rotate(Quaterniond rotation, double x, double y, double z) {
        var coordinate = rotation.transform(new Vector3d(x, y, z));
        return new Vec3(coordinate.x, coordinate.y, coordinate.z);
    }

    private static void close(Vec3 actual, Vec3 expected) {
        require(actual.distanceTo(expected) < EPSILON, "expected " + expected + " but got " + actual);
    }

    private static void require(boolean passed, String description) {
        if (!passed) throw new AssertionError(description);
    }
}
