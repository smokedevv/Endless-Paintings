package ua.smokedev1.endlesspaintings.data;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

import java.util.Locale;

public enum FrameStyle implements StringRepresentable {
	OAK("oak", false),
	DARK_OAK("dark_oak", false),
	IRON("iron", true),
	GOLD("gold", true),
	COPPER("copper", true),
	NETHERITE("netherite", true);

	public static final Codec<FrameStyle> CODEC = StringRepresentable.fromEnum(FrameStyle::values);
	public static final StreamCodec<ByteBuf, FrameStyle> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
			FrameStyle::byOrdinalSafe,
			Enum::ordinal
	);

	private final String id;
	private final boolean metallic;
	private final ResourceLocation texture;
	private final ResourceLocation stripTexture;
	private final ResourceLocation cornerTexture;

	FrameStyle(String id, boolean metallic) {
		this.id = id;
		this.metallic = metallic;
		this.texture = EndlessPaintingsMod.id("textures/entity/frame_" + id + ".png");
		this.stripTexture = EndlessPaintingsMod.id("textures/entity/frame_" + id + "_strip.png");
		this.cornerTexture = EndlessPaintingsMod.id("textures/entity/frame_" + id + "_corner.png");
	}

	@Override
	public String getSerializedName() {
		return id;
	}

	public boolean isMetallic() {
		return metallic;
	}

	public ResourceLocation texture() {
		return texture;
	}

	public ResourceLocation stripTexture() {
		return stripTexture;
	}

	public ResourceLocation cornerTexture() {
		return cornerTexture;
	}

	public String translationKey() {
		return "item.endless_paintings." + id + "_frame";
	}

	public static FrameStyle byOrdinalSafe(int ordinal) {
		FrameStyle[] all = values();
		if (ordinal < 0 || ordinal >= all.length) {
			return OAK;
		}
		return all[ordinal];
	}

	public static FrameStyle byNameSafe(String name) {
		if (name == null) return OAK;
		String lower = name.toLowerCase(Locale.ROOT);
		for (FrameStyle s : values()) {
			if (s.id.equals(lower)) return s;
		}
		return OAK;
	}
}
