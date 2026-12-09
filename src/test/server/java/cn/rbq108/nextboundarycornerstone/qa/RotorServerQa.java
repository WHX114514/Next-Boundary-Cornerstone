package cn.rbq108.nextboundarycornerstone.qa;

import cn.rbq108.nextboundarycornerstone.main;
import cn.rbq108.nextboundarycornerstone.motion.gravity.CreateGravity;
import cn.rbq108.nextboundarycornerstone.motion.gravity.CreateGravityVersion;
import com.mojang.logging.LogUtils;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

@EventBusSubscriber(modid = main.MODID)
public final class RotorServerQa {
    private static final BlockPos BEARING = new BlockPos(8, 90, 8);
    private static final boolean ENABLED = Boolean.getBoolean("cornerstone.qa.rotor");
    private static Fixture fixture;

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        if (!ENABLED) return;
        if (!CreateGravityVersion.supported()) {
            finish(event.getServer(), "FAIL Create compatibility was not enabled");
            return;
        }
        fixture = new Fixture(event.getServer());
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (fixture == null) return;
        try {
            fixture.tick();
        } catch (Exception | AssertionError failure) {
            LogUtils.getLogger().error("Rotor server QA failed", failure);
            finish(event.getServer(), "FAIL " + failure);
        }
    }

    private static final class Fixture {
        private final MinecraftServer server;
        private final ServerLevel level;
        private final long started = System.nanoTime();
        private MechanicalBearingBlockEntity bearing;
        private CreativeMotorBlockEntity motor;
        private int warmup, ticks, blockCount;
        private Vec3 localPilot, localObserver;
        private double p95;
        private long poseSamples, blockProbes;
        private ServerPlayer originalObserver;
        private Phase phase = Phase.WAIT;

        Fixture(MinecraftServer server) {
            this.server = server;
            level = server.overworld();
        }

        void tick() throws Exception {
            require(System.nanoTime() - started < 240_000_000_000L, "timed out in " + phase);
            var pilot = server.getPlayerList().getPlayerByName("RotorPilot");
            var observer = server.getPlayerList().getPlayerByName("RotorObserver");
            if (pilot == null || observer == null) return;
            ticks++;
            switch (phase) {
                case WAIT -> {
                    if (warmup++ == 0) {
                        require(!pilot.isNoGravity() && !observer.isNoGravity(), "Create changed ordinary base gravity");
                        construct();
                    }
                    if (warmup == 20) {
                        bearing.assemble();
                        require(bearing.getMovedContraption() != null, "Create failed to assemble the test rotor");
                        blockCount = bearing.getMovedContraption().getContraption().getBlocks().size();
                        require(blockCount >= 600, "expected a large glued assembly, got " + blockCount);
                    }
                    if (warmup == 31) {
                        warmup(pilot, -1.7);
                        warmup(observer, 1.7);
                    }
                    if (warmup == 45) approach(pilot, observer);
                }
                case LAND -> {
                    if (CreateGravity.supportedPlayer(pilot) && CreateGravity.supportedPlayer(observer)) {
                        localPilot = localCenter(pilot);
                        localObserver = localCenter(observer);
                        next(Phase.STAND);
                    } else if (ticks > 60) {
                        throw new AssertionError("missed wall contact, pilot=" + localCenter(pilot) + " observer="
                                + localCenter(observer) + " bearing speed=" + bearing.getSpeed());
                    }
                }
                case STAND -> {
                    require(CreateGravity.supportedPlayer(pilot) && CreateGravity.supportedPlayer(observer), "lost deck support");
                    require(localPilot.distanceTo(localCenter(pilot)) < .015
                            && localObserver.distanceTo(localCenter(observer)) < .015, "deck contact drifted");
                    if (ticks == 2) server.startRecordingMetrics(result -> {
                        String profile = result.getProfilerResults();
                        poseSamples = counter(profile, "cornerstone_rotor_poses");
                        blockProbes = counter(profile, "cornerstone_rotor_block_probes");
                    }, ignored -> {});
                    if (ticks == 52) server.finishRecordingMetrics();
                    if (ticks == 155) {
                        require(poseSamples >= 40 && poseSamples <= 52, "pose samples were not shared: " + poseSamples);
                        require(blockProbes > 0 && blockProbes < poseSamples * blockCount, "unbounded block probes: " + blockProbes);
                        var samples = server.getTickTimesNanos().clone();
                        Arrays.sort(samples);
                        p95 = samples[94] / 1_000_000.0;
                        Files.writeString(Path.of("../kick"), "");
                        next(Phase.KICK);
                    }
                }
                case KICK -> {
                    require(CreateGravity.supportedPlayer(observer), "pilot kick affected the observer");
                    if (!CreateGravity.supportedPlayer(pilot)) {
                        var rotor = bearing.getMovedContraption();
                        Vec3 outward = rotor.toGlobalVector(new Vec3(1.5, .5, .5), 1)
                                .subtract(rotor.toGlobalVector(new Vec3(.5, .5, .5), 1));
                        Vec3 velocity = pilot.getDeltaMovement();
                        require(velocity.length() > .35 && Math.abs(velocity.dot(outward)) < .3,
                                "kick lost tangential velocity: " + velocity + " radial=" + outward);
                        motor.generatedSpeed.setValue(0);
                        next(Phase.BRAKE);
                    } else require(ticks < 100, "client kick did not reach server");
                }
                case BRAKE -> {
                    if (!CreateGravity.supportedPlayer(observer)) {
                        motor.generatedSpeed.setValue(16);
                        pilot.teleportTo(8, 104, 8);
                        next(Phase.RESTART);
                    } else require(ticks < 40, "braking did not release the observer");
                }
                case RESTART -> {
                    if (ticks == 18) approach(observer, 1.7);
                    if (ticks > 18 && CreateGravity.supportedPlayer(observer)) {
                        bearing.disassemble();
                        next(Phase.DISASSEMBLE);
                    } else require(ticks < 65, "observer could not reacquire the deck");
                }
                case DISASSEMBLE -> {
                    require(ticks < 15 || !CreateGravity.supportedPlayer(observer), "disassembly left support active");
                    if (ticks == 15) {
                        originalObserver = observer;
                        Files.writeString(Path.of("../reconnect"), "");
                        next(Phase.RECONNECT);
                    }
                }
                case RECONNECT -> {
                    if (observer != originalObserver && ticks >= 15) {
                        require(!CreateGravity.supportedPlayer(observer), "reconnect restored old deck support");
                        finish(server, String.format(Locale.ROOT,
                                "PASS players=2 blocks=%d supportedTicks=155 poseSamples=%d blockProbes=%d serverTickP95Ms=%.3f kick brake disassemble reconnect",
                                blockCount, poseSamples, blockProbes, p95));
                    }
                }
            }
        }

        private void construct() {
            for (int x = -1; x <= 2; x++) {
                for (int z = -1; z <= 2; z++) level.setChunkForced(x, z, true);
            }
            BlockPos anchor = BEARING.above();
            var bearingBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:mechanical_bearing"));
            var motorBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"));
            level.setBlockAndUpdate(BEARING, bearingBlock.defaultBlockState().setValue(BearingBlock.FACING, Direction.UP));
            level.setBlockAndUpdate(BEARING.below(), motorBlock.defaultBlockState().setValue(CreativeMotorBlock.FACING, Direction.UP));
            for (int x = 0; x <= 31; x++) {
                for (int z = -11; z <= 11; z++) {
                    if (x < 7 && z != 0) continue;
                    level.setBlockAndUpdate(anchor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
                }
            }
            for (int y = 1; y <= 4; y++) {
                for (int z = -4; z <= 4; z++) level.setBlockAndUpdate(anchor.offset(7, y, z), Blocks.STONE.defaultBlockState());
            }
            level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(anchor.offset(0, 0, -11), anchor.offset(31, 4, 11))));
            bearing = (MechanicalBearingBlockEntity) level.getBlockEntity(BEARING);
            motor = (CreativeMotorBlockEntity) level.getBlockEntity(BEARING.below());
        }

        private Vec3 localCenter(ServerPlayer player) {
            return bearing.getMovedContraption().toLocalVector(player.position().add(0, player.getBbHeight() / 2, 0), 1);
        }

        private void approach(ServerPlayer pilot, ServerPlayer observer) {
            approach(pilot, -1.7);
            approach(observer, 1.7);
            next(Phase.LAND);
        }

        private void approach(ServerPlayer player, double z) {
            var rotor = bearing.getMovedContraption();
            require(Math.abs(bearing.getSpeed()) > 0, "bearing is not powered");
            player.setGameMode(GameType.SURVIVAL);
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(main.BASIC_BACKPACK.get()));
            Vec3 target = rotor.toGlobalVector(new Vec3(6.95, 2.5, z), 1).add(0, -player.getBbHeight() / 2, 0);
            player.teleportTo(target.x, target.y, target.z);
        }

        private void warmup(ServerPlayer player, double z) {
            player.setGameMode(GameType.SURVIVAL);
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(main.BASIC_BACKPACK.get()));
            player.teleportTo(BEARING.getX() + .5, BEARING.getY() + 3, BEARING.getZ() + z);
        }

        private void next(Phase next) {
            phase = next;
            ticks = 0;
        }
    }

    private enum Phase {WAIT, LAND, STAND, KICK, BRAKE, RESTART, DISASSEMBLE, RECONNECT}

    private static void require(boolean condition, String failure) {
        if (!condition) throw new AssertionError(failure);
    }

    private static long counter(String profile, String name) {
        var matches = Pattern.compile("#" + name + " (\\d+)/").matcher(profile);
        long total = 0;
        while (matches.find()) total += Long.parseLong(matches.group(1));
        return total;
    }

    private static void finish(MinecraftServer server, String result) {
        fixture = null;
        LogUtils.getLogger().info("ROTOR_SERVER_QA {}", result);
        try {
            Files.writeString(Path.of("../report.txt"), result + "\n");
        } catch (Exception failure) {
            LogUtils.getLogger().error("Cannot save rotor QA report", failure);
        }
        server.halt(false);
    }
}
