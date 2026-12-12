import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Generates a grenade-sized, fragment-dominant preset from the existing high-explosive emitter schemas. */
public final class FragmentationGen {
    private FragmentationGen() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2) {
            throw new IllegalArgumentException("FragmentationGen <output-cornerstone-root> [source-cornerstone-root]");
        }
        Path root = Path.of(args[0]).toAbsolutePath().normalize();
        Path source = args.length == 2 ? Path.of(args[1]).toAbsolutePath().normalize() : root;
        var body = emitters(source, "high_explosive");
        var smoke = emitters(source, "high_explosive_smoke").get("06  Fire-lit rising smoke");
        Gen.RNG.setSeed(1081726);
        Map<String, List<Object>> presets = new LinkedHashMap<>();
        for (boolean near : new boolean[]{true, false}) {
            for (boolean zeroGravity : new boolean[]{false, true}) {
                String suffix = (near ? "" : "_lite") + (zeroGravity ? "_zero_g" : "");
                for (boolean vacuum : new boolean[]{false, true}) {
                    for (boolean surface : new boolean[]{false, true}) {
                        List<Object> layers = new ArrayList<>();
                        layers.add(flash(body.get("01  White-hot flash"), near));
                        layers.add(flame(body.get("02  Billowing fireball"), near, vacuum));
                        layers.add(fragments(body.get("05  Trailing ember arcs"), body.get("02  Billowing fireball"), near));
                        layers.add(sparks(body.get("04  Gold streaks"), near));
                        for (Object layer : layers) {
                            var emitter = Gen.cast(layer);
                            Gen.applyEnvironment(emitter, vacuum, zeroGravity);
                            if (surface) surface(emitter);
                        }
                        presets.put("fragmentation" + (surface ? "_surface" : "")
                                + (vacuum ? "_vacuum" : "") + suffix, layers);
                    }
                }
                var puff = smoke(smoke, near);
                Gen.applyEnvironment(puff, false, zeroGravity);
                presets.put("fragmentation_smoke" + suffix, List.of(puff));
            }
        }
        Path textures = root.resolve("src/main/resources/assets/" + Gen.NS + "/textures/effect");
        Files.createDirectories(textures);
        Gen.Textures.write(textures, "blast_fragment", 32, (x, y) -> {
            // A sharp, asymmetric metal chip; alpha blended, with no emissive halo.
            float mask = y > -0.8f && y < 0.8f && x > -0.4f + y * 0.15f
                    && x < 0.35f - y * 0.35f ? 1 : 0;
            float shade = x > -0.05f ? 1 : 0.6f;
            return new float[]{shade, shade, shade, mask};
        });
        Gen.writePresets(root, Gen.NS, presets);
    }

    /** The caller rotates local +Y to the collision normal. Only the flash keeps that local frame. */
    private static void surface(Map<String, Object> emitter) {
        String name = (String) Gen.path(emitter, "data.name");
        if (name.contains("detonation flash")) {
            // A camera-facing quad pivots into the wall at oblique / rolled views.
            Gen.set(emitter, "renderer.facingMode", "EMITTER_TRANSFORM_XZ");
            Gen.set(emitter, "startRotation", Gen.list3(Gen.c(0), Gen.c(0), Gen.c(0)));
            return;
        }
        // Rotating the surface frame must not rotate gravity or drag for moving particles.
        Gen.set(emitter, "simulationSpace", "World");
        if (name.contains("Compact grenade flame")) {
            // Photon renders quad vertices at +/- size, despite using size/2 for its collision box.
            // The full rendered half-diagonal is 0.52 * 1.5 * sqrt(2) < 1.11 blocks.
            // Keep the entire puff outside the face and send it only out of the surface.
            Gen.put(Gen.cast(Gen.path(emitter, "data.transform")), "localPosition", Gen.floats(0, 1.2f, 0));
            Gen.set(emitter, "physics.hasCollision", (byte) 1);
            Gen.set(emitter, "physics.removedWhenCollided", (byte) 1);
            Object arc = Gen.deepCopy(Gen.path(emitter, "data.config.shape.shape.data.shapeArc"));
            Gen.set(emitter, "shape.shape", Gen.map("type", "cone", "data", Gen.map(
                    "angle", 65f, "radius", 0.04f, "radiusThickness", 1f, "arc", 360f, "shapeArc", arc)));
        }
    }

    private static Map<String, Map<String, Object>> emitters(Path root, String name) throws Exception {
        Object[] data = Nbt.read(root.resolve("src/main/resources/assets/" + Gen.NS + "/fx/" + name + ".fx"));
        var objects = (Nbt.ListTag) Gen.path(Gen.cast(data[1]), "fxData.fxObjects");
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (Object object : objects.items()) {
            var emitter = Gen.cast(object);
            result.put((String) Gen.path(emitter, "data.name"), emitter);
        }
        return result;
    }

    private static Map<String, Object> flash(Map<String, Object> template, boolean near) {
        var emitter = Gen.clone(template, "01  Grenade detonation flash", 0, 0, 0);
        Gen.texture(emitter, "blast_glow", true, new float[]{1.6f, 1.35f, 1.05f});
        Gen.burst(emitter, 1, 0);
        Gen.set(emitter, "maxParticles", 1);
        Gen.set(emitter, "startLifetime", Gen.c(4));
        Gen.set(emitter, "startSpeed", Gen.c(0));
        Gen.set(emitter, "startSize", Gen.size3(Gen.c(near ? 1.05 : 0.85)));
        Gen.set(emitter, "sizeOverLifetime.size", Gen.size3(Gen.curve(0, 1, 0, 0.7, 0.15, 1, 1, 0.25)));
        Gen.set(emitter, "colorOverLifetime.color", Gen.gradient(
                new float[]{0, 1, 0.35f, 0.9f, 1, 0}, new float[]{0, 1, 0.9f, 0.7f, 1, 1, 0.5f, 0.2f}));
        return emitter;
    }

    private static Map<String, Object> flame(Map<String, Object> template, boolean near, boolean vacuum) {
        var emitter = Gen.clone(template, "01b  Compact grenade flame", 0, 0, 0);
        Gen.texture(emitter, "blast_fire", true, new float[]{1.5f, 1.2f, 0.9f});
        Gen.burst(emitter, near ? 3 : 2, 0);
        Gen.set(emitter, "maxParticles", near ? 3 : 2);
        Gen.set(emitter, "startLifetime", vacuum ? Gen.rc(3, 5) : Gen.rc(4, 7));
        Gen.set(emitter, "startSpeed", Gen.rc(1.8, 3));
        Gen.set(emitter, "startSize", Gen.size3(near ? Gen.rc(0.38, 0.52) : Gen.rc(0.3, 0.42)));
        Gen.set(emitter, "startRotation", Gen.list3(Gen.c(0), Gen.c(0), Gen.rc(0, 360)));
        Gen.set(emitter, "sizeOverLifetime.size", Gen.size3(Gen.curve(0, 1.5f, 0, 0.7, 0.3, 1, 1, 0.3)));
        Gen.set(emitter, "colorOverLifetime.color", Gen.gradient(
                new float[]{0, 1, 0.4f, 0.8f, 1, 0},
                new float[]{0, 1, 0.85f, 0.35f, 0.45f, 1, 0.4f, 0.08f, 1, 0.4f, 0.08f, 0.01f}));
        Gen.set(emitter, "physics.gravity", Gen.c(0));
        Gen.set(emitter, "physics.friction", Gen.c(0.9));
        Gen.sphere(emitter, 0.06f);
        return emitter;
    }

    private static Map<String, Object> fragments(Map<String, Object> template,
                                                Map<String, Object> rotationTemplate, boolean near) {
        var emitter = Gen.clone(template, "02  Steel fragments", 0, 0, 0);
        Gen.texture(emitter, "blast_fragment", false, null);
        Gen.set(emitter, "renderer.renderMode", "Billboard");
        Gen.set(emitter, "renderer.orderInLayer", 1);
        Gen.burst(emitter, near ? 32 : 12, 0);
        Gen.set(emitter, "maxParticles", near ? 32 : 12);
        Gen.set(emitter, "trails._enable", (byte) 0);
        Gen.set(emitter, "startLifetime", Gen.rc(4, 7));
        Gen.set(emitter, "startSpeed", Gen.rc(30, 46));
        Gen.set(emitter, "startSize", Gen.size3(Gen.rc(0.045, 0.10)));
        Gen.set(emitter, "startRotation", Gen.list3(Gen.c(0), Gen.c(0), Gen.rc(0, 360)));
        Gen.set(emitter, "rotationOverLifetime", Gen.rotation(
                Gen.path(rotationTemplate, "data.config.rotationOverLifetime"), -10, 10));
        Gen.set(emitter, "sizeOverLifetime.size", Gen.size3(Gen.curve(0, 1, 0, 1, 0.8, 1, 1, 0.5)));
        Gen.set(emitter, "colorOverLifetime.color", Gen.gradient(
                new float[]{0, 1, 0.75f, 1, 1, 0},
                new float[]{0, 0.8f, 0.78f, 0.72f, 0.2f, 0.55f, 0.56f, 0.58f, 1, 0.35f, 0.36f, 0.38f}));
        Gen.set(emitter, "physics.gravity", Gen.c(0.65));
        Gen.set(emitter, "physics.friction", Gen.c(0.985));
        Gen.set(emitter, "physics.hasCollision", (byte) 1);
        Gen.set(emitter, "physics.bounceRate", Gen.c(0.35));
        Gen.set(emitter, "physics.collidedFriction", Gen.c(0.85));
        Gen.sphere(emitter, 0.06f);
        return emitter;
    }

    private static Map<String, Object> sparks(Map<String, Object> template, boolean near) {
        var emitter = Gen.clone(template, "03  Brief fragment glints", 0, 0, 0);
        Gen.texture(emitter, "blast_spark", true, new float[]{1.15f, 1.05f, 0.85f});
        Gen.burst(emitter, near ? 6 : 2, 0);
        Gen.set(emitter, "maxParticles", near ? 6 : 2);
        Gen.set(emitter, "trails._enable", (byte) 0);
        Gen.set(emitter, "startLifetime", Gen.rc(2, 4));
        Gen.set(emitter, "startSpeed", Gen.rc(34, 52));
        Gen.set(emitter, "startSize", Gen.size3(Gen.rc(0.03, 0.05)));
        Gen.set(emitter, "renderer.velocityScale", 1.2f);
        Gen.set(emitter, "renderer.lengthScale", 1.5f);
        Gen.set(emitter, "sizeOverLifetime.size", Gen.size3(Gen.curve(0, 1, 0, 1, 1, 0.1)));
        Gen.set(emitter, "colorOverLifetime.color", Gen.gradient(
                new float[]{0, 0.8f, 0.4f, 0.5f, 1, 0},
                new float[]{0, 1, 0.92f, 0.7f, 1, 0.8f, 0.45f, 0.15f}));
        Gen.set(emitter, "physics.gravity", Gen.c(0.65));
        Gen.set(emitter, "physics.friction", Gen.c(0.985));
        Gen.set(emitter, "physics.hasCollision", (byte) 1);
        Gen.sphere(emitter, 0.06f);
        return emitter;
    }

    private static Map<String, Object> smoke(Map<String, Object> template, boolean near) {
        var emitter = Gen.clone(template, "04  Small grey puff", 0, 0, 0);
        Gen.texture(emitter, "blast_smoke", false, null);
        Gen.burst(emitter, near ? 3 : 1, 0);
        Gen.set(emitter, "maxParticles", near ? 3 : 1);
        Gen.set(emitter, "startLifetime", Gen.rc(9, 14));
        Gen.set(emitter, "startSpeed", Gen.rc(0.5, 1));
        Gen.set(emitter, "startSize", Gen.size3(Gen.rc(0.12, 0.22)));
        Gen.set(emitter, "sizeOverLifetime.size", Gen.size3(Gen.curve(0, 1.8f, 0, 0.5, 1, 1)));
        Gen.set(emitter, "colorOverLifetime.color", Gen.gradient(
                new float[]{0, 0.22f, 0.4f, 0.15f, 1, 0},
                new float[]{0, 0.5f, 0.49f, 0.46f, 1, 0.4f, 0.4f, 0.4f}));
        Gen.set(emitter, "physics.gravity", Gen.c(-0.04));
        Gen.set(emitter, "physics.friction", Gen.c(0.9));
        Gen.set(emitter, "noise", Gen.map("_enable", (byte) 0));
        Gen.sphere(emitter, 0.12f);
        return emitter;
    }
}
