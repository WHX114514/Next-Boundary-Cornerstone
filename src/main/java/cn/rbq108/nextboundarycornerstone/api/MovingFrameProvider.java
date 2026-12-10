package cn.rbq108.nextboundarycornerstone.api;

import cn.rbq108.nextboundarycornerstone.motion.gravity.MovingGravity;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Supplies the motion and geometry of local moving structures on both logical sides. */
public interface MovingFrameProvider {
    /** Register once per dimension during mod construction. */
    static void register(ResourceKey<Level> dimension, MovingFrameProvider provider) {
        MovingGravity.registerProvider(dimension, provider);
    }

    /** Check before suppressing an adapter's collision for one of its frames. */
    static boolean usesCornerstoneCollision(Player player) {
        return MovingGravity.ownsClientCollision(player);
    }

    default boolean allowsSupport(Player player) { return true; }

    /** Return nearby loaded entities. Their UUIDs identify the frames across logical sides. */
    List<? extends Entity> findFrames(Level level, AABB worldArea);

    /** Transform a point using the frame's latest game-tick pose. */
    Vec3 toWorld(Entity frame, Vec3 localPoint);

    /** Query intersecting collision boxes in local coordinates with a bounded amount of work. */
    List<AABB> collisionBoxes(Entity frame, AABB localArea);
}
