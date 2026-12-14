package ua.smokedev1.endlesspaintings.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * DataComponent payload for Easel Paint (endless_paintings:easel_paint).
 * Allows customizing maxAmount (paint pixels added per unit) via commands/data.
 */
public record EaselPaintData(int maxAmount) {
	public static final int DEFAULT_MAX_AMOUNT = 1024;
	public static final int MIN_MAX_AMOUNT = 1;
	public static final int MAX_MAX_AMOUNT = 1_000_000;
	public static final EaselPaintData DEFAULT = new EaselPaintData(DEFAULT_MAX_AMOUNT);

	public static final Codec<EaselPaintData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.optionalFieldOf("maxAmount", DEFAULT_MAX_AMOUNT).forGetter(EaselPaintData::maxAmount)
	).apply(instance, EaselPaintData::sanitized));

	public static final StreamCodec<ByteBuf, EaselPaintData> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, EaselPaintData::maxAmount,
			EaselPaintData::sanitized
	);

	public EaselPaintData {
		maxAmount = Mth.clamp(maxAmount, MIN_MAX_AMOUNT, MAX_MAX_AMOUNT);
	}

	public static EaselPaintData sanitized(int maxAmount) {
		return new EaselPaintData(Mth.clamp(maxAmount, MIN_MAX_AMOUNT, MAX_MAX_AMOUNT));
	}
}
