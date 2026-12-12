package cn.rbq108.nextboundarycornerstone.effect;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;

public final class ExplosionSurface {
    private ExplosionSurface() {}

    /** Closest nearby collision face for light placement, independent of atmosphere or camera. */
    @Nullable
    public static BlockHitResult findContact(Level level, Vec3 position) {
        BlockHitResult surface = find(level, position, true);
        return surface != null && position.distanceToSqr(surface.getLocation()) <= 0.8 * 0.8 ? surface : null;
    }

    @Nullable
    public static BlockHitResult find(Level level, Vec3 position, boolean vacuum) {
        BlockHitResult closest = null;
        Direction[] directions = vacuum ? Direction.values() : new Direction[]{Direction.DOWN};
        for (Direction direction : directions) {
            Vec3 from = vacuum ? position : position.add(0, 0.15, 0);
            Vec3 end = from.add(Vec3.atLowerCornerOf(direction.getNormal()).scale(vacuum ? 1.5 : 2.5));
            if (!level.hasChunkAt(BlockPos.containing(from)) || !level.hasChunkAt(BlockPos.containing(end))) continue;
            BlockHitResult hit = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.BLOCK || hit.isInside()
                    || (!vacuum && hit.getDirection() != Direction.UP)) continue;
            if (closest == null || position.distanceToSqr(hit.getLocation()) < position.distanceToSqr(closest.getLocation()))
                closest = hit;
        }
        return closest;
    }
}
