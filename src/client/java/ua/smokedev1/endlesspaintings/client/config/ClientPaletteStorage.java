package ua.smokedev1.endlesspaintings.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.resources.language.I18n;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaletteData;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Client-side persistence for user-defined named color palettes (config/endless_paintings-palettes.json).
 * No hardcoded preset palettes — every palette belongs to the player, has a custom name, up to 48 swatches,
 * and can be exported to / imported from an Artist's Palette item.
 */
public final class ClientPaletteStorage {
	public static final int MAX_PALETTES = 24;
	public static final int MAX_SWATCHES = PaletteData.MAX_COLORS; // 48 (6 rows x 8 cols)
	public static final int EMPTY_SWATCH = 0;

	public static final class NamedPalette {
		public String name;
		public int[] colors; // Fixed 48-slot array (0 = empty slot)

		public NamedPalette(String name, int[] colors) {
			this.name = PaintingData.sanitizeText(name, PaletteData.MAX_NAME_LENGTH);
			this.colors = new int[MAX_SWATCHES];
			if (colors != null) {
				for (int i = 0; i < Math.min(MAX_SWATCHES, colors.length); i++) {
					int c = colors[i];
					this.colors[i] = (c == EMPTY_SWATCH) ? EMPTY_SWATCH : (0xFF000000 | (c & 0x00FFFFFF));
				}
			}
		}

		public PaletteData toPaletteData() {
			List<Integer> nonEmpty = new ArrayList<>();
			for (int c : colors) {
				if (c != EMPTY_SWATCH) {
					nonEmpty.add(0xFF000000 | (c & 0x00FFFFFF));
				}
			}
			return PaletteData.sanitized(name, nonEmpty);
		}
	}

	private static final class StoredFile {
		int version = 3;
		List<StoredEntry> palettes = new ArrayList<>();
	}

	private static final class StoredEntry {
		String name;
		int[] colors;
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static List<NamedPalette> cached;

	private ClientPaletteStorage() {
	}

	private static String defaultPaletteName(int number) {
		try {
			return I18n.get("gui.endless_paintings.palette_default_name", number);
		} catch (Throwable ignored) {
			return "Palette " + number;
		}
	}

	public static synchronized List<NamedPalette> load() {
		if (cached != null) return cached;
		List<NamedPalette> list = new ArrayList<>();
		Path path = getPath();
		if (Files.isRegularFile(path)) {
			try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				JsonElement root = JsonParser.parseReader(r);
				if (root != null && root.isJsonObject()) {
					JsonObject obj = root.getAsJsonObject();
					int version = obj.has("version") ? obj.get("version").getAsInt() : 0;
					if (version >= 3) {
						StoredFile sf = GSON.fromJson(obj, StoredFile.class);
						if (sf != null && sf.palettes != null) {
							for (StoredEntry e : sf.palettes) {
								if (e == null || list.size() >= MAX_PALETTES) continue;
								String nm = (e.name == null || e.name.isBlank()) ? defaultPaletteName(list.size() + 1) : e.name;
								list.add(new NamedPalette(nm, e.colors));
							}
						}
					} else if (version == 2 && obj.has("palettes")) {
						// Migrate only slot 0 ("My Colors") from v2, dropping old preset palettes
						int[][] oldPals = GSON.fromJson(obj.get("palettes"), int[][].class);
						if (oldPals != null && oldPals.length > 0 && oldPals[0] != null) {
							boolean anyColor = false;
							for (int c : oldPals[0]) {
								if (c != EMPTY_SWATCH) {
									anyColor = true;
									break;
								}
							}
							if (anyColor) {
								list.add(new NamedPalette(defaultPaletteName(1), oldPals[0]));
							}
						}
					}
				}
			} catch (Exception e) {
				EndlessPaintingsMod.LOGGER.warn("Failed to load custom palettes: {}", e.getMessage());
			}
		}
		if (list.isEmpty()) {
			list.add(new NamedPalette(defaultPaletteName(1), null));
		}
		cached = list;
		return cached;
	}

	public static synchronized NamedPalette get(int index) {
		List<NamedPalette> all = load();
		if (index < 0 || index >= all.size()) {
			return all.get(0);
		}
		return all.get(index);
	}

	public static synchronized int count() {
		return load().size();
	}

