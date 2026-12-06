package ua.smokedev1.endlesspaintings.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Client-side persistence for 4 customizable 16-color palettes (config/endless_paintings-palettes.json).
 * Right-click any swatch in EaselScreen to save the active color into that slot.
 */
public final class ClientPaletteStorage {
	public static final int PALETTE_COUNT = 4;
	public static final int SWATCHES_PER_PALETTE = 16;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Type PALETTE_TYPE = new TypeToken<int[][]>() {}.getType();

	private static final int[][] DEFAULTS = {
			// P1: Classic Artist
			{
					0xFF221A15, 0xFF5A4636, 0xFF8C633B, 0xFFC9A66B, 0xFFE8DFCE, 0xFFFBF8F1, 0xFF8A949E, 0xFF3E4A56,
					0xFF9E2B25, 0xFFD95B38, 0xFFE3A72F, 0xFF5A8F43, 0xFF2D6B5E, 0xFF326799, 0xFF6B4C8C, 0xFFC76B8B
			},
			// P2: Pastel & Sky
			{
					0xFF4A3D4C, 0xFF8C7A8E, 0xFFD9C7D8, 0xFFFFF5F7, 0xFFFFB5C2, 0xFFFFD6A5, 0xFFFDFFB6, 0xFFCAFFBF,
					0xFF9BF6FF, 0xFFA0C4FF, 0xFFBDB2FF, 0xFFFFC6FF, 0xFFE0A890, 0xFF98C1A9, 0xFF8FB8DE, 0xFFC8A2C8
			},
			// P3: Nether & Fantasy
			{
					0xFF140D14, 0xFF2E1A2B, 0xFF59253A, 0xFF8F2D3A, 0xFFD94E3B, 0xFFF29F3D, 0xFFFFE066, 0xFF2D1B4E,
					0xFF5B3199, 0xFF9E5CE6, 0xFFD9A7FF, 0xFF1A4B4B, 0xFF2B8C82, 0xFF5CE6C8, 0xFF4A4E59, 0xFFB5BDC9
			},
			// P4: Monochrome & Warm Sepia
			{
					0xFF121010, 0xFF262220, 0xFF3E3835, 0xFF59524D, 0xFF78706A, 0xFF999089, 0xFFBDB4AC, 0xFFE6DDD5,
					0xFF2B1B12, 0xFF4A2E1E, 0xFF6E472D, 0xFF946442, 0xFFBA865D, 0xFFD9AE84, 0xFFEDD2B2, 0xFFFBF3E8
			}
	};

	private static int[][] cached;

	private ClientPaletteStorage() {
	}

	public static synchronized int[][] load() {
		if (cached != null) return cached;
		int[][] out = copyDefaults();
		Path path = getPath();
		if (Files.isRegularFile(path)) {
			try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				int[][] parsed = GSON.fromJson(r, PALETTE_TYPE);
				if (parsed != null) {
					for (int p = 0; p < Math.min(PALETTE_COUNT, parsed.length); p++) {
						if (parsed[p] != null) {
							for (int s = 0; s < Math.min(SWATCHES_PER_PALETTE, parsed[p].length); s++) {
								out[p][s] = 0xFF000000 | (parsed[p][s] & 0x00FFFFFF);
							}
						}
					}
				}
			} catch (Exception e) {
				EndlessPaintingsMod.LOGGER.warn("Failed to load custom palettes: {}", e.getMessage());
			}
		}
		cached = out;
		return cached;
	}

	public static synchronized void setSwatch(int paletteIdx, int swatchIdx, int argb) {
		int[][] all = load();
		if (paletteIdx < 0 || paletteIdx >= PALETTE_COUNT || swatchIdx < 0 || swatchIdx >= SWATCHES_PER_PALETTE) {
			return;
		}
		all[paletteIdx][swatchIdx] = 0xFF000000 | (argb & 0x00FFFFFF);
		save(all);
	}

	private static void save(int[][] palettes) {
		try {
			Path path = getPath();
			Files.createDirectories(path.getParent());
			try (Writer w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(palettes, w);
			}
		} catch (Exception e) {
			EndlessPaintingsMod.LOGGER.warn("Failed to save custom palettes: {}", e.getMessage());
		}
	}

	private static int[][] copyDefaults() {
		int[][] copy = new int[PALETTE_COUNT][];
		for (int i = 0; i < PALETTE_COUNT; i++) {
			copy[i] = Arrays.copyOf(DEFAULTS[i], SWATCHES_PER_PALETTE);
		}
		return copy;
	}

	private static Path getPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(EndlessPaintingsMod.MOD_ID + "-palettes.json");
	}
}
