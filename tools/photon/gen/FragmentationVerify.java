import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Checks sizes, fragment dominance, environment variants and editor/export parity. */
public final class FragmentationVerify {
    private FragmentationVerify() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("FragmentationVerify <cornerstone-root>");
        Path root = Path.of(args[0]);
        Path fxDir = root.resolve("src/main/resources/assets/" + Gen.NS + "/fx");
        Set<String> ids = new HashSet<>();
        int checked = 0;
        try (var files = Files.list(fxDir)) {
            for (Path file : files.filter(path -> path.getFileName().toString().startsWith("fragmentation")
                    && path.toString().endsWith(".fx")).toList()) {
                String name = file.getFileName().toString().replace(".fx", "");
                Object[] fx = Nbt.read(file);
                Object[] project = Nbt.read(root.resolve("tools/photon/" + name + ".fxproj"));
                Verify.require(fx[2].equals(true) && project[2].equals(false), "FX/project compression " + name);
                Verify.require(Verify.number(fx[1], "version") == 5, "FX version " + name);
                Verify.require(Verify.at(fx[1], "fxData").equals(Verify.at(project[1], "data.fx.fxData")), "Editor/export parity " + name);
                var emitters = ((Nbt.ListTag) Verify.at(fx[1], "fxData.fxObjects")).items();
                boolean smoke = name.contains("smoke");
                Verify.require(emitters.size() == (smoke ? 1 : 4), "Unexpected layers " + name);
                int fragments = 0, glints = 0;
                for (Object emitter : emitters) {
                    String layer = (String) Verify.at(emitter, "data.name");
                    Verify.require(ids.add((String) Verify.at(emitter, "data.transform.id")), "Duplicate emitter UUID");
                    Object config = Verify.at(emitter, "data.config");
                    var bursts = ((Nbt.ListTag) Verify.at(config, "emission.bursts.payload")).items();
                    Verify.require(bursts.size() == 1 && Verify.number(config, "looping") == 0, "One-shot burst " + name);
                    Object burst = bursts.getFirst();
                    int count = (int) Verify.number(burst, "count.data.number");
                    Verify.require(Verify.number(config, "duration") == Verify.number(burst, "time") + 1, "Duration " + name);
                    Verify.require(Verify.number(config, "maxParticles") >= count, "Particle budget " + name);
                    Verify.require(Verify.number(config, "trails._enable") == 0, "Unexpected luminous trail " + name);
                    if (layer.contains("Grenade detonation flash")) {
                        double lifetime = Verify.number(config, "startLifetime.data.number");
                        Verify.require(lifetime >= 3 && lifetime <= 5, "Flash must be readable but brief");
                        var size = ((Nbt.ListTag) Verify.at(config, "startSize")).items().getFirst();
                        double sizeParameter = Verify.number(size, "data.number");
                        Verify.require(sizeParameter >= 0.8 && sizeParameter <= 1.2, "Grenade flash size parameter");
                        if (name.contains("_surface")) Verify.require(
                                Verify.at(config, "renderer.facingMode").equals("EMITTER_TRANSFORM_XZ"),
                                "Surface flash must follow the collision plane, not the camera");
                    } else if (layer.contains("Compact grenade flame")) {
                        Verify.require(count <= 3 && Verify.number(config, "startLifetime.data.b") <= 7,
                                "Flame must stay compact and short-lived");
                        var size = ((Nbt.ListTag) Verify.at(config, "startSize")).items().getFirst();
                        Verify.require(Verify.number(size, "data.b") <= 0.55, "Oversized flame puff");
                        if (name.contains("_surface")) {
                            var position = ((Nbt.ListTag) Verify.at(emitter, "data.transform.localPosition")).items();
                            Verify.require(((Number) position.get(1)).doubleValue() >= 1.19, "Flame billboard intersects surface");
                            Verify.require(Verify.at(config, "shape.shape.type").equals("cone"), "Flame must expand out of the wall");
                            var growth = ((Nbt.ListTag) Verify.at(config, "sizeOverLifetime.size")).items().getFirst();
                            double halfDiagonal = Verify.number(size, "data.b")
                                    * Verify.number(growth, "data.upper") * Math.sqrt(2);
                            Verify.require(((Number) position.get(1)).doubleValue() - halfDiagonal
                                    - Verify.number(config, "shape.shape.data.radius") > 0.02,
                                    "Flame quad must clear the surface at any camera angle or roll");
                            Verify.require(Verify.number(config, "physics.hasCollision") == 1
                                    && Verify.number(config, "physics.removedWhenCollided") == 1, "Flame must stop at other blocks");
                        }
                    } else if (layer.contains("Steel fragments")) {
                        fragments = count;
                        Verify.require(Verify.at(config, "renderer.renderMode").equals("Billboard"), "Fragment renderer");
                        var material = ((Nbt.ListTag) Verify.at(config, "renderer.materials.payload")).items().getFirst();
                        Verify.require(Verify.at(material, "blendMode.dstColorFactor").equals("ONE_MINUS_SRC_ALPHA"), "Emissive fragments");
                        Verify.require(Verify.number(config, "physics.hasCollision") == 1, "Missing fragment collision");
                        Verify.require(Verify.number(config, "startSpeed.data.a") >= 25,
                                "Fragments must leave the burst rapidly");
                        Verify.require(Verify.number(config, "startLifetime.data.b") <= 8,
                                "Fragments must not linger like floating debris");
                    } else if (layer.contains("fragment glints")) {
                        glints = count;
                    } else {
                        Verify.require(smoke && layer.contains("Small grey puff") && count <= 3, "Unexpected large explosion layer " + layer);
                    }
                    if (Verify.number(config, "physics._enable") == 1) {
                        if (name.contains("_surface")) Verify.require(Verify.at(config, "simulationSpace").equals("World"),
                                "Surface rotation must not rotate particle gravity");
                        if (name.endsWith("_zero_g")) Verify.require(Verify.number(config, "physics.gravity.data.number") == 0, "Gravity in zero-G");
                        if (name.contains("vacuum")) Verify.require(Verify.number(config, "physics.friction.data.number") == 1, "Drag in vacuum");
                    }
                }
                if (!smoke) {
                    Verify.require(fragments == (name.contains("_lite") ? 12 : 32), "Missing fragment density " + name);
                    Verify.require(glints > 0 && fragments >= glints * 5, "Fragments must dominate " + name);
                }
                Verify.textures(fx[1], Map.of(Gen.NS, root));
                checked++;
            }
        }
        Verify.require(checked == 20, "Missing air/surface/environment/detail variants: " + checked);
        System.out.println("FRAGMENTATION_VERIFY_PASS presets=" + checked + " uniqueEmitters=" + ids.size());
    }
}