	public static synchronized int createPalette(String name, List<Integer> initialColors) {
		List<NamedPalette> all = load();
		if (all.size() >= MAX_PALETTES) {
			return all.size() - 1;
		}
		String safeName = (name == null || name.isBlank()) ? defaultPaletteName(all.size() + 1) : name;
		int[] arr = new int[MAX_SWATCHES];
		if (initialColors != null) {
			for (int i = 0; i < Math.min(MAX_SWATCHES, initialColors.size()); i++) {
				Integer c = initialColors.get(i);
				if (c != null && c != EMPTY_SWATCH) {
					arr[i] = 0xFF000000 | (c & 0x00FFFFFF);
				}
			}
		}
		all.add(new NamedPalette(safeName, arr));
		save(all);
		return all.size() - 1;
	}

	public static synchronized int importPalette(PaletteData data) {
		if (data == null || data.isEmpty()) {
			return 0;
		}
		List<NamedPalette> all = load();
		String name = data.name().isBlank() ? defaultPaletteName(all.size() + 1) : data.name();
		// If the only existing palette is completely empty, populate it instead of leaving a blank one behind
		if (all.size() == 1 && isAllEmpty(all.get(0).colors)) {
			NamedPalette first = all.get(0);
			first.name = PaintingData.sanitizeText(name, PaletteData.MAX_NAME_LENGTH);
			java.util.Arrays.fill(first.colors, EMPTY_SWATCH);
			for (int i = 0; i < Math.min(MAX_SWATCHES, data.colors().size()); i++) {
				first.colors[i] = 0xFF000000 | (data.colors().get(i) & 0x00FFFFFF);
			}
			save(all);
			return 0;
		}
		return createPalette(name, data.colors());
	}

	private static boolean isAllEmpty(int[] arr) {
		for (int c : arr) {
			if (c != EMPTY_SWATCH) return false;
		}
		return true;
	}

	public static synchronized void renamePalette(int index, String newName) {
		List<NamedPalette> all = load();
		if (index < 0 || index >= all.size()) return;
		String sanitized = PaintingData.sanitizeText(newName, PaletteData.MAX_NAME_LENGTH);
		all.get(index).name = sanitized.isEmpty() ? defaultPaletteName(index + 1) : sanitized;
		save(all);
	}

	public static synchronized int deletePalette(int index) {
		List<NamedPalette> all = load();
		if (all.size() <= 1) {
			java.util.Arrays.fill(all.get(0).colors, EMPTY_SWATCH);
			save(all);
			return 0;
		}
		if (index >= 0 && index < all.size()) {
			all.remove(index);
			save(all);
		}
		return Math.max(0, Math.min(index, all.size() - 1));
	}

	public static synchronized void setSwatch(int paletteIdx, int swatchIdx, int argb) {
		List<NamedPalette> all = load();
		if (paletteIdx < 0 || paletteIdx >= all.size() || swatchIdx < 0 || swatchIdx >= MAX_SWATCHES) return;
		all.get(paletteIdx).colors[swatchIdx] = 0xFF000000 | (argb & 0x00FFFFFF);
		save(all);
	}

	public static synchronized void clearSwatch(int paletteIdx, int swatchIdx) {
		List<NamedPalette> all = load();
		if (paletteIdx < 0 || paletteIdx >= all.size() || swatchIdx < 0 || swatchIdx >= MAX_SWATCHES) return;
		all.get(paletteIdx).colors[swatchIdx] = EMPTY_SWATCH;
		save(all);
	}

	public static synchronized int addColor(int paletteIdx, int argb) {
		List<NamedPalette> all = load();
		if (paletteIdx < 0 || paletteIdx >= all.size()) return -1;
		int normalized = 0xFF000000 | (argb & 0x00FFFFFF);
		int[] arr = all.get(paletteIdx).colors;
		for (int i = 0; i < MAX_SWATCHES; i++) {
			if (arr[i] == normalized) return i;
		}
		for (int i = 0; i < MAX_SWATCHES; i++) {
			if (arr[i] == EMPTY_SWATCH) {
				arr[i] = normalized;
				save(all);
				return i;
			}
		}
		arr[MAX_SWATCHES - 1] = normalized;
		save(all);
		return MAX_SWATCHES - 1;
	}

	private static void save(List<NamedPalette> palettes) {
		try {
			Path path = getPath();
			Files.createDirectories(path.getParent());
			StoredFile sf = new StoredFile();
			for (NamedPalette p : palettes) {
				StoredEntry e = new StoredEntry();
				e.name = p.name;
				e.colors = p.colors;
				sf.palettes.add(e);
			}
			try (Writer w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(sf, w);
			}
		} catch (Exception e) {
			EndlessPaintingsMod.LOGGER.warn("Failed to save custom palettes: {}", e.getMessage());
		}
	}

	private static Path getPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(EndlessPaintingsMod.MOD_ID + "-palettes.json");
	}
}
