package ua.smokedev1.endlesspaintings.data;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Single source of truth for all painting frame styles across server and client.
 * Order matches the Easel selector: 8 material styles followed by FRAMELESS as the 9th utility option.
 */
public enum FrameStyle implements StringRepresentable {
	OAK("oak", false, 2, 0x967441, 1, false),
	SPRUCE("spruce", false, 2, 0x6C482A, 1, false),
	BIRCH("birch", false, 2, 0xC0B284, 1, false),
	JUNGLE("jungle", false, 2, 0x9E6C4C, 1, false),
	ACACIA("acacia", false, 2, 0xAC5C2E, 1, false),
	DARK_OAK("dark_oak", false, 2, 0x492F17, 1, false),
	MANGROVE("mangrove", false, 2, 0x803432, 1, false),
	CHERRY("cherry", false, 2, 0xD69CA4, 1, false),
	BAMBOO("bamboo", false, 2, 0xB89C42, 1, false),
	WARPED("warped", false, 2, 0x2C8082, 1, false),
	GOLD("gold", true, 5, 0xE5B526, 1, false),
	COPPER("copper", true, 4, 0xC26B4C, 1, false),
	IRON("iron", true, 3, 0x8C96A2, 1, false),
	AMETHYST("amethyst", false, 3, 0x7A5BB5, 1, false),
	IVORY("ivory", false, 4, 0xDDD6BF, 1, false),
	NETHERITE("netherite", true, 3, 0x3B393B, 1, false),
	CRIMSON("crimson", false, 4, 0xA2344E, 1, false),
	SOUL_FIRE("soul_fire", false, 4, 0x44D6E2, 1, true),
	END_CHORUS("end_chorus", false, 4, 0xB06CC4, 1, true),
	END_CRYSTAL("end_crystal", false, 4, 0xE854B8, 1, true),
	PRISMARINE("prismarine", false, 4, 0x4C988C, 1, true),
	SCULK("sculk", false, 4, 0x1898A8, 1, true),
	FESTIVE_GARLAND("festive_garland", false, 4, 0x34703E, 4, true),
	FROST_ICE("frost_ice", false, 4, 0x5498CE, 1, true),
	FRAMELESS("frameless", false, 0, 0x967441, 0, false);

	public static final FrameStyle DEFAULT = OAK;
	public static final int MAX_ID_LENGTH = 32;

	/**
	 * Resilient Codec: missing or unknown/deleted style IDs safely fall back to OAK with a WARN log,
	 * never crashing chunk/item loading or losing the painting.
	 */
	public static final Codec<FrameStyle> CODEC = Codec.STRING.xmap(
			FrameStyle::byNameWithWarn,
			FrameStyle::getSerializedName
	);

	/**
	 * Resilient StreamCodec transmitting stable string IDs (immune to enum reordering).
	 */
	public static final StreamCodec<ByteBuf, FrameStyle> STREAM_CODEC = ByteBufCodecs.stringUtf8(MAX_ID_LENGTH).map(
			FrameStyle::byNameWithWarn,
			FrameStyle::getSerializedName
	);

	private final String id;
	private final boolean metallic;
	private final int complexity;
	private final int fallbackRgb;
	private final int animationFrameCount;
	@Nullable
	private final ResourceLocation[] sheetFrames;
	@Nullable
	private final ResourceLocation[] glowFrames;

