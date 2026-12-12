package cn.rbq108.nextboundarycornerstone.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Small grenade burst, with atmosphere and gravity sampled at the impact. */
public record FragmentationVisualOptions(boolean vacuum, boolean zeroGravity) implements ParticleOptions {
    public static final MapCodec<FragmentationVisualOptions> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("vacuum", false).forGetter(FragmentationVisualOptions::vacuum),
            Codec.BOOL.optionalFieldOf("zero_gravity", false).forGetter(FragmentationVisualOptions::zeroGravity)
    ).apply(instance, FragmentationVisualOptions::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, FragmentationVisualOptions> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public FragmentationVisualOptions decode(RegistryFriendlyByteBuf buffer) {
            return new FragmentationVisualOptions(buffer.readBoolean(), buffer.readBoolean());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, FragmentationVisualOptions options) {
            buffer.writeBoolean(options.vacuum());
            buffer.writeBoolean(options.zeroGravity());
        }
    };

    @Override
    public ParticleType<?> getType() {
        return ExplosionParticles.FRAGMENTATION.get();
    }
}
