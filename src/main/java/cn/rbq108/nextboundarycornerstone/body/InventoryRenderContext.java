package cn.rbq108.nextboundarycornerstone.body;

import net.minecraft.world.entity.LivingEntity;

/** Scope the GUI preview to the entity drawn by the inventory renderer. */
public final class InventoryRenderContext {
    private static final ThreadLocal<LivingEntity> ENTITY = new ThreadLocal<>();

    private InventoryRenderContext() {}

    public static boolean activeFor(LivingEntity entity) {
        return ENTITY.get() == entity;
    }

    public static void during(LivingEntity entity, Runnable draw) {
        LivingEntity previous = ENTITY.get();
        ENTITY.set(entity);
        try {
            draw.run();
        } finally {
            if (previous == null) ENTITY.remove();
            else ENTITY.set(previous);
        }
    }
}
