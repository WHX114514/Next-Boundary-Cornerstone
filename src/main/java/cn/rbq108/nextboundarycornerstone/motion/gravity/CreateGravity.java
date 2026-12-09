package cn.rbq108.nextboundarycornerstone.motion.gravity;

import cn.rbq108.nextboundarycornerstone.body.collision.CompoundCollisionMath;
import cn.rbq108.nextboundarycornerstone.body.collision.SegmentedPhysics;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** All Create references live in the version-gated integration. Each level owns its tick state. */
public final class CreateGravity {
    private static final double MAX_SWEEP = 8;
    private static final int MAX_QUERY_CELLS = 4096;
    private static final double KICK_SPEED = .12;
    private static final Map<Level, WorldState> WORLDS = new ConcurrentHashMap<>();

    private CreateGravity() {}

    public static void registerEvents() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CreateGravity::serverTick);
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> WORLDS.remove(event.getLevel()));
    }

    public static void registerNetwork(PayloadRegistrar registrar) {
        RotorNetwork.register(registrar);
    }

    /** On the client we take over these pairs only when both endpoints negotiated the integration. */
    public static boolean ownsClientCollision(AbstractContraptionEntity entity, Player player) {
        return player.level().isClientSide && player.isLocalPlayer() && isRotor(entity)
                && SegmentedPhysics.enabled(player) && ClientRotorGravity.connected(player);
    }

    public static boolean supportedPlayer(Player player) {
        PlayerState state = state(player);
        return state != null && state.support != null && SegmentedPhysics.enabled(player);
    }

    public static void noteClientPosition(ServerPlayer player, double x, double y, double z) {
        var state = state(player);
        if (state == null || state.support == null) return;
        double tolerance = Math.max(.75, state.velocity.length() * 3);
        state.clientDrift = player.distanceToSqr(x, y, z) > tolerance * tolerance;
    }

    static void clientTick(Player player, boolean kickPressed) {
        Level level = player.level();
        if (!level.tickRateManager().runsNormally()) return;
        var world = WORLDS.computeIfAbsent(level, ignored -> new WorldState());
        world.tick(player);
        world.prune(level);
        var state = world.players.get(player);
        if (state != null && kickPressed && !state.kickDown && state.support != null && state.up != null) {
            PacketDistributor.sendToServer(new RotorNetwork.Kick(state.support.rotor));
            world.release(player, state, true);
        }
        if (state != null) state.kickDown = kickPressed;
    }

    static Vec3 clientUp(Player player) {
        PlayerState state = state(player);
        return state == null || state.support == null ? null : state.up;
    }

    static void receive(Player player, RotorNetwork.State packet) {
        if (!player.level().isClientSide || !player.isLocalPlayer()) return;
        var world = WORLDS.computeIfAbsent(player.level(), ignored -> new WorldState());
        var state = world.players.computeIfAbsent(player, ignored -> new PlayerState(player.position()));
        state.support = packet.rotor() == null ? null : new Support(packet.rotor(), packet.contactOrVelocity(), packet.face());
        state.up = null;
        state.velocity = Vec3.ZERO;
        state.position = packet.position();
        player.setPos(state.position);
        player.setDeltaMovement(state.support == null ? packet.contactOrVelocity() : Vec3.ZERO);
    }

    static void kick(ServerPlayer player, UUID rotor) {
        var world = WORLDS.get(player.level());
        var state = world == null ? null : world.players.get(player);
        if (state != null && state.support != null && state.support.rotor.equals(rotor) && SegmentedPhysics.enabled(player)) {
            world.release(player, state, true);
        }
    }

    public static void reset(Player player) {
        var world = WORLDS.get(player.level());
        if (world != null) world.players.remove(player);
    }

    private static PlayerState state(Player player) {
        var world = WORLDS.get(player.level());
        return world == null ? null : world.players.get(player);
    }

    private static void serverTick(LevelTickEvent.Post event) {
        Level level = event.getLevel();
        if (level.isClientSide || !level.tickRateManager().runsNormally()) return;
        WorldState world = WORLDS.get(level);
        for (Player player : level.players()) {
            if (player instanceof ServerPlayer serverPlayer && SegmentedPhysics.enabled(player)
                    && RotorNetwork.connected(serverPlayer.connection)) {
                if (world == null) world = WORLDS.computeIfAbsent(level, ignored -> new WorldState());
                world.tick(player);
            }
        }
        if (world != null) world.prune(level);
    }

    private static boolean isRotor(AbstractContraptionEntity entity) {
        return entity instanceof ControlledContraptionEntity && entity.getContraption() instanceof BearingContraption;
    }

    private static FrameKinematics.Pose readPose(AbstractContraptionEntity rotor) {
        Vec3 center = FrameKinematics.LOCAL_CENTER;
        Vec3 origin = rotor.toGlobalVector(center, 1);
        return new FrameKinematics.Pose(origin,
                rotor.toGlobalVector(center.add(1, 0, 0), 1).subtract(origin),
                rotor.toGlobalVector(center.add(0, 1, 0), 1).subtract(origin),
                rotor.toGlobalVector(center.add(0, 0, 1), 1).subtract(origin));
    }

    private record Support(UUID rotor, Vec3 contact, Direction face) {
        Vec3 center(Player player) {
            return contact.add(RotorContact.face(face).scale(player.getDimensions(Pose.STANDING).height() / 2 + RotorContact.SKIN));
        }
    }

    private record Collision(FrameKinematics.History history, RotorContact.Hit hit, AbstractContraptionEntity rotor) {}

    private static final class PlayerState {
        Vec3 position;
        Vec3 velocity = Vec3.ZERO;
        Vec3 up;
        Support support;
        boolean kickDown;
        boolean clientDrift;
        long lastSync;
        int releaseDelay;

        PlayerState(Vec3 position) { this.position = position; }
    }

    private static final class WorldState {
        final Map<AbstractContraptionEntity, FrameKinematics.History> frames = new IdentityHashMap<>();
        final Map<Player, PlayerState> players = new IdentityHashMap<>();

        void prune(Level level) {
            frames.entrySet().removeIf(entry -> entry.getKey().isRemoved() || entry.getValue().tick < level.getGameTime() - 1);
            players.keySet().removeIf(player -> player.isRemoved() || player.level() != level || !SegmentedPhysics.enabled(player));
        }

        void tick(Player player) {
            if (!SegmentedPhysics.enabled(player)) {
                players.remove(player);
                return;
            }
            PlayerState state = players.computeIfAbsent(player, ignored -> new PlayerState(player.position()));
            var level = player.level();
            Vec3 from = state.position;
            if (state.position.distanceToSqr(player.position()) > MAX_SWEEP * MAX_SWEEP) {
                state.velocity = Vec3.ZERO;
                release(player, state, false);
                from = player.position();
            }
            var candidates = level.getEntitiesOfClass(AbstractContraptionEntity.class,
                    player.getBoundingBox().expandTowards(from.subtract(player.position())).inflate(.5), CreateGravity::isRotor);
            if (state.support != null) {
                if (continueSupport(player, state, candidates)) return;
                // Once confirmed by the server, keep the contact while the client waits for
                // the assembly or a corrected pose. The server alone decides loss of load.
                if (level.isClientSide) return;
                release(player, state, false);
            }
            resolveContact(player, state, from, candidates);
            if (state.releaseDelay > 0) state.releaseDelay--;
            state.position = player.position();
        }

        private FrameKinematics.History frame(AbstractContraptionEntity rotor) {
            var history = frames.computeIfAbsent(rotor, ignored -> new FrameKinematics.History());
            long time = rotor.level().getGameTime();
            if (history.tick != time) {
                history.sample(time, readPose(rotor));
                rotor.level().getProfiler().incrementCounter("cornerstone_rotor_poses");
            }
            return history;
        }

        private boolean continueSupport(Player player, PlayerState state, List<AbstractContraptionEntity> candidates) {
            Support deck = state.support;
            for (var rotor : candidates) {
                if (!rotor.getUUID().equals(deck.rotor)) continue;
                var history = frame(rotor);
                // The client can receive support before it has three samples, or briefly see a different bearing angle.
                boolean loaded = player.level().isClientSide
                        || history.ready() && RotorContact.supports(history.down(deck.contact), deck.face, true);
                if (loaded && fitsDeck(rotor, player, deck) && stand(player, state, history)) return true;
                break;
            }
            return false;
        }

        private void resolveContact(Player player, PlayerState state, Vec3 from, List<AbstractContraptionEntity> candidates) {
            if (candidates.isEmpty()) return;
            var profiler = player.level().getProfiler();
            profiler.push("cornerstone_rotor_contacts");
            try {
                Collision nearest = null;
                for (var rotor : candidates) {
                    var history = frame(rotor);
                    Vec3 to = player.position();
                    Vec3 motion = history.previous == null
                            ? history.current.localDirection(to.subtract(from))
                            : history.current.toLocal(to).subtract(history.previous.toLocal(from));
                    if (motion.lengthSqr() > MAX_SWEEP * MAX_SWEEP) continue;
                    var body = SegmentedPhysics.box(player).pieces().stream().map(history.current::localBox).toList();
                    var area = CompoundCollisionMath.envelope(body).expandTowards(motion.scale(-1)).inflate(RotorContact.SKIN);
                    var hit = RotorContact.collide(body, shapes(rotor, area), motion);
                    if (hit != null && (nearest == null || hit.time() < nearest.hit.time())) {
                        nearest = new Collision(history, hit, rotor);
                    }
                }
                if (nearest == null) return;
                var hit = nearest.hit;
                var history = nearest.history;
                if (state.releaseDelay == 0 && RotorContact.supports(history.down(hit.surfacePoint()), hit.face(), false)
                        && !player.level().isClientSide) {
                    state.support = new Support(nearest.rotor.getUUID(), hit.surfacePoint(), hit.face());
                    if (fitsDeck(nearest.rotor, player, state.support) && stand(player, state, history)) {
                        sync(player, state, Vec3.ZERO);
                        return;
                    }
                    state.support = null;
                }
                place(player, player.position().add(history.current.worldDirection(hit.correction())));
                Vec3 normal = history.current.worldDirection(RotorContact.face(hit.face()));
                Vec3 movement = player.getDeltaMovement();
                double inward = movement.subtract(history.velocity(hit.surfacePoint())).dot(normal);
                if (inward < 0) player.setDeltaMovement(movement.subtract(normal.scale(inward)));
            } finally {
                profiler.pop();
            }
        }

        private boolean stand(Player player, PlayerState state, FrameKinematics.History history) {
            Support deck = state.support;
            Vec3 center = history.current.toWorld(deck.center(player));
            Vec3 position = center.add(0, -player.getBbHeight() / 2, 0);
            if (!place(player, position)) return false;
            state.position = player.position();
            state.up = history.current.worldDirection(RotorContact.face(deck.face));
            if (history.previous != null) state.velocity = history.velocity(deck.contact);
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            if (player instanceof ServerPlayer serverPlayer) {
                // Keep vanilla's last-good positions in the same coordinate system as the carried player.
                serverPlayer.connection.resetPosition();
                if (state.clientDrift && player.level().getGameTime() - state.lastSync >= 10) sync(player, state, Vec3.ZERO);
            }
            return true;
        }

        void release(Player player, PlayerState state, boolean kick) {
            if (state.support == null) return;
            Vec3 velocity = state.velocity;
            if (kick && state.up != null) velocity = velocity.add(state.up.scale(KICK_SPEED));
            state.support = null;
            state.up = null;
            state.releaseDelay = kick ? 4 : 1;
            state.position = player.position();
            player.setDeltaMovement(velocity);
            sync(player, state, velocity);
        }
    }

    private static boolean place(Player player, Vec3 position) {
        Vec3 requested = position.subtract(player.position());
        if (requested.lengthSqr() > MAX_SWEEP * MAX_SWEEP) return false;
        if (requested.lengthSqr() < 1.0e-12) return true;
        Vec3 resolved = SegmentedPhysics.clipMovement(player, requested);
        if (requested.distanceToSqr(resolved) > 1.0e-8) return false;
        player.setPos(position);
        return true;
    }

    private static boolean fitsDeck(AbstractContraptionEntity rotor, Player player, Support support) {
        Vec3 normal = RotorContact.face(support.face);
        Vec3 inside = support.contact.subtract(normal.scale(RotorContact.SKIN));
        Vec3 outside = support.contact.add(normal.scale(RotorContact.SKIN));
        var dimensions = player.getDimensions(Pose.STANDING);
        double width = dimensions.width();
        double height = dimensions.height();
        var standing = AABB.ofSize(support.center(player), normal.x == 0 ? width : height,
                normal.y == 0 ? width : height, normal.z == 0 ? width : height);
        boolean deckPresent = false;
        for (var box : shapes(rotor, standing.expandTowards(inside.subtract(outside).scale(2)))) {
            if (CompoundCollisionMath.overlaps(standing, box)) return false;
            if (box.inflate(1.0e-7).contains(inside) && !box.contains(outside)) deckPresent = true;
        }
        return deckPresent;
    }

    private static List<AABB> shapes(AbstractContraptionEntity rotor, AABB area) {
        BlockPos min = BlockPos.containing(area.minX, area.minY, area.minZ).offset(-1, -1, -1);
        BlockPos max = BlockPos.containing(area.maxX, area.maxY, area.maxZ).offset(1, 1, 1);
        long volume = (long) (max.getX() - min.getX() + 1) * (max.getY() - min.getY() + 1) * (max.getZ() - min.getZ() + 1);
        if (volume > MAX_QUERY_CELLS) return List.of();
        rotor.level().getProfiler().incrementCounter("cornerstone_rotor_block_probes", (int) volume);
        var contraption = rotor.getContraption();
        var blocks = contraption.getBlocks();
        var collisionWorld = contraption.getContraptionWorld();
        var shapes = new ArrayList<AABB>();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            var block = blocks.get(pos);
            if (block == null) continue;
            var shape = block.state().getCollisionShape(collisionWorld, pos, CollisionContext.empty());
            if (!shape.isEmpty()) {
                double x = pos.getX(), y = pos.getY(), z = pos.getZ();
                shape.forAllBoxes((a, b, c, d, e, f) -> {
                    if (area.intersects(a + x, b + y, c + z, d + x, e + y, f + z)) {
                        shapes.add(new AABB(a + x, b + y, c + z, d + x, e + y, f + z));
                    }
                });
            }
        }
        return shapes;
    }

    private static void sync(Player player, PlayerState state, Vec3 velocity) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        state.lastSync = player.level().getGameTime();
        state.clientDrift = false;
        Support support = state.support;
        PacketDistributor.sendToPlayer(serverPlayer, support == null
                ? new RotorNetwork.State(null, velocity, null, player.position())
                : new RotorNetwork.State(support.rotor, support.contact, support.face, player.position()));
    }
}
