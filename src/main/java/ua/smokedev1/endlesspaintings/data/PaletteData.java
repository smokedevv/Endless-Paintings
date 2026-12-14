package ua.smokedev1.endlesspaintings.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Named custom color palette stored in Artist's Palette items (endless_paintings:palette_data)
 * for sharing palettes between players or extracting colors from any painting.
 */
public record PaletteData(String name, List<Integer> colors) {
	public static final int MAX_NAME_LENGTH = 24;
	public static final int MAX_COLORS = 48;

	public static final Codec<PaletteData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.optionalFieldOf("name", "").forGetter(PaletteData::name),
			Codec.INT.listOf().optionalFieldOf("colors", List.of()).forGetter(PaletteData::colors)
	).apply(instance, PaletteData::sanitized));

	public static final StreamCodec<ByteBuf, PaletteData> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(MAX_NAME_LENGTH), PaletteData::name,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX_COLORS)), PaletteData::colors,
			PaletteData::sanitized
	);

	public PaletteData {
		name = PaintingData.sanitizeText(name, MAX_NAME_LENGTH);
		colors = sanitizeColors(colors);
	}

	public static PaletteData sanitized(String name, List<Integer> colors) {
		return new PaletteData(name, colors);
	}

	public static PaletteData empty() {
		return new PaletteData("", List.of());
	}

	public boolean isEmpty() {
		return colors.isEmpty();
	}

	private static List<Integer> sanitizeColors(List<Integer> raw) {
		if (raw == null || raw.isEmpty()) {
			return List.of();
		}
		List<Integer> out = new ArrayList<>(Math.min(raw.size(), MAX_COLORS));
		for (Integer c : raw) {
			if (out.size() >= MAX_COLORS) break;
			if (c == null) continue;
			int normalized = 0xFF000000 | (c & 0x00FFFFFF);
			out.add(normalized);
		}
		return Collections.unmodifiableList(out);
	}
}
