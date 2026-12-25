package cn.rbq108.nextboundarycornerstone.effect;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;

/** Small grenade burst, with atmosphere and gravity sampled at the impact. */
public record FragmentationVisualOptions(boolean vacuum, boolean zeroGravity) implements ParticleOptions {
    public static final Codec<FragmentationVisualOptions> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("vacuum", false).forGetter(FragmentationVisualOptions::vacuum),
            Codec.BOOL.optionalFieldOf("zero_gravity", false).forGetter(FragmentationVisualOptions::zeroGravity)
    ).apply(instance, FragmentationVisualOptions::new));

    @SuppressWarnings("deprecation")
    public static final Deserializer<FragmentationVisualOptions> DESERIALIZER = new Deserializer<>() {
        @Override
        public FragmentationVisualOptions fromCommand(ParticleType<FragmentationVisualOptions> type, StringReader reader)
                throws CommandSyntaxException {
            boolean vacuum = false;
            boolean zeroGravity = false;
            if (reader.canRead() && reader.peek() == ' ') {
                reader.skip();
                vacuum = reader.readBoolean();
                if (reader.canRead() && reader.peek() == ' ') {
                    reader.skip();
                    zeroGravity = reader.readBoolean();
                }
            }
            return new FragmentationVisualOptions(vacuum, zeroGravity);
        }

        @Override
        public FragmentationVisualOptions fromNetwork(ParticleType<FragmentationVisualOptions> type, FriendlyByteBuf buffer) {
            return new FragmentationVisualOptions(buffer.readBoolean(), buffer.readBoolean());
        }
    };

    @Override
    public ParticleType<?> getType() {
        return ExplosionParticles.FRAGMENTATION.get();
    }

    @Override
    public void writeToNetwork(FriendlyByteBuf buffer) {
        buffer.writeBoolean(vacuum);
        buffer.writeBoolean(zeroGravity);
    }

    @Override
    public String writeToString() {
        return BuiltInRegistries.PARTICLE_TYPE.getKey(getType()) + " " + vacuum + " " + zeroGravity;
    }
}
