package ua.smokedev1.endlesspaintings.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.registry.ModBlockEntities;
import ua.smokedev1.endlesspaintings.registry.ModBlocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stores stretched velvet rope connections (relative offsets up to 5 blocks away, straight, diagonal or sloped),
 * the colour of every rope, this post's own rope colour (kept on the item when the post is broken),
 * and the UUID of any player currently pulling a live rope from this post.
 */
public final class VelvetStanchionBlockEntity extends BlockEntity {
	public static final int MAX_CONNECTIONS = 6;
	public static final double MAX_ROPE_DISTANCE = 5.05;
	public static final double MAX_ROPE_DIST_SQR = MAX_ROPE_DISTANCE * MAX_ROPE_DISTANCE;
	public static final int MAX_VERTICAL_DELTA = 2;
	public static final double MAX_PULL_HOLD_DIST_SQR = 7.5 * 7.5;
	/** Colour id meaning "classic crimson velvet" (not a vanilla dye). */
	public static final int DEFAULT_COLOR = -1;
	public static final int CRIMSON_RGB = 0xA8203A;

	/** Client-side listener notified when a rope disappears (used for the cut / fall animation). */
	public interface RopeRemovedListener {
		void onRopeRemoved(Level level, BlockPos posA, BlockPos posB, int rgb);
	}

	@Nullable
	public static volatile RopeRemovedListener clientRopeRemovedListener;

	private static final Map<UUID, GlobalPos> ACTIVE_PULLS = new ConcurrentHashMap<>();

	private final List<BlockPos> offsets = new ArrayList<>();
	private final List<Integer> colors = new ArrayList<>();
	private int ropeColor = DEFAULT_COLOR;
	@Nullable
	private UUID pullingPlayerUuid;

