package cn.rbq108.nextboundarycornerstone.motion.gravity;

import net.neoforged.fml.loading.FMLLoader;

/** Shared by the loader and the runtime before either links any Create classes. */
public final class CreateGravityVersion {
    private static final boolean SUPPORTED = detect();

    private CreateGravityVersion() {}

    public static boolean supported() { return SUPPORTED; }

    private static boolean detect() {
        var mods = FMLLoader.getLoadingModList();
        var create = mods == null ? null : mods.getModFileById("create");
        return create != null && create.getMods().stream().anyMatch(mod ->
                mod.getModId().equals("create") && mod.getVersion().toString().equals("6.0.10"));
    }
}
