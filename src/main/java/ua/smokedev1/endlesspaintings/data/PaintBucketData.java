package ua.smokedev1.endlesspaintings.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * DataComponent payload for Paint Bucket (endless_paintings:paint_bucket).
 * Allows customizing current paint amount, maxAmount capacity, and infinite mode via commands/data.
 */
public record PaintBucketData(int amount, int maxAmount, boolean infinite) {
	public static final int DEFAULT_MAX_AMOUNT = 4096;
	public static final int MIN_MAX_AMOUNT = 1;
	public static final int MAX_MAX_AMOUNT = 1_000_000;

	public static final Codec<PaintBucketData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.optionalFieldOf("amount", 0).forGetter(PaintBucketData::amount),
			Codec.INT.optionalFieldOf("maxAmount", DEFAULT_MAX_AMOUNT).forGetter(PaintBucketData::maxAmount),
			Codec.BOOL.optionalFieldOf("infinite", false).forGetter(PaintBucketData::infinite)
	).apply(instance, PaintBucketData::sanitized));

	public static final StreamCodec<ByteBuf, PaintBucketData> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, PaintBucketData::amount,
			ByteBufCodecs.VAR_INT, PaintBucketData::maxAmount,
			ByteBufCodecs.BOOL, PaintBucketData::infinite,
			PaintBucketData::sanitized
	);

	public PaintBucketData {
		maxAmount = Mth.clamp(maxAmount, MIN_MAX_AMOUNT, MAX_MAX_AMOUNT);
		amount = Mth.clamp(amount, 0, maxAmount);
	}

	public static PaintBucketData sanitized(int amount, int maxAmount, boolean infinite) {
		int safeCap = Mth.clamp(maxAmount, MIN_MAX_AMOUNT, MAX_MAX_AMOUNT);
		int safeAmt = Mth.clamp(amount, 0, safeCap);
		return new PaintBucketData(safeAmt, safeCap, infinite);
	}

	public static PaintBucketData empty() {
		return new PaintBucketData(0, DEFAULT_MAX_AMOUNT, false);
	}

	public static PaintBucketData of(int amount) {
		return new PaintBucketData(amount, DEFAULT_MAX_AMOUNT, false);
	}

	public PaintBucketData withAmount(int nextAmount) {
		return new PaintBucketData(nextAmount, this.maxAmount, this.infinite);
	}

	public PaintBucketData withAdded(int delta) {
		if (this.infinite) {
			return this;
		}
		long sum = (long) this.amount + (long) delta;
		int clamped = (int) Math.max(0L, Math.min((long) this.maxAmount, sum));
		return new PaintBucketData(clamped, this.maxAmount, false);
	}
}
