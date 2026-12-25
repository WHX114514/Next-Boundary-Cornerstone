package cn.rbq108.nextboundarycornerstone.effect;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/** Environment at the explosion, sampled by the caller on the server, never at the viewer. */
public record ExplosionVisualOptions(boolean vacuum, boolean zeroGravity,
                                     Optional<ResourceLocation> debris) implements ParticleOptions {
    public static final Codec<ExplosionVisualOptions> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("vacuum", false).forGetter(ExplosionVisualOptions::vacuum),
            Codec.BOOL.optionalFieldOf("zero_gravity", false).forGetter(ExplosionVisualOptions::zeroGravity),
            ResourceLocation.CODEC.optionalFieldOf("debris").forGetter(ExplosionVisualOptions::debris)
    ).apply(instance, ExplosionVisualOptions::new));

    @SuppressWarnings("deprecation")
    public static final Deserializer<ExplosionVisualOptions> DESERIALIZER = new Deserializer<>() {
        @Override
        public ExplosionVisualOptions fromCommand(ParticleType<ExplosionVisualOptions> type, StringReader reader)
                throws CommandSyntaxException {
            boolean vacuum = false;
            boolean zeroGravity = false;
            Optional<ResourceLocation> debris = Optional.empty();
            if (reader.canRead() && reader.peek() == ' ') {
                reader.skip();
                vacuum = reader.readBoolean();
                if (reader.canRead() && reader.peek() == ' ') {
                    reader.skip();
                    zeroGravity = reader.readBoolean();
                    if (reader.canRead() && reader.peek() == ' ') {
                        reader.skip();
                        debris = Optional.of(ResourceLocation.read(reader));
                    }
                }
            }
            return new ExplosionVisualOptions(vacuum, zeroGravity, debris);
        }

        @Override
        public ExplosionVisualOptions fromNetwork(ParticleType<ExplosionVisualOptions> type, FriendlyByteBuf buffer) {
            boolean vacuum = buffer.readBoolean();
            boolean zeroGravity = buffer.readBoolean();
            Optional<ResourceLocation> debris = buffer.readOptional(FriendlyByteBuf::readResourceLocation);
            return new ExplosionVisualOptions(vacuum, zeroGravity, debris);
        }
    };

    @Override
    public ParticleType<?> getType() {
        return ExplosionParticles.CONTEXTUAL_HIGH_EXPLOSIVE.get();
    }

    @Override
    public void writeToNetwork(FriendlyByteBuf buffer) {
        buffer.writeBoolean(vacuum);
        buffer.writeBoolean(zeroGravity);
        buffer.writeOptional(debris, FriendlyByteBuf::writeResourceLocation);
    }

    @Override
    public String writeToString() {
        String base = BuiltInRegistries.PARTICLE_TYPE.getKey(getType()) + " " + vacuum + " " + zeroGravity;
        return debris.map(id -> base + " " + id).orElse(base);
    }
}
