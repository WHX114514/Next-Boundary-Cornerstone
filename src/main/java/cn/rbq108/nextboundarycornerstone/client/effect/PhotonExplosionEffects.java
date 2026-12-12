package cn.rbq108.nextboundarycornerstone.client.effect;

import cn.rbq108.nextboundarycornerstone.effect.ExplosionPlaybackBudget.Playback;
import cn.rbq108.nextboundarycornerstone.effect.ExplosionSurface;
import cn.rbq108.nextboundarycornerstone.effect.ExplosionVisualOptions;
import cn.rbq108.nextboundarycornerstone.main;
import com.lowdragmc.lowdraglib2.client.RenderTargetScope;
import com.lowdragmc.lowdraglib2.client.scene.ImmediateWorldSceneRenderer;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.OffscreenSurface;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.UISurface;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.FXSceneOptions;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class PhotonExplosionEffects {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int WARMUP_SIZE = 128;
    private static final String DEBRIS_PRESET = "high_explosive_debris";
    private static final Set<String> WARMUP_PRESETS = Set.of("high_explosive", "high_explosive_smoke",
            "high_explosive_ground_dust", "fragmentation", "fragmentation_smoke");
    private static final FXSceneOptions WARMUP_SCENE = new FXSceneOptions() {
        @Override
        public boolean isBloomEnabled() {
            return PhotonConfig.INSTANCE.enableBloom.get();
        }

        @Override
        public boolean isDynamicLightsEnabled() {
            return false;
        }

        @Override
        public boolean isEffectsEnabled() {
            return false;
        }
    };
    private static final List<ResourceLocation> TEXTURES = List.of(
            "glow", "spark", "smoke", "fire", "flare", "ring", "ember", "trail").stream()
            .map(name -> id("textures/effect/blast_" + name + ".png")).toList();
    private static final Map<ResourceLocation, FX> CACHE = new HashMap<>();
    private static final List<FX> WARMUP_EFFECTS = new ArrayList<>();
    private static boolean texturesReady;

    private PhotonExplosionEffects() {}

    static void reload(ResourceManager resources) {
        CACHE.clear();
        WARMUP_EFFECTS.clear();
        texturesReady = TEXTURES.stream().allMatch(texture -> resources.getResource(texture).isPresent());
        if (!texturesReady) return;

        var namespaces = new HashSet<String>();
        for (var file : resources.listResources("fx", PhotonExplosionEffects::isExplosionFile).keySet()) {
            String path = file.getPath();
            var resource = file.withPath(path.substring("fx/".length(), path.length() - ".fx".length()));
            FX fx = load(resource);
            CACHE.put(resource, fx);
            namespaces.add(resource.getNamespace());
            if (fx != null && isWarmupPreset(resource) && fx.getFxData().timeline().isEmpty()
                    && !fx.getFxData().objects().isEmpty()
                    && fx.getFxData().objects().stream().allMatch(ParticleEmitter.class::isInstance)) {
                WARMUP_EFFECTS.add(fx);
            }
        }

        var textures = resources.listResources("textures/effect", texture -> namespaces.contains(texture.getNamespace())
                && texture.getPath().startsWith("textures/effect/blast_") && texture.getPath().endsWith(".png"));
        var textureManager = Minecraft.getInstance().getTextureManager();
        for (var texture : textures.keySet()) {
            textureManager.getTexture(texture).getId();
        }
    }

    private static boolean isExplosionFile(ResourceLocation file) {
        String path = file.getPath();
        return path.endsWith(".fx") && (main.MODID.equals(file.getNamespace())
                && (path.startsWith("fx/high_explosive") || path.startsWith("fx/fragmentation"))
                || path.equals("fx/" + DEBRIS_PRESET + ".fx") || path.startsWith("fx/" + DEBRIS_PRESET + "_"));
    }

    private static boolean isWarmupPreset(ResourceLocation resource) {
        String path = resource.getPath();
        return main.MODID.equals(resource.getNamespace()) && WARMUP_PRESETS.contains(path)
                || path.equals(DEBRIS_PRESET);
    }

    static void warmupRenderer(Minecraft client) {
        if (WARMUP_EFFECTS.isEmpty()) return;

        try {
            renderWarmup(client);
        } catch (RuntimeException exception) {
            LOGGER.warn("Could not warm up the Photon explosion renderer", exception);
        } finally {
            WARMUP_EFFECTS.clear();
        }
    }

    private static void renderWarmup(Minecraft client) {
        // Use Photon's editor particle manager so this never adds particles to the active level.
        var level = new TrackedDummyWorld();
        var particles = new PhotonParticleManager(WARMUP_SCENE);
        var renderer = new ImmediateWorldSceneRenderer(level);
        var runtimes = new ArrayList<FXRuntime>();
        boolean scissorEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        try (var ignored = RenderTargetScope.capture()) {
            level.setParticleManager(particles);
            particles.setLevel(level);
            renderer.setParticleManager(particles);
            renderer.setCameraLookAt(new Vector3f(0, 1, 4), new Vector3f(), new Vector3f(0, 1, 0));
            for (var fx : WARMUP_EFFECTS) {
                var runtime = fx.createRuntime();
                runtimes.add(runtime);
                runtime.emit(() -> level);
            }
            // The first tick drains the emitter queue; subsequent ticks populate sparks and trails.
            for (int i = 0; i < 4; i++) {
                particles.tickInternal();
            }
            var surface = new OffscreenSurface(client.getWindow().getWindow(), WARMUP_SIZE, WARMUP_SIZE,
                    WARMUP_SIZE, WARMUP_SIZE);
            try (var ignoredSurface = UISurface.push(surface)) {
                // Photon uses the active surface to find the output for its post-processing passes.
                surface.target().clear(Minecraft.ON_OSX);
                surface.target().bindWrite(true);
                renderer.render(new PoseStack(), 0, 0, surface.guiScaledWidth(), surface.guiScaledHeight(), 0, 0);
            } finally {
                surface.destroy();
            }
        } finally {
            runtimes.forEach(runtime -> runtime.destroy(true));
            particles.clear();
            renderer.releaseResource();
            RenderSystem.setProjectionMatrix(projection, sorting);
            if (!scissorEnabled) GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(main.MODID, path);
    }

    private static FX resolve(ResourceLocation resource) {
        if (!texturesReady) return null;
        if (!CACHE.containsKey(resource)) {
            var resources = Minecraft.getInstance().getResourceManager();
            var file = resource.withPath("fx/" + resource.getPath() + ".fx");
            CACHE.put(resource, resources.getResource(file).isPresent() ? load(resource) : null);
        }
        return CACHE.get(resource);
    }

    private static FX load(ResourceLocation resource) {
        // This cache is invalidated by our reload listener independently of Photon's cache.
        return FXHelper.getFX(resource, false);
    }

    static Playback play(ClientLevel level, Vec3 position, boolean near, ExplosionVisualOptions options, boolean fragmentation) {
        String suffix = options.zeroGravity() ? "_zero_g" : "";
        BlockHitResult contact = fragmentation ? ExplosionSurface.findContact(level, position) : null;
        String preset = fragmentation ? (contact == null ? "fragmentation" : "fragmentation_surface") : "high_explosive";
        String body = preset + (options.vacuum() ? "_vacuum" : "") + (near ? "" : "_lite") + suffix;
        FX fx = resolve(id(body));
        if (fx == null || fx.getFxData().objects().isEmpty()) return null;
        List<FXRuntime> runtimes = new ArrayList<>();
        Quaternionf orientation = contact == null ? null : new Quaternionf().rotationTo(new Vector3f(0, 1, 0),
                Vec3.atLowerCornerOf(contact.getDirection().getNormal()).toVector3f());
        emit(runtimes, fx, level, position, orientation);
        // Add-on debris shares this explosion's foreground slot and is optional.
        options.debris().ifPresent(base -> {
            ResourceLocation resource = ResourceLocation.fromNamespaceAndPath(base.getNamespace(),
                    base.getPath() + (options.vacuum() ? "_vacuum" : "") + (near ? "" : "_lite") + suffix);
            emit(runtimes, resolve(resource), level, position, null);
        });
        BlockHitResult surface = fragmentation ? null : ExplosionSurface.find(level, position, options.vacuum());
        if (surface != null) {
            Vec3 normal = Vec3.atLowerCornerOf(surface.getDirection().getNormal());
            String effect = (options.vacuum() ? "high_explosive_surface_ejecta" : "high_explosive_ground_dust")
                    + (near ? "" : "_lite") + suffix;
            Quaternionf rotation = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), normal.toVector3f());
            emit(runtimes, resolve(id(effect)), level, surface.getLocation().add(normal.scale(0.03)), rotation);
        }
        return playback(runtimes);
    }

    static Playback playSmoke(ClientLevel level, Vec3 position, boolean near, ExplosionVisualOptions options, boolean fragmentation) {
        if (options.vacuum()) return null;
        String preset = fragmentation ? "fragmentation" : "high_explosive";
        FX fx = resolve(id(preset + "_smoke" + (near ? "" : "_lite")
                + (options.zeroGravity() ? "_zero_g" : "")));
        if (fx == null) return null;
        List<FXRuntime> runtimes = new ArrayList<>();
        emit(runtimes, fx, level, position, null);
        return playback(runtimes);
    }

    private static void emit(List<FXRuntime> runtimes, FX fx, ClientLevel level, Vec3 position, Quaternionf rotation) {
        if (fx == null || fx.getFxData().objects().isEmpty()) return;
        FXRuntime runtime = fx.createRuntime();
        runtime.root.updatePos(position.toVector3f());
        if (rotation != null) runtime.root.updateRotation(rotation);
        runtime.emit(() -> level);
        runtimes.add(runtime);
    }

    private static Playback playback(List<FXRuntime> runtimes) {
        return new Playback() {
            @Override
            public boolean finished() {
                return runtimes.stream().allMatch(runtime -> !runtime.isValid() || runtime.isFinished());
            }

            @Override
            public void stop() {
                runtimes.forEach(runtime -> runtime.destroy(true));
            }
        };
    }
}
