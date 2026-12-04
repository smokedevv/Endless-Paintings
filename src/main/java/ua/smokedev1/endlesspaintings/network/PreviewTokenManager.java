package ua.smokedev1.endlesspaintings.network;

import net.minecraft.core.BlockPos;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Manages single-use, cryptographically random preview tokens bound to
 * (playerUuid, easelPos, containerId) with a 120-second TTL.
 * Eliminates TOCTOU and prevents double-apply / token theft.
 */
public final class PreviewTokenManager {
	public static final long TOKEN_TTL_MS = 120_000L;

	public record TokenEntry(
			String token,
			UUID playerUuid,
			BlockPos easelPos,
			int containerId,
			long expiresAtMs,
			ImageValidatorAndEncoder.EncodedImage image
	) {
	}

	private final SecureRandom secureRandom = new SecureRandom();
	private final LongSupplier clockMs;
	private final Map<String, TokenEntry> byToken = new HashMap<>();
	private final Map<UUID, String> activeTokenByPlayer = new HashMap<>();

	public PreviewTokenManager() {
		this(System::currentTimeMillis);
	}

	PreviewTokenManager(LongSupplier clockMs) {
		this.clockMs = clockMs;
	}

	public synchronized String issue(UUID playerUuid, BlockPos easelPos, int containerId, ImageValidatorAndEncoder.EncodedImage image) {
		// One active token per player: discard any previous token immediately
		String previous = activeTokenByPlayer.remove(playerUuid);
		if (previous != null) {
			byToken.remove(previous);
		}

		byte[] randomBytes = new byte[32]; // 256 bits
		secureRandom.nextBytes(randomBytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

		long expiresAt = clockMs.getAsLong() + TOKEN_TTL_MS;
		TokenEntry entry = new TokenEntry(token, playerUuid, easelPos.immutable(), containerId, expiresAt, image);
		byToken.put(token, entry);
		activeTokenByPlayer.put(playerUuid, token);
		return token;
	}

	/**
	 * Atomically validates and consumes a token (single-use).
	 * Returns empty if token does not exist, belongs to another player,
	 * does not match the easel position or containerId, or has expired.
	 */
	public synchronized Optional<TokenEntry> consumeIfValid(String token, UUID playerUuid, BlockPos easelPos, int containerId) {
		if (token == null || token.isEmpty()) {
			return Optional.empty();
		}
		TokenEntry entry = byToken.get(token);
		if (entry == null) {
			return Optional.empty();
		}
		long now = clockMs.getAsLong();
		if (now > entry.expiresAtMs()) {
			removeEntry(entry);
			return Optional.empty();
		}
		if (!entry.playerUuid().equals(playerUuid)
				|| !entry.easelPos().equals(easelPos)
				|| entry.containerId() != containerId) {
			return Optional.empty();
		}
		// Atomic single-use consumption
		removeEntry(entry);
		return Optional.of(entry);
	}

	public synchronized void invalidateForPlayer(UUID playerUuid) {
		String token = activeTokenByPlayer.remove(playerUuid);
		if (token != null) {
			byToken.remove(token);
		}
	}

	public synchronized void purgeExpired() {
		long now = clockMs.getAsLong();
		Iterator<Map.Entry<String, TokenEntry>> it = byToken.entrySet().iterator();
		while (it.hasNext()) {
			TokenEntry entry = it.next().getValue();
			if (now > entry.expiresAtMs()) {
				it.remove();
				activeTokenByPlayer.remove(entry.playerUuid(), entry.token());
			}
		}
	}

	public synchronized int activeCount() {
		return byToken.size();
	}

	public synchronized void clear() {
		byToken.clear();
		activeTokenByPlayer.clear();
	}

	private void removeEntry(TokenEntry entry) {
		byToken.remove(entry.token());
		activeTokenByPlayer.remove(entry.playerUuid(), entry.token());
	}
}
