package cn.rbq108.nextboundarycornerstone.client.effect;

import cn.rbq108.nextboundarycornerstone.effect.ExplosionPlaybackBudget.Playback;
import cn.rbq108.nextboundarycornerstone.effect.ExplosionVisualOptions;
import cn.rbq108.nextboundarycornerstone.effect.ExplosionSurface;
import cn.rbq108.nextboundarycornerstone.main;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class PhotonExplosionEffects {
    private static final List<ResourceLocation> TEXTURES = List.of(
            "glow", "spark", "smoke", "fire", "flare", "ring", "ember", "trail").stream()
            .map(name -> id("textures/effect/blast_" + name + ".png")).toList();
    private static final Map<ResourceLocation, FX> CACHE = new HashMap<>();
    private static boolean resolved;
    private static boolean texturesReady;

    private PhotonExplosionEffects() {}

    static void prepare() {
        if (!resolved) {
            var resources = Minecraft.getInstance().getResourceManager();
            texturesReady = TEXTURES.stream().allMatch(texture -> resources.getResource(texture).isPresent());
            resolved = true;
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(main.MODID, path);
    }

    private static FX resolve(ResourceLocation resource) {
        prepare();
        if (!texturesReady) return null;
        if (!CACHE.containsKey(resource)) {
            var file = ResourceLocation.fromNamespaceAndPath(resource.getNamespace(), "fx/" + resource.getPath() + ".fx");
            CACHE.put(resource, Minecraft.getInstance().getResourceManager().getResource(file).isPresent()
                    ? FXHelper.getFX(resource) : null);
        }
        return CACHE.get(resource);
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

    static void invalidateResources() {
        CACHE.clear();
        resolved = false;
        texturesReady = false;
    }
}
