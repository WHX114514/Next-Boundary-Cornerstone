package cn.rbq108.nextboundarycornerstone.body;

import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayDeque;
import java.util.Deque;

/** Scope the GUI preview to the entity drawn by the inventory renderer. */
public final class InventoryRenderContext {
    private static final ThreadLocal<LivingEntity> ENTITY = new ThreadLocal<>();
    private static final ThreadLocal<Deque<LivingEntity>> PREVIOUS = ThreadLocal.withInitial(ArrayDeque::new);

    private InventoryRenderContext() {}

    public static boolean activeFor(LivingEntity entity) {
        return ENTITY.get() == entity;
    }

    public static void push(LivingEntity entity) {
        LivingEntity previous = ENTITY.get();
        if (previous != null) PREVIOUS.get().push(previous);
        ENTITY.set(entity);
    }

    public static void pop() {
        Deque<LivingEntity> stack = PREVIOUS.get();
        if (stack.isEmpty()) {
            ENTITY.remove();
            PREVIOUS.remove();
        } else {
            ENTITY.set(stack.pop());
        }
    }

    public static void during(LivingEntity entity, Runnable draw) {
        push(entity);
        try {
            draw.run();
        } finally {
            pop();
        }
    }
}
