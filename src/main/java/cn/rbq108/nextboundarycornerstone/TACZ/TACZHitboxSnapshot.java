package cn.rbq108.nextboundarycornerstone.TACZ;

import cn.rbq108.nextboundarycornerstone.body.SegmentedAABB;
import cn.rbq108.nextboundarycornerstone.body.SegmentedHitboxes;
import com.tacz.guns.config.common.OtherConfig;
import com.tacz.guns.util.HitboxHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Keep the vanilla box coordinates for other TaCZ callers and carry the precise geometry alongside them. */
public final class TACZHitboxSnapshot extends AABB {
    private final ResourceKey<Level> dimension;
    private final SegmentedAABB segments;

    public TACZHitboxSnapshot(Player player, AABB vanilla) {
        super(vanilla.minX, vanilla.minY, vanilla.minZ, vanilla.maxX, vanilla.maxY, vanilla.maxZ);
        dimension = player.level().dimension();
        segments = (SegmentedAABB) SegmentedHitboxes.forHitQuery(player);
    }

    public static SegmentedAABB forHit(Player target, Entity owner) {
        if (target instanceof ServerPlayer && owner instanceof ServerPlayer shooter
                && OtherConfig.SERVER_HITBOX_LATENCY_FIX.get()) {
            // Match HitboxHelper's latency rounding and let it clamp to its available history.
            int ticks = Mth.floor(shooter.connection.latency() / 1000.0 * 20.0 + 0.5);
            AABB historical = HitboxHelper.getBoundingBox(target, ticks);
            if (historical instanceof TACZHitboxSnapshot snapshot && snapshot.dimension.equals(target.level().dimension())) {
                return snapshot.segments;
            }
        }
        return (SegmentedAABB) SegmentedHitboxes.forHitQuery(target);
    }
}
