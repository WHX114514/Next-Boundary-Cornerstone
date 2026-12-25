package cn.rbq108.nextboundarycornerstone.client.effect;

import cn.rbq108.nextboundarycornerstone.effect.ExplosionParticles;
import cn.rbq108.nextboundarycornerstone.effect.ExplosionPlaybackBudget;
import cn.rbq108.nextboundarycornerstone.effect.ExplosionVisualOptions;
import cn.rbq108.nextboundarycornerstone.main;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Optional;

/** Forge-native preset using the shared blast textures, with no Photon 2 runtime dependency. */
@Mod.EventBusSubscriber(modid = main.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientExplosionEffects {
    private static final ExplosionPlaybackBudget BUDGET = new ExplosionPlaybackBudget();
    private static long lastTick = Long.MIN_VALUE;
    private static ClientLevel lastLevel;
    private static int bursts;
    private static SpriteSet glowSprites;
    private static SpriteSet sparkSprites;
    private static SpriteSet shardSprites;
    private static SpriteSet smokeSprites;

    private ClientExplosionEffects() {}

    @Mod.EventBusSubscriber(modid = main.MODID, value = Dist.CLIENT)
    public static final class Cleanup {
        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            clear();
        }

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            var client = Minecraft.getInstance();
            if (lastLevel != client.level) {
                clear();
                lastLevel = client.level;
            }
            BUDGET.tick();
        }
    }

    private static void clear() {
        BUDGET.clear();
        lastLevel = null;
        lastTick = Long.MIN_VALUE;
        bursts = 0;
    }

    @SubscribeEvent
    public static void providers(RegisterParticleProvidersEvent event) {
        event.registerSpecial(ExplosionParticles.HIGH_EXPLOSIVE.get(), (type, level, x, y, z, dx, dy, dz) -> {
            boolean space = level.dimension().location().toString().equals("next_boundary_industry:space");
            play(level, x, y, z, new ExplosionVisualOptions(space, space, Optional.empty()), false);
            return null;
        });
        event.registerSpecial(ExplosionParticles.CONTEXTUAL_HIGH_EXPLOSIVE.get(), (options, level, x, y, z, dx, dy, dz) -> {
            play(level, x, y, z, options, false);
            return null;
        });
        event.registerSpecial(ExplosionParticles.FRAGMENTATION.get(), (options, level, x, y, z, dx, dy, dz) -> {
            play(level, x, y, z, new ExplosionVisualOptions(options.vacuum(), options.zeroGravity(), Optional.empty()), true);
            return null;
        });
        event.registerSpriteSet(ExplosionParticles.GLOW.get(), sprites -> {
            glowSprites = sprites;
            return provider(sprites, 0);
        });
        event.registerSpriteSet(ExplosionParticles.SPARK.get(), sprites -> {
            sparkSprites = sprites;
            return provider(sprites, 1);
        });
        event.registerSpriteSet(ExplosionParticles.SHARD.get(), sprites -> {
            shardSprites = sprites;
            return provider(sprites, 2);
        });
        event.registerSpriteSet(ExplosionParticles.SMOKE.get(), sprites -> {
            smokeSprites = sprites;
            return provider(sprites, 3);
        });
    }

    private static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites, int kind) {
        return (type, level, x, y, z, dx, dy, dz) -> new BlastParticle(level, x, y, z, dx, dy, dz, sprites, kind, false, false);
    }

    private static void play(ClientLevel level, double x, double y, double z,
                             ExplosionVisualOptions options, boolean fragmentation) {
        var client = Minecraft.getInstance();
        double distance = client.gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z);
        if (distance > 4096) return;
        if (lastLevel != level || lastTick != level.getGameTime()) {
            lastLevel = level;
            lastTick = level.getGameTime();
            bursts = 0;
        }
        if (bursts++ >= 2) return;
        var quality = client.options.particles().get();
        if (quality == ParticleStatus.MINIMAL) {
            if (fragmentation) {
                level.addParticle(ParticleTypes.CRIT, true, x, y, z, 0, 0.05, 0);
            } else {
                level.addParticle(ParticleTypes.EXPLOSION, x, y, z, 0, 0, 0);
            }
            return;
        }
        boolean vacuum = options.vacuum();
        boolean zeroG = options.zeroGravity();
        int count = distance < 576 && quality == ParticleStatus.ALL
                ? (fragmentation ? 14 : 24)
                : (fragmentation ? 7 : 10);

        if (!fragmentation && glowSprites != null) {
            client.particleEngine.add(new BlastParticle(level, x, y, z, 0, 0, 0, glowSprites, 0, vacuum, zeroG));
        }
        for (int i = 0; i < count; i++) {
            double dx = level.random.nextGaussian();
            double dy = level.random.nextGaussian();
            double dz = level.random.nextGaussian();
            double length = Math.max(.001, Math.sqrt(dx * dx + dy * dy + dz * dz));
            double ux = dx / length, uy = dy / length, uz = dz / length;
            if (sparkSprites != null) {
                double speed = fragmentation ? (0.35 + level.random.nextDouble() * 0.25) : 0.8;
                client.particleEngine.add(new BlastParticle(level, x, y, z, ux * speed, uy * speed, uz * speed,
                        sparkSprites, 1, vacuum, zeroG));
            }
            if (shardSprites != null && i % (fragmentation ? 2 : 3) == 0) {
                double speed = fragmentation ? 0.32 : 0.22;
                client.particleEngine.add(new BlastParticle(level, x, y, z, dx * speed, dy * speed, dz * speed,
                        shardSprites, 2, vacuum, zeroG));
            }
            // Vacuum suppresses sustained smoke plumes; zero gravity prevents upward buoyancy drift.
            if (!vacuum && smokeSprites != null && i % (fragmentation ? 4 : 2) == 0) {
                double lift = zeroG ? uy * 0.04 : (0.04 + Math.abs(dy) * 0.04);
                client.particleEngine.add(new BlastParticle(level, x + dx * 0.2, y + dy * 0.2, z + dz * 0.2,
                        dx * 0.04, lift, dz * 0.04, smokeSprites, 3, vacuum, zeroG));
            }
        }
    }

    private static final class BlastParticle extends TextureSheetParticle {
        private final int kind;
        private final float initialSize;

        private BlastParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz,
                              SpriteSet sprites, int kind, boolean vacuum, boolean zeroGravity) {
            super(level, x, y, z);
            this.kind = kind;
            xd = dx;
            yd = dy;
            zd = dz;
            lifetime = kind == 0 ? (vacuum ? 6 : 8) : kind == 3 ? 35 + random.nextInt(15) : 12 + random.nextInt(10);
            quadSize = initialSize = kind == 0 ? 3f : kind == 3 ? .8f : kind == 1 ? .12f : .09f;
            gravity = zeroGravity ? 0f : (kind == 2 ? .5f : 0f);
            friction = vacuum ? .99f : (kind == 3 ? .96f : .9f);
            hasPhysics = kind != 0;
            pickSprite(sprites);
            if (kind == 3) setColor(.3f, .29f, .27f);
            else if (vacuum && kind == 0) setColor(1f, .92f, .78f);
            else setColor(1f, .8f, .45f);
        }

        @Override
        public void tick() {
            super.tick();
            float remaining = Math.max(0, 1 - (float) age / lifetime);
            alpha = remaining * (kind == 3 ? .7f : 1f);
            quadSize = initialSize * (kind == 3 ? 1 + (1 - remaining) * 2 : remaining);
        }

        @Override
        protected int getLightColor(float partialTick) {
            return kind == 3 ? super.getLightColor(partialTick) : 0xF000F0;
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }
}
