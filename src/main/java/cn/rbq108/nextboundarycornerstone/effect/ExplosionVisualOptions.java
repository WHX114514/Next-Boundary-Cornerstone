package cn.rbq108.nextboundarycornerstone.effect;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/** Environment at the explosion, sampled by the caller on the server, never at the viewer. */
public record ExplosionVisualOptions(boolean vacuum, boolean zeroGravity,
                                     Optional<ResourceLocation> debris) implements ParticleOptions {
    public static final MapCodec<ExplosionVisualOptions> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            com.mojang.serialization.Codec.BOOL.optionalFieldOf("vacuum", false).forGetter(ExplosionVisualOptions::vacuum),
            com.mojang.serialization.Codec.BOOL.optionalFieldOf("zero_gravity", false).forGetter(ExplosionVisualOptions::zeroGravity),
            ResourceLocation.CODEC.optionalFieldOf("debris").forGetter(ExplosionVisualOptions::debris)
    ).apply(instance, ExplosionVisualOptions::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ExplosionVisualOptions> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ExplosionVisualOptions decode(RegistryFriendlyByteBuf buffer) {
            return new ExplosionVisualOptions(buffer.readBoolean(), buffer.readBoolean(),
                    buffer.readOptional(buf -> buf.readResourceLocation()));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, ExplosionVisualOptions options) {
            buffer.writeBoolean(options.vacuum());
            buffer.writeBoolean(options.zeroGravity());
            buffer.writeOptional(options.debris(), (buf, resource) -> buf.writeResourceLocation(resource));
        }
    };

    @Override
    public ParticleType<?> getType() {
        return ExplosionParticles.CONTEXTUAL_HIGH_EXPLOSIVE.get();
    }
}