	FrameStyle(String id, boolean metallic, int complexity, int fallbackRgb, int animationFrameCount, boolean hasGlowMask) {
		this.id = id;
		this.metallic = metallic;
		this.complexity = complexity;
		this.fallbackRgb = fallbackRgb;
		this.animationFrameCount = animationFrameCount;
		if (animationFrameCount <= 0) {
			this.sheetFrames = null;
			this.glowFrames = null;
		} else {
			this.sheetFrames = new ResourceLocation[animationFrameCount];
			this.sheetFrames[0] = ResourceLocation.fromNamespaceAndPath("endless_paintings", "textures/entity/frames/" + id + ".png");
			for (int i = 1; i < animationFrameCount; i++) {
				this.sheetFrames[i] = ResourceLocation.fromNamespaceAndPath("endless_paintings", "textures/entity/frames/" + id + "_f" + i + ".png");
			}
			if (hasGlowMask) {
				this.glowFrames = new ResourceLocation[animationFrameCount];
				this.glowFrames[0] = ResourceLocation.fromNamespaceAndPath("endless_paintings", "textures/entity/frames/" + id + "_glow.png");
				for (int i = 1; i < animationFrameCount; i++) {
					this.glowFrames[i] = ResourceLocation.fromNamespaceAndPath("endless_paintings", "textures/entity/frames/" + id + "_f" + i + "_glow.png");
				}
			} else {
				this.glowFrames = null;
			}
		}
	}

	@Override
	public String getSerializedName() {
		return id;
	}

	public boolean isMetallic() {
		return metallic;
	}

	public int complexity() {
		return complexity;
	}

	public int fallbackRgb() {
		return fallbackRgb;
	}

	public boolean isFrameless() {
		return this == FRAMELESS;
	}

	public int animationFrameCount() {
		return animationFrameCount;
	}

	/**
	 * Modular 256x128 standalone PNG sheet (32 px/block) for this style, or null for FRAMELESS (0 texture budget).
	 */
	public @Nullable ResourceLocation sheetTexture() {
		return sheetFrames != null ? sheetFrames[0] : null;
	}

	public @Nullable ResourceLocation sheetTexture(int frameIndex) {
		if (sheetFrames == null || sheetFrames.length == 0) return null;
		return sheetFrames[Math.floorMod(frameIndex, sheetFrames.length)];
	}

	public @Nullable ResourceLocation glowTexture() {
		return glowFrames != null ? glowFrames[0] : null;
	}

	public @Nullable ResourceLocation glowTexture(int frameIndex) {
		if (glowFrames == null || glowFrames.length == 0) return null;
		return glowFrames[Math.floorMod(frameIndex, glowFrames.length)];
	}

	public ResourceLocation texture() {
		ResourceLocation s = sheetTexture();
		return s != null ? s : EndlessPaintingsMod.id("textures/entity/painting_frame.png");
	}

	public String translationKey() {
		return "frame_style.endless_paintings." + id;
	}

	public static List<String> allIds() {
		return Arrays.stream(values()).map(FrameStyle::getSerializedName).toList();
	}

	public static List<FrameStyle> materialStyles() {
		return Arrays.stream(values()).filter(s -> !s.isFrameless()).toList();
	}

	/**
	 * Strict lookup used for server-side validation of client payloads and NBT sanitization.
	 */
	public static Optional<FrameStyle> tryByName(@Nullable String name) {
		if (name == null || name.isBlank() || name.length() > MAX_ID_LENGTH) {
			return Optional.empty();
		}
		String lower = name.trim().toLowerCase(Locale.ROOT);
		for (FrameStyle s : values()) {
			if (s.id.equals(lower)) {
				return Optional.of(s);
			}
		}
		return Optional.empty();
	}

	public static FrameStyle byNameWithWarn(@Nullable String name) {
		if (name == null || name.isBlank()) {
			return DEFAULT;
		}
		Optional<FrameStyle> parsed = tryByName(name);
		if (parsed.isPresent()) {
			return parsed.get();
		}
		EndlessPaintingsMod.LOGGER.warn("Unknown FrameStyle '{}', falling back to default '{}'", name, DEFAULT.id);
		return DEFAULT;
	}

	public static FrameStyle byNameSafe(@Nullable String name) {
		return tryByName(name).orElse(DEFAULT);
	}

	public static FrameStyle byOrdinalSafe(int ordinal) {
		FrameStyle[] all = values();
		if (ordinal < 0 || ordinal >= all.length) {
			return DEFAULT;
		}
		return all[ordinal];
	}
}
