package cn.rbq108.nextboundarycornerstone.effect;

import cn.rbq108.nextboundarycornerstone.main;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ExplosionParticles {
    private static final DeferredRegister<ParticleType<?>> TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, main.MODID);

    // The client provider applies the particle setting and the distance budget itself.
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> HIGH_EXPLOSIVE =
            TYPES.register("high_explosive", () -> new SimpleParticleType(true));

    public static final DeferredHolder<ParticleType<?>, ParticleType<ExplosionVisualOptions>> CONTEXTUAL_HIGH_EXPLOSIVE =
            TYPES.register("high_explosive_context", () -> new ParticleType<ExplosionVisualOptions>(true) {
                @Override
                public com.mojang.serialization.MapCodec<ExplosionVisualOptions> codec() {
                    return ExplosionVisualOptions.CODEC;
                }

                @Override
                public net.minecraft.network.codec.StreamCodec<? super net.minecraft.network.RegistryFriendlyByteBuf, ExplosionVisualOptions> streamCodec() {
                    return ExplosionVisualOptions.STREAM_CODEC;
                }
            });

    public static final DeferredHolder<ParticleType<?>, ParticleType<FragmentationVisualOptions>> FRAGMENTATION =
            TYPES.register("fragmentation", () -> new ParticleType<FragmentationVisualOptions>(true) {
                @Override
                public com.mojang.serialization.MapCodec<FragmentationVisualOptions> codec() {
                    return FragmentationVisualOptions.CODEC;
                }

                @Override
                public net.minecraft.network.codec.StreamCodec<? super net.minecraft.network.RegistryFriendlyByteBuf, FragmentationVisualOptions> streamCodec() {
                    return FragmentationVisualOptions.STREAM_CODEC;
                }
            });

    private ExplosionParticles() {}

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }
}
