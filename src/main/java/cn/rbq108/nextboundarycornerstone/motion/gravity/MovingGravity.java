package cn.rbq108.nextboundarycornerstone.motion.gravity;

import cn.rbq108.nextboundarycornerstone.body.collision.CompoundCollisionMath;
import cn.rbq108.nextboundarycornerstone.body.collision.SegmentedPhysics;
import cn.rbq108.nextboundarycornerstone.api.MovingFrameProvider;
import cn.rbq108.nextboundarycornerstone.api.MovingGravityReading;
import cn.rbq108.nextboundarycornerstone.motion.FlightAim;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Player support and motion for dimensions with a registered moving-frame provider. */
public final class MovingGravity {
    private static final double MAX_SWEEP = 8;
    private static final double KICK_SPEED = .12;
    private static final Map<ResourceKey<Level>, MovingFrameProvider> PROVIDERS = new ConcurrentHashMap<>();
    private static final Map<Level, WorldState> WORLDS = new ConcurrentHashMap<>();

    private MovingGravity() {}

    public static void registerEvents() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, MovingGravity::serverTick);
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> WORLDS.remove(event.getLevel()));
    }

    public static void registerNetwork(PayloadRegistrar registrar) {
        if (!PROVIDERS.isEmpty()) RotorNetwork.register(registrar);
    }

    public static void registerProvider(ResourceKey<Level> dimension, MovingFrameProvider provider) {
        if (PROVIDERS.putIfAbsent(dimension, provider) != null) {
            throw new IllegalStateException("A moving-frame provider is already registered for " + dimension.location());
        }
    }

    static boolean hasProvider(Level level) {
        return PROVIDERS.containsKey(level.dimension());
    }

    public static MovingGravityReading readGravity(Entity frame, Vec3 point, Direction face) {
        Level level = frame.level();
        var provider = PROVIDERS.get(level.dimension());
        if (provider == null || frame.isRemoved() || !level.tickRateManager().runsNormally()) return null;
        var history = WORLDS.computeIfAbsent(level, ignored -> new WorldState(provider)).frame(frame);
        return history.ready() ? RotorContact.reading(history.down(point), face) : null;
    }

    public static double limitPropulsion(Player player, double propulsionLimit) {
        var state = state(player);
        if (state == null || state.inheritedSpeed <= propulsionLimit) return propulsionLimit;
        // Once inherited momentum has been spent, propulsion cannot restore it above the normal limit.
        state.inheritedSpeed = Math.min(state.inheritedSpeed, player.getDeltaMovement().length());
        return Math.max(propulsionLimit, state.inheritedSpeed);
    }

    /** The adapter may suppress its own collision for the local player once the protocol is available. */
    public static boolean ownsClientCollision(Player player) {
        if (!player.level().isClientSide || !player.isLocalPlayer() || !SegmentedPhysics.enabled(player)) return false;
        var provider = PROVIDERS.get(player.level().dimension());
        return provider != null && provider.allowsSupport(player) && ClientMovingGravity.connected(player);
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

    static void clientTick(Player player, boolean kickPressed, int forward, int strafe) {
        Level level = player.level();
        MovingFrameProvider provider = PROVIDERS.get(level.dimension());
        if (provider == null || !level.tickRateManager().runsNormally()) return;
        var world = WORLDS.computeIfAbsent(level, ignored -> new WorldState(provider));
        var state = world.players.get(player);
        if (state != null) {
            state.forward = forward;
            state.strafe = strafe;
        }
        world.tick(player);
        world.prune(level);
        state = world.players.get(player);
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

    public static float walkingSpeed(Player player) {
        var state = state(player);
        return state == null || state.support == null ? 0 : (float) state.relativeMotion.length();
    }

    static void receive(Player player, RotorNetwork.State packet) {
        MovingFrameProvider provider = PROVIDERS.get(player.level().dimension());
        if (provider == null || !player.level().isClientSide || !player.isLocalPlayer()) return;
        var world = WORLDS.computeIfAbsent(player.level(), ignored -> new WorldState(provider));
        var state = world.players.computeIfAbsent(player, ignored -> new PlayerState(player.position()));
        var previousDeck = state.support;
        state.support = packet.rotor() == null ? null : new Support(packet.rotor(), packet.contactOrVelocity(), packet.face());
        if (previousDeck != null && state.support != null && previousDeck.rotor.equals(state.support.rotor)
                && previousDeck.face == state.support.face && previousDeck.contact.distanceToSqr(state.support.contact) < .0025) return;
        state.up = null;
        state.velocity = Vec3.ZERO;
        state.relativeMotion = Vec3.ZERO;
        state.inheritedSpeed = state.support == null ? packet.contactOrVelocity().length() : 0;
        state.position = packet.position();
        player.setPos(state.position);
        player.setDeltaMovement(state.support == null ? packet.contactOrVelocity() : Vec3.ZERO);
    }

    static void walk(ServerPlayer player, RotorNetwork.Walk packet) {
        var state = state(player);
        if (state == null || state.support == null || !state.support.rotor.equals(packet.rotor())) return;
        Vec3 direction = packet.direction(state.support.face);
        state.walkStopped |= direction.lengthSqr() == 0 && state.walkIntent.lengthSqr() != 0;
        state.walkIntent = direction;
        state.lastWalkInput = player.level().getGameTime();
    }

    static void kick(ServerPlayer player, UUID rotor) {
        var world = WORLDS.get(player.level());
        var state = world == null ? null : world.players.get(player);
        if (state != null && state.support != null && state.support.rotor.equals(rotor)
                && SegmentedPhysics.enabled(player) && world.provider.allowsSupport(player)) {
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
        MovingFrameProvider provider = PROVIDERS.get(level.dimension());
        if (provider == null) return;
        WorldState world = WORLDS.get(level);
        for (Player player : level.players()) {
            if (!(player instanceof ServerPlayer serverPlayer)) continue;
            if (SegmentedPhysics.enabled(player) && RotorNetwork.connected(serverPlayer.connection)) {
                if (world == null) world = WORLDS.computeIfAbsent(level, ignored -> new WorldState(provider));
                world.tick(player);
            } else if (world != null) {
                world.clearSupport(player);
            }
        }
        if (world != null) world.prune(level);
    }

    private static FrameKinematics.Pose readPose(MovingFrameProvider provider, Entity frame) {
        Vec3 center = FrameKinematics.LOCAL_CENTER;
        Vec3 origin = provider.toWorld(frame, center);
        return new FrameKinematics.Pose(origin,
                provider.toWorld(frame, center.add(1, 0, 0)).subtract(origin),
                provider.toWorld(frame, center.add(0, 1, 0)).subtract(origin),
                provider.toWorld(frame, center.add(0, 0, 1)).subtract(origin));
    }

    private record Support(UUID rotor, Vec3 contact, Direction face) {
        Vec3 center(Player player) {
            return contact.add(RotorContact.face(face).scale(player.getDimensions(Pose.STANDING).height() / 2 + RotorContact.SKIN));
        }
    }

    private record Collision(FrameKinematics.History history, RotorContact.Hit hit, Entity rotor) {}

    private static final class PlayerState {
        Vec3 position;
        Vec3 velocity = Vec3.ZERO;
        Vec3 relativeMotion = Vec3.ZERO;
        Vec3 walkIntent = Vec3.ZERO;
        Vec3 up;
        Support support;
        RotorNetwork.Walk sentWalk;
        boolean kickDown;
        boolean clientDrift;
        boolean walkStopped;
        double inheritedSpeed;
        long lastSync;
        long lastWalkInput;
        int forward, strafe;
        int releaseDelay;

        PlayerState(Vec3 position) { this.position = position; }
    }

    private static final class WorldState {
        final MovingFrameProvider provider;
        final Map<Entity, FrameKinematics.History> frames = new IdentityHashMap<>();
        final Map<Player, PlayerState> players = new IdentityHashMap<>();

        WorldState(MovingFrameProvider provider) { this.provider = provider; }

        void prune(Level level) {
            frames.entrySet().removeIf(entry -> entry.getKey().isRemoved() || entry.getValue().tick < level.getGameTime() - 1);
            players.keySet().removeIf(player -> player.isRemoved() || player.level() != level || !SegmentedPhysics.enabled(player));
        }

        void tick(Player player) {
            if (!SegmentedPhysics.enabled(player)) {
                clearSupport(player);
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
            var candidates = provider.findFrames(level, player.getBoundingBox().expandTowards(from.subtract(player.position())).inflate(.5));
            if ((state.support != null || !candidates.isEmpty()) && !provider.allowsSupport(player)) {
                clearSupport(player);
                return;
            }
            if (state.support != null) {
                if (continueSupport(player, state, candidates)) return;
                // Once confirmed by the server, keep the contact while the client waits for
                // the assembly or a corrected pose. The server alone decides loss of load.
                if (level.isClientSide) return;
                release(player, state, false);
                state.position = player.position();
                return;
            }
            resolveContact(player, state, from, candidates);
            if (state.releaseDelay > 0) state.releaseDelay--;
            state.position = player.position();
        }

        void clearSupport(Player player) {
            var state = players.remove(player);
            if (state != null && state.support != null && player instanceof ServerPlayer) {
                state.support = null;
                sync(player, state, player.getDeltaMovement());
            }
        }

        private FrameKinematics.History frame(Entity rotor) {
            var history = frames.computeIfAbsent(rotor, ignored -> new FrameKinematics.History());
            long time = rotor.level().getGameTime();
            if (history.tick != time) {
                history.sample(time, readPose(provider, rotor));
                rotor.level().getProfiler().incrementCounter("cornerstone_rotor_poses");
            }
            return history;
        }

        private boolean continueSupport(Player player, PlayerState state, List<? extends Entity> candidates) {
            Support deck = state.support;
            for (var rotor : candidates) {
                if (!rotor.getUUID().equals(deck.rotor)) continue;
                var history = frame(rotor);
                Vec3 normal = RotorContact.face(deck.face);
                if (history.previous != null) state.velocity = history.velocity(deck.center(player))
                        .add(history.current.worldDirection(state.relativeMotion));
                if (!player.level().isClientSide && !RotorContact.supports(history.down(deck.contact), deck.face, true)) return false;
                Vec3 direction = walkingDirection(player, state, history, normal);
                if (direction.lengthSqr() == 0) {
                    state.relativeMotion = Vec3.ZERO;
                    if (fitsDeck(provider, rotor, player, deck) && stand(player, state, history)) return true;
                    break;
                }
                return walkDeck(rotor, player, state, history, normal, direction.scale(DeckWalk.SPEED));
            }
            return false;
        }

        private Vec3 walkingDirection(Player player, PlayerState state, FrameKinematics.History history, Vec3 normal) {
            long tick = player.level().getGameTime();
            if (!player.level().isClientSide) return tick - state.lastWalkInput <= 10 ? state.walkIntent : Vec3.ZERO;
            if (!ClientMovingGravity.canWalk(player)) return Vec3.ZERO;
            Vec3 input = Vec3.ZERO;
            if (state.forward != 0 || state.strafe != 0) {
                var look = history.current.localDirection(FlightAim.rotate(player, 0, 0, 1));
                var right = history.current.localDirection(FlightAim.rotate(player, -1, 0, 0));
                input = DeckWalk.intent(look, right, normal, state.forward, state.strafe);
            }
            var packet = RotorNetwork.Walk.from(state.support.rotor, input);
            if (!packet.equals(state.sentWalk) || input.lengthSqr() > 0 && tick - state.lastWalkInput >= 4) {
                PacketDistributor.sendToServer(packet);
                state.sentWalk = packet;
                state.lastWalkInput = tick;
            }
            return packet.direction(state.support.face);
        }

        private boolean walkDeck(Entity rotor, Player player, PlayerState state, FrameKinematics.History history,
                                 Vec3 normal, Vec3 desired) {
            Support deck = state.support;
            AABB body = standingBox(player, deck, normal);
            double stepHeight = .5 * player.getScale();
            AABB area = body.expandTowards(desired).inflate(Math.abs(normal.x) * stepHeight + .004,
                    Math.abs(normal.y) * stepHeight + .004, Math.abs(normal.z) * stepHeight + .004);
            var step = DeckWalk.walk(body, provider.collisionBoxes(rotor, area), desired, normal, stepHeight);
            var next = new Support(deck.rotor, deck.contact.add(step.movement()), deck.face);
            if (!step.supported() && player.level().isClientSide) {
                state.relativeMotion = Vec3.ZERO;
                return stand(player, state, history);
            }
            state.support = next;
            state.relativeMotion = DeckWalk.tangent(step.movement(), normal);
            if (!stand(player, state, history)) {
                state.support = deck;
                state.relativeMotion = Vec3.ZERO;
                return stand(player, state, history);
            }
            return step.supported() && (player.level().isClientSide
                    || RotorContact.supports(history.down(next.contact), next.face, true));
        }

        private void resolveContact(Player player, PlayerState state, Vec3 from, List<? extends Entity> candidates) {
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
                    var hit = RotorContact.collide(body, provider.collisionBoxes(rotor, area), motion);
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
                    if (fitsDeck(provider, nearest.rotor, player, state.support) && stand(player, state, history)) {
                        state.inheritedSpeed = 0;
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
            if (history.previous != null) state.velocity = history.velocity(deck.center(player))
                    .add(history.current.worldDirection(state.relativeMotion));
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            if (player instanceof ServerPlayer serverPlayer) {
                // Keep vanilla's last-good positions in the same coordinate system as the carried player.
                serverPlayer.connection.resetPosition();
                if (state.walkStopped || state.clientDrift && player.level().getGameTime() - state.lastSync >= 5) {
                    sync(player, state, Vec3.ZERO);
                    state.walkStopped = false;
                }
            }
            return true;
        }

        void release(Player player, PlayerState state, boolean kick) {
            if (state.support == null) return;
            Vec3 velocity = state.velocity;
            if (kick && state.up != null) velocity = velocity.add(state.up.scale(KICK_SPEED));
            state.support = null;
            state.up = null;
            state.releaseDelay = 4;
            state.relativeMotion = Vec3.ZERO;
            state.walkIntent = Vec3.ZERO;
            state.sentWalk = null;
            state.walkStopped = false;
            state.inheritedSpeed = velocity.length();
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

    private static boolean fitsDeck(MovingFrameProvider provider, Entity rotor, Player player, Support support) {
        Vec3 normal = RotorContact.face(support.face);
        var standing = standingBox(player, support, normal);
        Vec3 probe = normal.scale(-2 * RotorContact.SKIN);
        AABB belowFeet = standing.move(probe);
        boolean supported = false;
        for (var box : provider.collisionBoxes(rotor, standing.expandTowards(probe))) {
            if (CompoundCollisionMath.overlaps(standing, box)) return false;
            if (CompoundCollisionMath.overlaps(belowFeet, box)) supported = true;
        }
        return supported;
    }

    private static AABB standingBox(Player player, Support support, Vec3 normal) {
        var dimensions = player.getDimensions(Pose.STANDING);
        return DeckWalk.box(support.center(player), normal, dimensions.width(), dimensions.height());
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
