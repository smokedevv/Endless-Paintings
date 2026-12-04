package ua.smokedev1.endlesspaintings.data;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum FitMode implements StringRepresentable {
	CONTAIN("contain"),
	COVER("cover"),
	STRETCH("stretch");

	public static final Codec<FitMode> CODEC = StringRepresentable.fromEnum(FitMode::values);
	public static final StreamCodec<ByteBuf, FitMode> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
			FitMode::byOrdinalSafe,
			Enum::ordinal
	);

	private final String serializedName;

	FitMode(String serializedName) {
		this.serializedName = serializedName;
	}

	@Override
	public String getSerializedName() {
		return serializedName;
	}

	public String translationKey() {
		return "fit_mode.endless_paintings." + serializedName;
	}

	public static FitMode byOrdinalSafe(int ordinal) {
		FitMode[] all = values();
		if (ordinal < 0 || ordinal >= all.length) {
			return CONTAIN;
		}
		return all[ordinal];
	}

	public static FitMode byNameSafe(String name) {
		if (name == null) return CONTAIN;
		String lower = name.toLowerCase(Locale.ROOT);
		for (FitMode m : values()) {
			if (m.serializedName.equals(lower)) return m;
		}
		return CONTAIN;
	}
}
