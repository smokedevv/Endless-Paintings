package ua.smokedev1.endlesspaintings.compat;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

/**
 * Land-claim checks for world edits a player makes through ropes, gallery lamps and plaques, which bypass the normal block
 * place/break events. Uses Open Parties and Claims when it is installed (looked up at runtime, so the mod is an
 * optional dependency); without it every edit is allowed, as before.
 */
public final class ClaimProtection {
	private static final Logger LOGGER = LoggerFactory.getLogger("endless_paintings/claims");
	private static final String OPAC_MOD_ID = "openpartiesandclaims";

	private static volatile boolean initialized;
	private static @Nullable MethodHandle opacGet;          // OpenPACServerAPI.get(MinecraftServer)
	private static @Nullable MethodHandle opacProtection;   // OpenPACServerAPI#getChunkProtection()
	private static @Nullable MethodHandle opacHasAccess;    // IChunkProtectionAPI#hasChunkAccess(Entity, ResourceLocation, int, int)
	private static volatile boolean failureLogged;

	private ClaimProtection() {
	}

	/** True if the player may change blocks at every one of {@code positions}. Always true on the client or with no player. */
	public static boolean mayEdit(@Nullable Player player, Level level, Iterable<BlockPos> positions) {
		if (player == null || level.isClientSide || !(level instanceof ServerLevel serverLevel)) return true;
		if (!ensureInitialized()) return true;
		try {
			Object protection = opacProtection.invoke(opacGet.invoke(serverLevel.getServer()));
			ResourceLocation dimension = serverLevel.dimension().location();
			LongOpenHashSet checked = new LongOpenHashSet();
			for (BlockPos pos : positions) {
				int cx = pos.getX() >> 4;
				int cz = pos.getZ() >> 4;
				if (!checked.add(ChunkPos.asLong(cx, cz))) continue;
				if (!(boolean) opacHasAccess.invoke(protection, (Entity) player, dimension, cx, cz)) return false;
			}
			return true;
		} catch (Throwable t) {
			logFailure(t);
			return true;
		}
	}

	public static boolean mayEdit(@Nullable Player player, Level level, BlockPos pos) {
		return mayEdit(player, level, List.of(pos));
	}

	/** True if the player may change the rope between two posts: both posts and every span cell between them. */
	public static boolean mayEditRope(@Nullable Player player, Level level, BlockPos postA, BlockPos postB) {
		if (player == null || level.isClientSide) return true;
		List<BlockPos> cells = new ArrayList<>(VelvetStanchionBlockEntity.computeSpanCells(postA, postB));
		cells.add(postA);
		cells.add(postB);
		return mayEdit(player, level, cells);
	}

	/** True if the player may change every rope attached to the post at {@code postPos}. */
	public static boolean mayEditAllRopes(@Nullable Player player, Level level, BlockPos postPos, VelvetStanchionBlockEntity post) {
		if (player == null || level.isClientSide) return true;
		for (BlockPos rel : post.getOffsets()) {
			if (!mayEditRope(player, level, postPos, postPos.offset(rel))) return false;
		}
		return true;
	}

	/** Tells the player the action was refused because of a claim. */
	public static void notifyDenied(Player player) {
		player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.endless_paintings.claim_denied")
				.withStyle(net.minecraft.ChatFormatting.RED), true);
	}

	/** Looks up the claims mod now instead of at the first check. Safe to call more than once. */
	public static void init() {
		if (!ensureInitialized() && !FabricLoader.getInstance().isModLoaded(OPAC_MOD_ID)) {
			LOGGER.info("Open Parties and Claims not installed: ropes, gallery lamps and plaques are not claim-checked");
		}
	}

	private static boolean ensureInitialized() {
		if (!initialized) {
			synchronized (ClaimProtection.class) {
				if (!initialized) {
					lookUpOpac();
					initialized = true;
				}
			}
		}
		return opacHasAccess != null;
	}

	private static void lookUpOpac() {
		if (!FabricLoader.getInstance().isModLoaded(OPAC_MOD_ID)) return;
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> api = Class.forName("xaero.pac.common.server.api.OpenPACServerAPI");
			Class<?> protection = Class.forName("xaero.pac.common.server.claims.protection.api.IChunkProtectionAPI");
			opacGet = lookup.findStatic(api, "get", MethodType.methodType(api, MinecraftServer.class));
			opacProtection = lookup.findVirtual(api, "getChunkProtection", MethodType.methodType(protection));
			opacHasAccess = lookup.findVirtual(protection, "hasChunkAccess",
					MethodType.methodType(boolean.class, Entity.class, ResourceLocation.class, int.class, int.class));
			LOGGER.info("Open Parties and Claims found: ropes, gallery lamps and plaques respect claims");
		} catch (Throwable t) {
			opacGet = null;
			opacProtection = null;
			opacHasAccess = null;
			LOGGER.warn("Open Parties and Claims is installed but its API could not be found; claim checks are off", t);
		}
	}

	private static void logFailure(Throwable t) {
		if (!failureLogged) {
			failureLogged = true;
			LOGGER.warn("Open Parties and Claims claim check failed; allowing the edit", t);
		}
	}

}
