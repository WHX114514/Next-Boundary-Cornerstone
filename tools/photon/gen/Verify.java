import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Static checks for the generated Photon presets. No Minecraft/Photon dependencies. */
public final class Verify {
    static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    static Object at(Object root, String path) { return Gen.path(Gen.cast(root), path); }
    static double number(Object root, String path) { return ((Number) at(root, path)).doubleValue(); }

    static void textures(Object value, Map<String, Path> roots) throws Exception {
        if (value instanceof Map<?,?> map) {
            for (var entry : map.entrySet()) {
                if (entry.getKey().equals("texture")) {
                    String[] resource = ((String) entry.getValue()).split(":",2);
                    if (roots.containsKey(resource[0])) {
                        Path texture = roots.get(resource[0]).resolve("src/main/resources/assets/" + resource[0] + "/" + resource[1]);
                        require(Files.isRegularFile(texture), "Missing texture " + texture);
                        var image = ImageIO.read(texture.toFile());
                        require(image != null && image.getColorModel().hasAlpha(), "RGBA PNG " + texture);
                    }
                }
                textures(entry.getValue(), roots);
            }
        } else if (value instanceof Nbt.ListTag list) {
            for (Object item : list.items()) {
                require(Nbt.typeOf(item) == list.elemType(), "Mixed NBT list");
                textures(item, roots);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2) throw new IllegalArgumentException("Verify <cornerstone-root> [fighting-root]");
        Map<String, Path> roots = new LinkedHashMap<>();
        roots.put(Gen.NS, Path.of(args[0]));
        if (args.length == 2) roots.put("next_boundary_fighting", Path.of(args[1]));
        Set<String> ids = new HashSet<>();
        int checked = 0;
        for (var root : roots.entrySet()) {
            Path directory = root.getValue().resolve("src/main/resources/assets/" + root.getKey() + "/fx");
            try (var files = Files.list(directory)) {
                for (Path file : files.filter(p -> p.getFileName().toString().startsWith("high_explosive") && p.toString().endsWith(".fx")).sorted().toList()) {
                    String name = file.getFileName().toString().replace(".fx", "");
                    Object[] fx = Nbt.read(file);
                    Object[] project = Nbt.read(root.getValue().resolve("tools/photon/" + name + ".fxproj"));
                    require(fx[0].equals("") && fx[2].equals(true), "Compressed anonymous FX root");
                    require(project[0].equals("") && project[2].equals(false), "Plain anonymous project root");
                    require(number(fx[1],"version") == 5 && number(project[1],"meta.version_num") == 5, "Format version");
                    require(at(fx[1],"fxData").equals(at(project[1],"data.fx.fxData")), "Project differs: " + name);
                    var emitters = ((Nbt.ListTag) at(fx[1],"fxData.fxObjects")).items();
                    require(!emitters.isEmpty(), "Empty FX " + name);
                    boolean body = root.getKey().equals(Gen.NS) && !name.contains("smoke") && !name.contains("dust") && !name.contains("ejecta");
                    boolean ember = false, falling = false;
                    for (Object emitter : emitters) {
                        String emitterName = (String) at(emitter,"data.name");
                        require(ids.add((String) at(emitter,"data.transform.id")), "Duplicate UUID " + name);
                        Object config = at(emitter,"data.config");
                        require(number(config,"looping") == 0, "Looping " + name);
                        var bursts = ((Nbt.ListTag) at(config,"emission.bursts.payload")).items();
                        require(bursts.size() == 1, "Burst count " + name);
                        Object burst = bursts.getFirst();
                        require(number(config,"duration") == number(burst,"time") + 1, "Burst duration " + name);
                        double count = number(burst,"count.data.number");
                        require(number(config,"maxParticles") >= count * (number(config,"trails._enable") == 1 ? 2 : 1), "Budget " + name);
                        if (emitterName.equals("05  Trailing ember arcs")) {
                            ember = true;
                            require(number(config,"trails._enable") == 1, "Ember trails disabled");
                            require(at(config,"renderer.renderMode").equals("Billboard"), "Ember render mode");
                            require(at(config,"trails.trailType").equals("TRAIL"), "Trail type");
                            require(count == (name.contains("_lite") ? 6 : 16), "Ember count " + name);
                        }
                        if (body) {
                            require(!emitterName.contains("smoke") && !emitterName.contains("cinders") && !emitterName.contains("Ground shock"), "Lingering/ground layer in foreground");
                            if (name.contains("vacuum")) require(!emitterName.contains("Shock shell"), "Vacuum shock shell");
                        }
                        if (number(config,"physics._enable") == 1) {
                            double gravity = number(config,"physics.gravity.data.number");
                            if (gravity > 0) falling = true;
                            if (name.endsWith("_zero_g")) require(gravity == 0, "Gravity in zero-G: " + name + "/" + emitterName);
                            if (name.contains("vacuum") || name.contains("surface_ejecta")) {
                                require(number(config,"physics.friction.data.number") == 1, "Drag in vacuum: " + name);
                                require(gravity >= 0, "Buoyancy in vacuum: " + name);
                            }
                        }
                    }
                    if (body) require(ember, "Missing near/lite ember layer " + name);
                    if ((body || name.contains("debris")) && !name.endsWith("_zero_g")) require(falling, "Missing gravity variant " + name);
                    textures(fx[1], roots);
                    checked++;
                }
            }
        }
        require(checked == (args.length == 2 ? 28 : 20), "Missing preset(s): " + checked);
        System.out.println("VFX_VERIFY_PASS presets=" + checked + " uniqueEmitters=" + ids.size());
    }
}