	public VelvetStanchionBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.VELVET_STANCHION, pos, state);
	}

	// ------------------------------------------------------------------ accessors

	public List<BlockPos> getOffsets() {
		return Collections.unmodifiableList(offsets);
	}

	public int getConnectionColor(int index) {
		return index >= 0 && index < colors.size() ? colors.get(index) : DEFAULT_COLOR;
	}

	public int getRopeColor() {
		return ropeColor;
	}

	public @Nullable UUID getPullingPlayerUuid() {
		return pullingPlayerUuid;
	}

	public boolean isConnectedTo(BlockPos otherWorldPos) {
		return offsets.contains(otherWorldPos.subtract(this.worldPosition));
	}

	public static int rgbFor(int colorId) {
		if (colorId < 0 || colorId > 15) return CRIMSON_RGB;
		return DyeColor.byId(colorId).getTextureDiffuseColor() & 0xFFFFFF;
	}

	/** Deterministic ordering so each connected pair A<->B is rendered by exactly ONE endpoint. */
	public static boolean isCanonicalOwner(BlockPos offset) {
		if (offset.getX() != 0) return offset.getX() > 0;
		if (offset.getZ() != 0) return offset.getZ() > 0;
		return offset.getY() > 0;
	}

	// ------------------------------------------------------------------ live pulling

	public static void clearAllPulls() {
		ACTIVE_PULLS.clear();
	}

	public static @Nullable GlobalPos getActivePull(UUID playerUuid) {
		return ACTIVE_PULLS.get(playerUuid);
	}

	public static void startPulling(ServerLevel level, BlockPos postPos, Player player) {
		cancelActivePull(level.getServer(), player.getUUID(), false);
		if (level.getBlockEntity(postPos) instanceof VelvetStanchionBlockEntity be) {
			be.pullingPlayerUuid = player.getUUID();
			ACTIVE_PULLS.put(player.getUUID(), GlobalPos.of(level.dimension(), postPos.immutable()));
			be.sync();
		}
	}

	public static void cancelActivePull(@Nullable net.minecraft.server.MinecraftServer server, UUID playerUuid, boolean playSound) {
		GlobalPos prev = ACTIVE_PULLS.remove(playerUuid);
		if (prev == null || server == null) return;
		ServerLevel prevLevel = server.getLevel(prev.dimension());
		if (prevLevel != null && prevLevel.isLoaded(prev.pos())
				&& prevLevel.getBlockEntity(prev.pos()) instanceof VelvetStanchionBlockEntity be
				&& playerUuid.equals(be.pullingPlayerUuid)) {
			be.pullingPlayerUuid = null;
			be.sync();
			if (playSound) {
				prevLevel.playSound(null, prev.pos(), SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 0.65F, 1.15F);
			}
		}
	}

	// ------------------------------------------------------------------ connections

	public static boolean canConnectDistance(BlockPos a, BlockPos b) {
		if (a.equals(b)) return false;
		if (Math.abs(a.getY() - b.getY()) > MAX_VERTICAL_DELTA) return false;
		return a.distSqr(b) <= MAX_ROPE_DIST_SQR;
	}

	/** Connects A and B using A's rope colour (the post the rope was pulled from). */
	public static boolean connectPair(Level level, BlockPos posA, BlockPos posB) {
		int color = level.getBlockEntity(posA) instanceof VelvetStanchionBlockEntity be ? be.ropeColor : DEFAULT_COLOR;
		return connectPair(level, posA, posB, color);
	}

	public static boolean connectPair(Level level, BlockPos posA, BlockPos posB, int color) {
		if (!canConnectDistance(posA, posB)) return false;
		if (!level.isLoaded(posA) || !level.isLoaded(posB)) return false; // never load a chunk for this
		if (!(level.getBlockEntity(posA) instanceof VelvetStanchionBlockEntity beA)) return false;
		if (!(level.getBlockEntity(posB) instanceof VelvetStanchionBlockEntity beB)) return false;

		BlockPos relAB = posB.subtract(posA);
		if (beA.offsets.contains(relAB)) return false;
		if (beA.offsets.size() >= MAX_CONNECTIONS || beB.offsets.size() >= MAX_CONNECTIONS) return false;

		beA.offsets.add(relAB);
		beA.colors.add(color);
		beB.offsets.add(posA.subtract(posB));
		beB.colors.add(color);
		beA.sync();
		beB.sync();
		RopeCollisionHelper.invalidateLevel(level);
		placeRopeSpans(level, posA, posB);
		return true;
	}

	public static int getPairRgb(Level level, BlockPos posA, BlockPos posB) {
		if (level.isLoaded(posA) && level.getBlockEntity(posA) instanceof VelvetStanchionBlockEntity beA) {
			int idx = beA.offsets.indexOf(posB.subtract(posA));
			if (idx >= 0) return rgbFor(beA.getConnectionColor(idx));
		}
		if (level.isLoaded(posB) && level.getBlockEntity(posB) instanceof VelvetStanchionBlockEntity beB) {
			int idx = beB.offsets.indexOf(posA.subtract(posB));
			if (idx >= 0) return rgbFor(beB.getConnectionColor(idx));
		}
		return CRIMSON_RGB;
	}

	/**
	 * Drops ropes whose other post is gone. Runs after this post's chunk loads: if the partner was broken while this
	 * chunk was unloaded, the partner could not update this side. Only partners in fully loaded chunks are checked;
	 * a partner that loads later runs the same check from its side.
	 */
	public void validateConnections() {
		if (!(this.level instanceof net.minecraft.server.level.ServerLevel sl) || this.isRemoved() || this.offsets.isEmpty()) return;
		boolean changed = false;
		for (BlockPos rel : List.copyOf(this.offsets)) {
			BlockPos other = this.worldPosition.offset(rel);
			var chunk = sl.getChunkSource().getChunkNow(
					net.minecraft.core.SectionPos.blockToSectionCoord(other.getX()),
					net.minecraft.core.SectionPos.blockToSectionCoord(other.getZ()));
			if (chunk == null) continue;
			boolean partnerOk = chunk.getBlockEntity(other) instanceof VelvetStanchionBlockEntity otherBe
					&& otherBe.offsets.contains(this.worldPosition.subtract(other));
			if (!partnerOk && removeOffset(rel)) {
				changed = true;
				RopeCollisionHelper.invalidateLevel(sl);
				reconcileRopeSpans(sl, this.worldPosition, other);
			}
		}
		if (changed) sync();
	}

	private boolean removeOffset(BlockPos rel) {
		int idx = offsets.indexOf(rel);
		if (idx < 0) return false;
		offsets.remove(idx);
		if (idx < colors.size()) colors.remove(idx);
		return true;
	}

	public static boolean disconnectPair(Level level, BlockPos posA, BlockPos posB) {
		boolean changed = false;
		if (level.isLoaded(posA) && level.getBlockEntity(posA) instanceof VelvetStanchionBlockEntity beA
				&& beA.removeOffset(posB.subtract(posA))) {
			beA.sync();
			changed = true;
		}
		if (level.isLoaded(posB) && level.getBlockEntity(posB) instanceof VelvetStanchionBlockEntity beB
				&& beB.removeOffset(posA.subtract(posB))) {
			beB.sync();
			changed = true;
		}
		if (changed) {
			RopeCollisionHelper.invalidateLevel(level);
		}
		reconcileRopeSpans(level, posA, posB);
		return changed;
	}

	public int disconnectAll() {
		if (this.level == null) return 0;
		if (this.pullingPlayerUuid != null) {
			ACTIVE_PULLS.remove(this.pullingPlayerUuid, GlobalPos.of(this.level.dimension(), this.worldPosition));
			this.pullingPlayerUuid = null;
		}
		List<BlockPos> copy = new ArrayList<>(this.offsets);
		this.offsets.clear();
		this.colors.clear();
		this.sync();
		RopeCollisionHelper.invalidateLevel(this.level);

		for (BlockPos rel : copy) {
			BlockPos other = this.worldPosition.offset(rel);
			if (this.level.isLoaded(other) && this.level.getBlockEntity(other) instanceof VelvetStanchionBlockEntity otherBe
					&& otherBe.removeOffset(this.worldPosition.subtract(other))) {
				otherBe.sync();
			}
			reconcileRopeSpans(this.level, this.worldPosition, other);
		}
		return copy.size();
	}

	/** Picks the connected rope whose horizontal direction best matches where the player looks. */
	public @Nullable BlockPos pickRopeToward(Player player) {
		BlockPos best = null;
		double bestDot = -2.0;
		double lx = player.getLookAngle().x;
		double lz = player.getLookAngle().z;
		for (BlockPos rel : offsets) {
			double len = Math.sqrt(rel.getX() * rel.getX() + rel.getZ() * rel.getZ());
			double dot = len < 1.0E-4 ? 0.0 : (rel.getX() * lx + rel.getZ() * lz) / len;
			if (dot > bestDot) {
				bestDot = dot;
				best = this.worldPosition.offset(rel);
			}
		}
		return best;
	}

	// ------------------------------------------------------------------ dyeing

	/** Dyes this post and every rope attached to it. Returns true if anything changed. */
	public boolean dyeAll(int color) {
		if (this.level == null) return false;
		boolean changed = this.ropeColor != color;
		this.ropeColor = color;
		for (int i = 0; i < offsets.size(); i++) {
			if (colors.get(i) != color) {
				colors.set(i, color);
				changed = true;
				BlockPos other = this.worldPosition.offset(offsets.get(i));
				if (this.level.isLoaded(other) && this.level.getBlockEntity(other) instanceof VelvetStanchionBlockEntity otherBe) {
					otherBe.setConnectionColor(this.worldPosition.subtract(other), color);
				}
			}
		}
		if (changed) sync();
		return changed;
	}

	/** Dyes a single rope between A and B (and both posts' rope colour, so it survives breaking). */
	public static boolean dyePair(Level level, BlockPos posA, BlockPos posB, int color) {
		boolean changed = false;
		if (level.isLoaded(posA) && level.getBlockEntity(posA) instanceof VelvetStanchionBlockEntity beA) {
			changed |= beA.setConnectionColor(posB.subtract(posA), color);
			if (beA.ropeColor != color) {
				beA.ropeColor = color;
				beA.sync();
				changed = true;
			}
		}
		if (level.isLoaded(posB) && level.getBlockEntity(posB) instanceof VelvetStanchionBlockEntity beB) {
			changed |= beB.setConnectionColor(posA.subtract(posB), color);
			if (beB.ropeColor != color) {
				beB.ropeColor = color;
				beB.sync();
				changed = true;
			}
		}
		return changed;
	}

	private boolean setConnectionColor(BlockPos rel, int color) {
		int idx = offsets.indexOf(rel);
		if (idx < 0 || idx >= colors.size() || colors.get(idx) == color) return false;
		colors.set(idx, color);
		sync();
		return true;
	}

	// ------------------------------------------------------------------ invisible span barriers (straight, diagonal, sloped & crossing)

	/**
	 * Computes all intermediate block cells strictly between {@code posA} and {@code posB} along the actual
	 * 3D catenary rope curve so straight, diagonal, and sloped spans align tightly with the rendered rope.
	 */
	public static List<BlockPos> computeSpanCells(BlockPos posA, BlockPos posB) {
		return RopeCollisionHelper.computeSpanCells(posA, posB);
	}

	public static VelvetRopeSpanBlock.SpanShape shapeForEndpoints(BlockPos posA, BlockPos posB) {
		int dx = posB.getX() - posA.getX();
		int dz = posB.getZ() - posA.getZ();
		if (dz == 0) return VelvetRopeSpanBlock.SpanShape.X;
		if (dx == 0) return VelvetRopeSpanBlock.SpanShape.Z;
		return Integer.signum(dx) == Integer.signum(dz)
				? VelvetRopeSpanBlock.SpanShape.DIAG_POS
				: VelvetRopeSpanBlock.SpanShape.DIAG_NEG;
	}

	private static void placeRopeSpans(Level level, BlockPos posA, BlockPos posB) {
		if (level.isClientSide) return;
		VelvetRopeSpanBlock.SpanShape shape = shapeForEndpoints(posA, posB);
		for (BlockPos mid : computeSpanCells(posA, posB)) {
			if (!level.isLoaded(mid)) continue;
			BlockState existing = level.getBlockState(mid);
			if (existing.isAir()) {
				level.setBlock(mid, ModBlocks.VELVET_ROPE_SPAN.defaultBlockState().setValue(VelvetRopeSpanBlock.SHAPE, shape), Block.UPDATE_ALL);
			} else if (existing.is(ModBlocks.VELVET_ROPE_SPAN) && existing.getValue(VelvetRopeSpanBlock.SHAPE) != shape) {
				level.setBlock(mid, existing.setValue(VelvetRopeSpanBlock.SHAPE, VelvetRopeSpanBlock.SpanShape.CROSS), Block.UPDATE_ALL);
			}
		}
	}

	private static void reconcileRopeSpans(Level level, BlockPos posA, BlockPos posB) {
		if (level.isClientSide) return;
		for (BlockPos mid : computeSpanCells(posA, posB)) {
			if (!level.isLoaded(mid) || !level.getBlockState(mid).is(ModBlocks.VELVET_ROPE_SPAN)) continue;
			RopeCollisionHelper.PairScan scan = RopeCollisionHelper.scanEnclosingPairs(level, mid);
			if (!scan.complete()) continue; // a post nearby is in a chunk still loading: leave this cell as it is
			List<BlockPos[]> remaining = scan.pairs();
			if (remaining.isEmpty()) {
				level.setBlock(mid, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			} else if (remaining.size() == 1) {
				VelvetRopeSpanBlock.SpanShape nextShape = shapeForEndpoints(remaining.get(0)[0], remaining.get(0)[1]);
				level.setBlock(mid, ModBlocks.VELVET_ROPE_SPAN.defaultBlockState().setValue(VelvetRopeSpanBlock.SHAPE, nextShape), Block.UPDATE_ALL);
			} else {
				level.setBlock(mid, ModBlocks.VELVET_ROPE_SPAN.defaultBlockState().setValue(VelvetRopeSpanBlock.SHAPE, VelvetRopeSpanBlock.SpanShape.CROSS), Block.UPDATE_ALL);
			}
		}
	}

	// ------------------------------------------------------------------ tick & sync

	public static void serverTick(Level level, BlockPos pos, BlockState state, VelvetStanchionBlockEntity be) {
		if (be.pullingPlayerUuid == null || !(level instanceof ServerLevel serverLevel)) return;
		if ((level.getGameTime() & 7L) != 0L) return;

		Player p = serverLevel.getPlayerByUUID(be.pullingPlayerUuid);
		if (p == null || !p.isAlive() || !p.mayBuild()
				|| p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5) > MAX_PULL_HOLD_DIST_SQR) {
			UUID old = be.pullingPlayerUuid;
			be.pullingPlayerUuid = null;
			ACTIVE_PULLS.remove(old, GlobalPos.of(level.dimension(), pos));
			be.sync();
			serverLevel.playSound(null, pos, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 0.75F, 0.85F);
		}
	}

	public void sync() {
		this.setChanged();
		if (this.level != null && !this.level.isClientSide) {
			this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_ALL);
		}
	}

	// ------------------------------------------------------------------ item components (colour survives breaking)

	@Override
	protected void applyImplicitComponents(BlockEntity.DataComponentInput input) {
		super.applyImplicitComponents(input);
		DyeColor c = input.get(DataComponents.BASE_COLOR);
		this.ropeColor = c != null ? c.getId() : DEFAULT_COLOR;
	}

	@Override
	protected void collectImplicitComponents(DataComponentMap.Builder builder) {
		super.collectImplicitComponents(builder);
		if (ropeColor >= 0 && ropeColor <= 15) {
			builder.set(DataComponents.BASE_COLOR, DyeColor.byId(ropeColor));
		}
	}

	@Override
	public void removeComponentsFromTag(CompoundTag tag) {
		super.removeComponentsFromTag(tag);
		tag.remove("RopeColor");
	}

	// ------------------------------------------------------------------ NBT

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		int[] flat = new int[offsets.size() * 3];
		int[] cols = new int[offsets.size()];
		for (int i = 0; i < offsets.size(); i++) {
			BlockPos rel = offsets.get(i);
			flat[i * 3] = rel.getX();
			flat[i * 3 + 1] = rel.getY();
			flat[i * 3 + 2] = rel.getZ();
			cols[i] = getConnectionColor(i);
		}
		tag.putIntArray("RopeOffsets", flat);
		tag.putIntArray("RopeColors", cols);
		tag.putInt("RopeColor", ropeColor);
	}

	private CompoundTag writeSyncTag(HolderLookup.Provider registries) {
		CompoundTag tag = this.saveWithoutMetadata(registries);
		if (pullingPlayerUuid != null) {
			tag.putUUID("PullingPlayer", pullingPlayerUuid);
		}
		return tag;
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		boolean client = this.level != null && this.level.isClientSide;
		List<BlockPos> oldOffsets = client ? new ArrayList<>(offsets) : List.of();
		List<Integer> oldColors = client ? new ArrayList<>(colors) : List.of();

		offsets.clear();
		colors.clear();
		int[] flat = tag.getIntArray("RopeOffsets");
		int[] cols = tag.getIntArray("RopeColors");
		for (int i = 0; i + 2 < flat.length && offsets.size() < MAX_CONNECTIONS; i += 3) {
			BlockPos rel = new BlockPos(flat[i], flat[i + 1], flat[i + 2]);
			if (!rel.equals(BlockPos.ZERO) && rel.distSqr(BlockPos.ZERO) <= MAX_ROPE_DIST_SQR + 1.0 && !offsets.contains(rel)) {
				int ci = i / 3;
				int c = ci < cols.length ? cols[ci] : DEFAULT_COLOR;
				offsets.add(rel);
				colors.add(c >= -1 && c <= 15 ? c : DEFAULT_COLOR);
			}
		}
		int oldRopeColor = ropeColor;
		int rc = tag.contains("RopeColor") ? tag.getInt("RopeColor") : DEFAULT_COLOR;
		ropeColor = rc >= -1 && rc <= 15 ? rc : DEFAULT_COLOR;
		if (client && oldRopeColor != ropeColor && this.level != null) {
			this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_IMMEDIATE);
		}
		// Live pulls are session-only: only restored from server sync packets, never from disk
		pullingPlayerUuid = client && tag.hasUUID("PullingPlayer") ? tag.getUUID("PullingPlayer") : null;

		if (client && !oldOffsets.equals(offsets)) {
			RopeCollisionHelper.invalidateLevel(this.level);
		}
		// Client: ropes that vanished since the last sync -> play the cut / fall animation
		RopeRemovedListener listener = clientRopeRemovedListener;
		if (client && listener != null) {
			for (int i = 0; i < oldOffsets.size(); i++) {
				BlockPos rel = oldOffsets.get(i);
				if (!offsets.contains(rel)) {
					int c = i < oldColors.size() ? oldColors.get(i) : DEFAULT_COLOR;
					listener.onRopeRemoved(this.level, this.worldPosition, this.worldPosition.offset(rel), rgbFor(c));
				}
			}
		}
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return writeSyncTag(registries);
	}

	@Override
	public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
