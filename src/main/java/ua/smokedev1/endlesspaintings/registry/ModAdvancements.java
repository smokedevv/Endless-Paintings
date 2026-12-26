package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.level.ServerPlayer;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight server-side advancement grantor for Endless Paintings.
 * Tracks per-player distinct hung painting hashes for the "Art Collector" (10 paintings) advancement.
 */
public final class ModAdvancements {
	private static final Map<UUID, Set<String>> HUNG_HASHES_BY_PLAYER = new ConcurrentHashMap<>();

	private ModAdvancements() {
	}

	public static void grant(ServerPlayer player, String id) {
		if (player == null || player.getServer() == null) return;
		AdvancementHolder holder = player.getServer().getAdvancements().get(EndlessPaintingsMod.id(id));
		if (holder == null) return;
		var progress = player.getAdvancements().getOrStartProgress(holder);
		if (!progress.isDone()) {
			for (String criterion : progress.getRemainingCriteria()) {
				player.getAdvancements().award(holder, criterion);
			}
		}
	}

	public static void clearSessionState() {
		HUNG_HASHES_BY_PLAYER.clear();
	}

	public static void recordHungPainting(ServerPlayer player, String hash) {
		if (player == null || hash == null || hash.isEmpty()) return;
		Set<String> set = HUNG_HASHES_BY_PLAYER.computeIfAbsent(player.getUUID(), k -> ConcurrentHashMap.newKeySet());
		set.add(hash);
		if (set.size() >= 10) {
			grant(player, "collector");
		}
	}
}
