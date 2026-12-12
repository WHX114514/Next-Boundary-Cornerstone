package cn.rbq108.nextboundarycornerstone.client.effect;

import cn.rbq108.nextboundarycornerstone.effect.ExplosionParticles;
import cn.rbq108.nextboundarycornerstone.effect.ExplosionVisualOptions;
import cn.rbq108.nextboundarycornerstone.effect.ExplosionPlaybackBudget;
import cn.rbq108.nextboundarycornerstone.main;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.util.Optional;

@EventBusSubscriber(modid = main.MODID, value = Dist.CLIENT)
public final class ClientExplosionEffects {
    private static final int MAX_FALLBACK_PER_TICK = 2;
    private static final boolean HAS_PHOTON = ModList.get().getModContainerById("photon")
            .map(container -> container.getModInfo().getVersion().toString().equals("2.2.8"))
            .orElse(false);
    private static final ExplosionPlaybackBudget BUDGET = new ExplosionPlaybackBudget();
    private static ClientLevel activeLevel;
    private static int fallbackCount;

    private ClientExplosionEffects() {}

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpecial(ExplosionParticles.HIGH_EXPLOSIVE.get(), (type, level, x, y, z, dx, dy, dz) -> {
            // Legacy /particle calls only carry a type. Region-aware callers use the contextual API.
            boolean space = level.dimension().location().toString().equals("next_boundary_industry:space");
            play(level, new Vec3(x, y, z), new ExplosionVisualOptions(space, space, Optional.empty()));
            return null;
        });
        event.registerSpecial(ExplosionParticles.CONTEXTUAL_HIGH_EXPLOSIVE.get(), (options, level, x, y, z, dx, dy, dz) -> {
            play(level, new Vec3(x, y, z), options);
            return null;
        });
        event.registerSpecial(ExplosionParticles.FRAGMENTATION.get(), (options, level, x, y, z, dx, dy, dz) -> {
            play(level, new Vec3(x, y, z),
                    new ExplosionVisualOptions(options.vacuum(), options.zeroGravity(), Optional.empty()), true);
            return null;
        });
    }

    @SubscribeEvent
    public static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            clear();
            if (HAS_PHOTON) {
                PhotonExplosionEffects.reload(resources);
            }
        });
    }

    @SubscribeEvent
    public static void warmup(RenderFrameEvent.Pre event) {
        var client = Minecraft.getInstance();
        if (HAS_PHOTON && client.level != null && client.getOverlay() == null) {
            PhotonExplosionEffects.warmupRenderer(client);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        changeLevel(client.level);
        BUDGET.tick();
        fallbackCount = 0;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        changeLevel(null);
    }

    private static void play(ClientLevel level, Vec3 position, ExplosionVisualOptions options) {
        play(level, position, options, false);
    }

    private static void play(ClientLevel level, Vec3 position, ExplosionVisualOptions options, boolean fragmentation) {
        changeLevel(level);
        BUDGET.tick();
        Minecraft client = Minecraft.getInstance();
        double distance = client.gameRenderer.getMainCamera().getPosition().distanceToSqr(position);
        if (distance > 64 * 64) {
            return;
        }
        ParticleStatus particles = client.options.particles().get();
        if (HAS_PHOTON && distance <= 48 * 48 && particles != ParticleStatus.MINIMAL && BUDGET.canPlay()) {
            boolean near = distance <= 24 * 24 && particles == ParticleStatus.ALL
                    && BUDGET.nearAllowed(level.getGameTime(), position.x, position.y, position.z);
            var playback = PhotonExplosionEffects.play(level, position, near, options, fragmentation);
            if (playback != null) {
                BUDGET.add(near, level.getGameTime(), position.x, position.y, position.z, playback);
                var smoke = PhotonExplosionEffects.playSmoke(level, position, near, options, fragmentation);
                if (smoke != null) BUDGET.addSmoke(smoke);
                return;
            }
        }
        if (fallbackCount < MAX_FALLBACK_PER_TICK) {
            fallbackCount++;
            if (fragmentation) {
                // Keep the no-Photon / overloaded fallback small too; never substitute the large blast sprite.
                for (int i = 0; i < 10; i++) {
                    Vec3 velocity = new Vec3(level.random.nextGaussian(), level.random.nextGaussian(),
                            level.random.nextGaussian()).normalize().scale(0.15 + level.random.nextDouble() * 0.2);
                    level.addParticle(ParticleTypes.CRIT, true, position.x, position.y, position.z,
                            velocity.x, velocity.y, velocity.z);
                }
            } else {
                level.addParticle(ParticleTypes.EXPLOSION, true, position.x, position.y, position.z, 0, 0, 0);
            }
        }
    }

    private static void changeLevel(ClientLevel level) {
        if (activeLevel != level) {
            clear();
            activeLevel = level;
        }
    }

    private static void clear() {
        BUDGET.clear();
        fallbackCount = 0;
    }
}
