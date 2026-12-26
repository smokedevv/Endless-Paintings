package ua.smokedev1.endlesspaintings.block;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.EaselAccessMode;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaintingSize;
import ua.smokedev1.endlesspaintings.menu.EaselMenu;
import ua.smokedev1.endlesspaintings.network.payload.SaveEaselDraftPayload;
import ua.smokedev1.endlesspaintings.registry.ModBlockEntities;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class EaselBlockEntity extends BlockEntity implements WorldlyContainer, ExtendedScreenHandlerFactory<BlockPos> {
	public static final int SLOT_INPUT = 0;
	public static final int SLOT_OUTPUT = 1;
	public static final int SLOT_PAINT = 2;
	public static final int CONTAINER_SIZE = 3;
	public static final int MAX_TRUSTED_PLAYERS = 3;
	private static final int[] NO_AUTOMATION_SLOTS = new int[0];

	public record TrustedPlayer(UUID uuid, String name) {
	}

	private final NonNullList<ItemStack> items = NonNullList.withSize(CONTAINER_SIZE, ItemStack.EMPTY);

	// Privacy & access control (persisted on LOWER half; synced metadata ONLY — never draft PNG bytes!)
	private @Nullable UUID ownerUuid;
	private String ownerName = "";
	private EaselAccessMode accessMode = EaselAccessMode.PRIVATE;
	private final List<TrustedPlayer> trustedPlayers = new ArrayList<>();

	// Live WIP sketch (persisted in-memory on Easel; flushed to single drafts/<uuid>.png ONLY when taken out!)
	private PaintingSize draftSize = PaintingSize.S2X2;
	private byte[] draftPngBytes = new byte[0];
	private @Nullable UUID activeDraftId;
	private long inputGeneration = 0L;
	// Paint already paid for the canvas in SLOT_INPUT: credit carried in by the item plus paint spent this session.
	// Kept across bucket swaps and persisted, so paint is never charged twice; reset only when the input changes.
	private int sessionSpentPaint = 0;
	private int initialInputPaintedPixels = 0;
	private String lastSentArtworkHash = "";

	// Paint fuel synced from the Paint Bucket currently sitting in SLOT_PAINT
	private final net.minecraft.world.inventory.ContainerData paintData = new net.minecraft.world.inventory.ContainerData() {
		@Override
		public int get(int index) {
			return index == 0 ? getPaintLevel() : 0;
		}

		@Override
		public void set(int index, int value) {
			// Synced directly via SLOT_PAINT ItemStack component
		}

		@Override
		public int getCount() {
			return 1;
		}
	};

	public EaselBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.EASEL, pos, state);
	}

	public boolean isUpperHalf() {
		BlockState st = getBlockState();
		return st.hasProperty(EaselBlock.HALF) && st.getValue(EaselBlock.HALF) == DoubleBlockHalf.UPPER;
	}

	public @Nullable EaselBlockEntity resolveLower() {
		if (!isUpperHalf()) {
			return this;
		}
		if (this.level != null && this.level.getBlockEntity(this.worldPosition.below()) instanceof EaselBlockEntity lower && !lower.isUpperHalf()) {
			return lower;
		}
		return null;
	}

	// --- Ownership & Privacy ---

	public void setOwner(Player player) {
		EaselBlockEntity base = resolveLower();
		if (base == null) return;
		base.ownerUuid = player.getUUID();
		base.ownerName = PaintingData.sanitizeText(player.getGameProfile().getName(), PaintingData.MAX_AUTHOR_LENGTH);
		base.markDirtyAndSync();
	}

	public @Nullable UUID getOwnerUuid() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.ownerUuid : null;
	}

	public String getOwnerName() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.ownerName : "";
	}

	public EaselAccessMode getAccessMode() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.accessMode : EaselAccessMode.PRIVATE;
	}

	public List<TrustedPlayer> getTrustedPlayers() {
		EaselBlockEntity base = resolveLower();
		return base != null ? Collections.unmodifiableList(base.trustedPlayers) : List.of();
	}

	public boolean isOwnerOrOp(Player player) {
		EaselBlockEntity base = resolveLower();
		if (base == null) return false;
		// An easel with no owner (placed by a command, a structure or an old save) is set up by admins only
		if (base.ownerUuid != null && base.ownerUuid.equals(player.getUUID())) return true;
		return player.hasPermissions(EndlessPaintingsMod.getServerConfig().adminPermissionLevel());
	}

	public boolean canAccess(Player player) {
		EaselBlockEntity base = resolveLower();
		if (base == null) return false;
		if (base.accessMode == EaselAccessMode.PUBLIC) return true;
		if (base.ownerUuid != null && base.ownerUuid.equals(player.getUUID())) return true;
		if (player.hasPermissions(EndlessPaintingsMod.getServerConfig().adminPermissionLevel())) return true;
		if (base.accessMode == EaselAccessMode.TRUSTED) {
			UUID pid = player.getUUID();
			for (TrustedPlayer tp : base.trustedPlayers) {
				if (tp.uuid().equals(pid)) return true;
			}
		}
		return false;
	}

	public boolean canViewerSeeArtwork(@Nullable UUID viewerUuid, boolean isOp) {
		EaselBlockEntity base = resolveLower();
		if (base == null) return false;
		if (base.accessMode == EaselAccessMode.PUBLIC) return true;
		if (isOp) return true;
		if (viewerUuid == null) return false;
		if (base.ownerUuid != null && base.ownerUuid.equals(viewerUuid)) return true;
		if (base.accessMode == EaselAccessMode.TRUSTED) {
			for (TrustedPlayer tp : base.trustedPlayers) {
				if (tp.uuid().equals(viewerUuid)) return true;
			}
		}
		return false;
	}

	public boolean hasOwner() {
		EaselBlockEntity base = resolveLower();
		return base != null && base.ownerUuid != null;
	}

	public void setAccessMode(EaselAccessMode mode) {
		EaselBlockEntity base = resolveLower();
		if (base == null || mode == null) return;
		base.accessMode = mode;
		base.markDirtyAndSync();
	}

	public boolean addTrustedPlayer(UUID uuid, String name) {
		EaselBlockEntity base = resolveLower();
		if (base == null || uuid == null) return false;
		if (uuid.equals(base.ownerUuid)) return false;
		for (TrustedPlayer tp : base.trustedPlayers) {
			if (tp.uuid().equals(uuid)) return false;
		}
		if (base.trustedPlayers.size() >= MAX_TRUSTED_PLAYERS) return false;
		base.trustedPlayers.add(new TrustedPlayer(uuid, PaintingData.sanitizeText(name, PaintingData.MAX_AUTHOR_LENGTH)));
		base.markDirtyAndSync();
		return true;
	}

	public boolean removeTrustedPlayer(String name) {
		EaselBlockEntity base = resolveLower();
		if (base == null || name == null || name.isBlank()) return false;
		boolean removed = base.trustedPlayers.removeIf(tp -> tp.name().equalsIgnoreCase(name.trim()));
		if (removed) {
			base.markDirtyAndSync();
		}
		return removed;
	}

	// --- Paint Bucket Reservoir (draws directly from the Paint Bucket in SLOT_PAINT) ---

	public int getPaintLevel() {
		EaselBlockEntity base = resolveLower();
		if (base == null) return 0;
		return ua.smokedev1.endlesspaintings.item.PaintBucketItem.getPaint(base.items.get(SLOT_PAINT));
	}

	public int getMaxPaintLevel() {
		EaselBlockEntity base = resolveLower();
		if (base == null) return ua.smokedev1.endlesspaintings.item.PaintBucketItem.MAX_PAINT;
		ItemStack bucket = base.items.get(SLOT_PAINT);
		return bucket.is(ModItems.PAINT_BUCKET)
				? ua.smokedev1.endlesspaintings.item.PaintBucketItem.getMaxPaint(bucket)
				: ua.smokedev1.endlesspaintings.item.PaintBucketItem.MAX_PAINT;
	}

	public boolean isInfiniteBucket() {
		EaselBlockEntity base = resolveLower();
		if (base == null) return false;
		ItemStack bucket = base.items.get(SLOT_PAINT);
		return bucket.is(ModItems.PAINT_BUCKET) && ua.smokedev1.endlesspaintings.item.PaintBucketItem.isInfinite(bucket);
	}

	public net.minecraft.world.inventory.ContainerData getPaintData() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.paintData : this.paintData;
	}

	public int adjustPaint(int delta) {
		EaselBlockEntity base = resolveLower();
		if (base == null || delta == 0) return 0;
		ItemStack bucket = base.items.get(SLOT_PAINT);
		if (!bucket.is(ModItems.PAINT_BUCKET)) return 0;
		if (ua.smokedev1.endlesspaintings.item.PaintBucketItem.isInfinite(bucket)) return 0;
		int cur = ua.smokedev1.endlesspaintings.item.PaintBucketItem.getPaint(bucket);
		int cap = ua.smokedev1.endlesspaintings.item.PaintBucketItem.getMaxPaint(bucket);
		int next = net.minecraft.util.Mth.clamp(cur + delta, 0, cap);
		int applied = next - cur;
		if (applied != 0) {
			ua.smokedev1.endlesspaintings.item.PaintBucketItem.setPaint(bucket, next);
			base.markDirtyAndSync();
		}
		return applied;
	}

	public long getInputGeneration() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.inputGeneration : this.inputGeneration;
	}

	public int getSessionSpentPaint() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.sessionSpentPaint : this.sessionSpentPaint;
	}

	public void setSessionSpentPaint(int amount) {
		EaselBlockEntity base = resolveLower();
		if (base == null) return;
		base.sessionSpentPaint = Math.max(0, Math.min(1_000_000, amount));
		base.clampInputCredit();
	}

	/**
	 * Keeps the paint credit stored on the canvas in SLOT_INPUT within the paint actually paid for. An undo refund
	 * lowers sessionSpentPaint, and without this the item would keep credit for paint that went back to the bucket.
	 */
	private void clampInputCredit() {
		ItemStack input = this.items.get(SLOT_INPUT);
		if (!input.is(ModItems.UNFINISHED_PAINTING)) return;
		PaintingData pd = input.get(ModDataComponents.PAINTING_DATA);
		if (pd == null) return;
		int paid = this.initialInputPaintedPixels + this.sessionSpentPaint;
		if (pd.paintedPixels() > paid) {
			input.set(ModDataComponents.PAINTING_DATA, pd.withPaintedPixels(paid));
			setChanged();
		}
	}

	public @Nullable UUID getActiveDraftId() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.activeDraftId : null;
	}

	public void resetSessionSpentPaint() {
		EaselBlockEntity base = resolveLower();
		if (base != null) {
			base.sessionSpentPaint = 0;
		}
	}

	public int getInitialInputPaintedPixels() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.initialInputPaintedPixels : this.initialInputPaintedPixels;
	}

	// --- Live WIP Draft ---

	public PaintingSize getDraftSize() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.draftSize : PaintingSize.S2X2;
	}

	public byte[] getDraftPngBytes() {
		EaselBlockEntity base = resolveLower();
		return base != null ? base.draftPngBytes : new byte[0];
	}

	public void setDraft(PaintingSize size, byte[] pngBytes) {
		EaselBlockEntity base = resolveLower();
		if (base == null) return;
		base.draftSize = size != null ? size : PaintingSize.S2X2;
		base.draftPngBytes = (pngBytes != null && pngBytes.length <= SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES)
				? pngBytes.clone()
				: new byte[0];
		base.markDirtyAndSync();
	}

	public void clearDraft() {
		EaselBlockEntity base = resolveLower();
		if (base == null) return;
		base.draftPngBytes = new byte[0];
		base.markDirtyAndSync();
	}

	/**
	 * Marks the canvas in SLOT_INPUT as an Unfinished Painting tied to a single reusable Draft UUID.
	 * Zero files are written to WorldImageStorage while painting; the single draft file is flushed only when taken out.
	 */
	public void ensureUnfinishedInputItem(PaintingSize size, UUID authorUuid, String authorName, int pixelWidth, int pixelHeight, int paintedPixels) {
		EaselBlockEntity base = resolveLower();
		if (base == null) return;
		ItemStack input = base.items.get(SLOT_INPUT);
		if (!input.is(ModItems.BLANK_CANVAS) && !input.is(ModItems.UNFINISHED_PAINTING) && !input.is(ModItems.CUSTOM_PAINTING)) {
			return;
		}
		if (base.activeDraftId == null) {
			UUID existing = input.get(ModDataComponents.DRAFT_ID);
			base.activeDraftId = existing != null ? existing : UUID.randomUUID();
		}
		PaintingSize safeSize = size != null ? size : PaintingSize.S2X2;
		PaintingData prevData = input.get(ModDataComponents.PAINTING_DATA);
		ua.smokedev1.endlesspaintings.data.FrameStyle preservedFrame = (prevData != null)
				? prevData.frameStyle()
				: ua.smokedev1.endlesspaintings.data.FrameStyle.FRAMELESS;
		// On an Unfinished Painting, painted_pixels is the paint credit used when it is put back on an easel.
		// Drafts are saved without charging paint, so record only pixels that were actually paid for.
		int paidCredit = base.initialInputPaintedPixels + base.sessionSpentPaint;
		int safePainted = paintedPixels >= 0 ? Math.min(paintedPixels, paidCredit) : 0;
		PaintingData wipData = PaintingData.sanitized(
				"", safeSize.width(), safeSize.height(),
				ua.smokedev1.endlesspaintings.data.FitMode.CONTAIN,
				"", authorUuid, authorName,
				0.0F, 0.0F, 1.0F, 1.0F,
				preservedFrame,
				0L, false,
				pixelWidth, pixelHeight, safePainted
		);
		var preservedTemplate = input.get(ModDataComponents.TRACING_TEMPLATE);
		ItemStack unfinished = new ItemStack(ModItems.UNFINISHED_PAINTING, 1);
		unfinished.set(ModDataComponents.PAINTING_DATA, wipData);
		unfinished.set(ModDataComponents.DRAFT_ID, base.activeDraftId);
		if (preservedTemplate != null) {
			unfinished.set(ModDataComponents.TRACING_TEMPLATE, preservedTemplate);
		}
		base.items.set(SLOT_INPUT, unfinished);
		base.markDirtyAndSync();
	}

	/**
	 * Atomic server-thread creation of a painted canvas.
	 * Invariant: consumes exactly 1 Blank Canvas (or Unfinished Painting) and outputs at most 1 Custom Painting.
	 * Deletes any temporary WIP draft file on disk so only the 1 final painting remains.
	 */
	public boolean applyPaintingResult(PaintingData data) {
		if (this.isRemoved() || isUpperHalf() || data == null || !data.hasValidHash()) {
			return false;
		}
		ItemStack input = items.get(SLOT_INPUT);
		ItemStack output = items.get(SLOT_OUTPUT);
		boolean validInput = input.is(ModItems.BLANK_CANVAS) || input.is(ModItems.UNFINISHED_PAINTING) || input.is(ModItems.CUSTOM_PAINTING);
		if (!validInput || input.getCount() < 1 || !output.isEmpty()) {
			return false;
		}
		UUID finishedDraftId = this.activeDraftId != null ? this.activeDraftId : input.get(ModDataComponents.DRAFT_ID);
		input.shrink(1);
		if (input.isEmpty()) {
			items.set(SLOT_INPUT, ItemStack.EMPTY);
		}
		ItemStack painted = new ItemStack(ModItems.CUSTOM_PAINTING, 1);
		painted.set(ModDataComponents.PAINTING_DATA, data);
		items.set(SLOT_OUTPUT, painted);
		this.draftPngBytes = new byte[0];
		this.activeDraftId = null;
		this.sessionSpentPaint = 0;
		this.initialInputPaintedPixels = 0;
		this.inputGeneration++;
		if (finishedDraftId != null) {
			ua.smokedev1.endlesspaintings.network.ModNetworking.deleteDraftAsync(finishedDraftId);
		}
		markDirtyAndSync();
		return true;
	}

	public ItemStack getDisplayedStack() {
		EaselBlockEntity base = resolveLower();
		if (base == null) return ItemStack.EMPTY;
		ItemStack out = base.items.get(SLOT_OUTPUT);
		if (!out.isEmpty()) return out;
		return base.items.get(SLOT_INPUT);
	}

	private void markDirtyAndSync() {
		setChanged();
		if (this.level != null && !this.level.isClientSide) {
			BlockState state = getBlockState();
			this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
			// The shared tag hides the artwork hash, so tell authorized viewers when the shown painting changes.
			if (!isUpperHalf() && hidesArtworkFromSharedSync() && this.level.getServer() != null
					&& !getDisplayedArtworkHash().equals(this.lastSentArtworkHash)) {
				ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastDraftPrivacyAware(this.level.getServer(), this);
			}
		}
	}

	/** Called by ModNetworking after it sent the artwork hash to authorized viewers. */
	public void markArtworkHashSent(String hash) {
		EaselBlockEntity base = resolveLower();
		if (base != null) base.lastSentArtworkHash = hash != null ? hash : "";
	}

	/**
	 * Broadcast sync tag intentionally EXCLUDES draftPngBytes so unauthorized clients
	 * NEVER receive private WIP sketch bytes! Draft bytes are sent selectively via EaselDraftSyncPayload.
	 */
	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = new CompoundTag();
		if (!isUpperHalf()) {
			ContainerHelper.saveAllItems(tag, hidesArtworkFromSharedSync() ? withoutArtworkHashes(this.items) : this.items, registries);
			writeAccessMetadata(tag);
			tag.putByte("DraftSize", (byte) this.draftSize.ordinal());
		}
		return tag;
	}

	/**
	 * The block entity update tag reaches every player tracking the chunk, so on a non-public easel the finished
	 * painting's image hash is left out of it. Authorized viewers get the hash through EaselDraftSyncPayload.
	 */
	private boolean hidesArtworkFromSharedSync() {
		return this.accessMode != EaselAccessMode.PUBLIC;
	}

	private static NonNullList<ItemStack> withoutArtworkHashes(NonNullList<ItemStack> source) {
		NonNullList<ItemStack> copy = NonNullList.withSize(source.size(), ItemStack.EMPTY);
		for (int i = 0; i < source.size(); i++) {
			ItemStack stack = source.get(i);
			PaintingData data = stack.get(ModDataComponents.PAINTING_DATA);
			if (data != null && !data.hash().isEmpty()) {
				ItemStack stripped = stack.copy();
				stripped.set(ModDataComponents.PAINTING_DATA, data.withHash(""));
				copy.set(i, stripped);
			} else {
				copy.set(i, stack);
			}
		}
		return copy;
	}

	/** Hash of the finished painting currently shown on the easel, or "" if none. */
	public String getDisplayedArtworkHash() {
		ItemStack shown = getDisplayedStack();
		if (!shown.is(ModItems.CUSTOM_PAINTING)) return "";
		PaintingData data = shown.get(ModDataComponents.PAINTING_DATA);
		return data != null && data.hasValidHash() ? data.hash() : "";
	}

	@Override
	public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	// --- ExtendedScreenHandlerFactory ---

	@Override
	public BlockPos getScreenOpeningData(ServerPlayer player) {
		return this.worldPosition;
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("container.endless_paintings.easel");
	}

	@Override
	public AbstractContainerMenu createMenu(int syncId, Inventory playerInventory, Player player) {
		return new EaselMenu(syncId, playerInventory, this, this.getPaintData(), this.worldPosition);
	}

	// --- WorldlyContainer (automation strictly disabled) ---

	@Override
	public int[] getSlotsForFace(Direction side) {
		return NO_AUTOMATION_SLOTS;
	}

	@Override
	public boolean canPlaceItemThroughFace(int index, ItemStack itemStack, @Nullable Direction direction) {
		return false;
	}

	@Override
	public boolean canTakeItemThroughFace(int index, ItemStack stack, Direction direction) {
		return false;
	}

	@Override
	public int getContainerSize() {
		return CONTAINER_SIZE;
	}

	@Override
	public boolean isEmpty() {
		EaselBlockEntity base = resolveLower();
		if (base == null) return true;
		for (ItemStack stack : base.items) {
			if (!stack.isEmpty()) return false;
		}
		return true;
	}

	@Override
	public ItemStack getItem(int slot) {
		EaselBlockEntity base = resolveLower();
		if (base == null) return ItemStack.EMPTY;
		return slot >= 0 && slot < base.items.size() ? base.items.get(slot) : ItemStack.EMPTY;
	}

	@Override
	public ItemStack removeItem(int slot, int amount) {
		if (isUpperHalf()) return ItemStack.EMPTY;
		ItemStack result = ContainerHelper.removeItem(items, slot, amount);
		if (!result.isEmpty()) {
			if (slot == SLOT_INPUT) {
				this.inputGeneration++;
				this.sessionSpentPaint = 0;
				clearDraftIfInputEmpty();
			}
			markDirtyAndSync();
		}
		return result;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		if (isUpperHalf()) return ItemStack.EMPTY;
		ItemStack removed = ContainerHelper.takeItem(items, slot);
		if (!removed.isEmpty()) {
			if (slot == SLOT_INPUT) {
				this.inputGeneration++;
				this.sessionSpentPaint = 0;
				clearDraftIfInputEmpty();
			}
			markDirtyAndSync();
		}
		return removed;
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		if (isUpperHalf()) return;
		if (slot < 0 || slot >= items.size()) return;

		if (slot == SLOT_INPUT) {
			UUID incomingDraftId = stack.get(ModDataComponents.DRAFT_ID);
			boolean sameDraft = this.activeDraftId != null && this.activeDraftId.equals(incomingDraftId);
			if (!sameDraft) {
				flushAndResetCurrentDraft(false);
			}
			this.inputGeneration++;
			this.sessionSpentPaint = 0;
			if (stack.is(ModItems.UNFINISHED_PAINTING) || stack.is(ModItems.CUSTOM_PAINTING)) {
				PaintingData pd = stack.get(ModDataComponents.PAINTING_DATA);
				this.initialInputPaintedPixels = (pd != null && pd.paintedPixels() >= 0) ? pd.paintedPixels() : 0;
			} else {
				this.initialInputPaintedPixels = 0;
			}
		}

		items.set(slot, stack);
		if (stack.getCount() > getMaxStackSize()) {
			stack.setCount(getMaxStackSize());
		}
		if (slot == SLOT_INPUT) {
			if ((stack.is(ModItems.UNFINISHED_PAINTING) || stack.is(ModItems.CUSTOM_PAINTING))
					&& this.level != null && !this.level.isClientSide && this.level.getServer() != null) {
				this.activeDraftId = stack.get(ModDataComponents.DRAFT_ID);
				ua.smokedev1.endlesspaintings.network.ModNetworking.loadUnfinishedDraftIntoEasel(
						this.level.getServer(), this, stack, this.inputGeneration);
			} else if (this.level != null && !this.level.isClientSide && this.level.getServer() != null) {
				ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastDraftPrivacyAware(this.level.getServer(), this);
			}
		}
		markDirtyAndSync();
	}

	private void flushAndResetCurrentDraft(boolean broadcast) {
		if (this.draftPngBytes.length > 0 && this.activeDraftId != null && this.level != null && !this.level.isClientSide) {
			ua.smokedev1.endlesspaintings.network.ModNetworking.saveDraftToDiskAsync(this.activeDraftId, this.draftPngBytes.clone());
		}
		boolean hadDraft = this.draftPngBytes.length > 0;
		this.draftPngBytes = new byte[0];
		this.activeDraftId = null;
		if (broadcast && hadDraft && this.level != null && !this.level.isClientSide && this.level.getServer() != null) {
			ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastDraftPrivacyAware(this.level.getServer(), this);
		}
	}

	private void clearDraftIfInputEmpty() {
		if (items.get(SLOT_INPUT).isEmpty()) {
			flushAndResetCurrentDraft(true);
		}
	}

	@Override
	public boolean canPlaceItem(int slot, ItemStack stack) {
		if (slot == SLOT_PAINT) {
			return stack.is(ModItems.PAINT_BUCKET);
		}
		if (slot != SLOT_INPUT) return false;
		if (stack.is(ModItems.BLANK_CANVAS) || stack.is(ModItems.UNFINISHED_PAINTING)) {
			return true;
		}
		if (stack.is(ModItems.CUSTOM_PAINTING)) {
			PaintingData data = stack.get(ModDataComponents.PAINTING_DATA);
			return data != null && data.hasValidHash() && !data.copy();
		}
		return false;
	}

	@Override
	public boolean stillValid(Player player) {
		if (this.isRemoved() || this.level == null || player.level() != this.level) {
			return false;
		}
		if (this.level.getBlockEntity(this.worldPosition) != this) {
			return false;
		}
		if (!canAccess(player)) {
			return false;
		}
		return player.distanceToSqr(
				this.worldPosition.getX() + 0.5,
				this.worldPosition.getY() + 0.5,
				this.worldPosition.getZ() + 0.5
		) <= 64.0;
	}

	public void flushDraftAndClearOnBreak() {
		EaselBlockEntity base = resolveLower();
		if (base == null) return;
		if (base.draftPngBytes.length > 0 && base.activeDraftId != null && base.level != null && !base.level.isClientSide) {
			ua.smokedev1.endlesspaintings.network.ModNetworking.saveDraftToDiskAsync(base.activeDraftId, base.draftPngBytes.clone());
		}
		boolean hadDraft = base.draftPngBytes.length > 0;
		base.draftPngBytes = new byte[0];
		base.activeDraftId = null;
		if (hadDraft && base.level != null && !base.level.isClientSide && base.level.getServer() != null) {
			ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastDraftPrivacyAware(base.level.getServer(), base);
		}
	}

	@Override
	public void clearContent() {
		items.clear();
		markDirtyAndSync();
	}

	// --- Persistence ---

	private void writeAccessMetadata(CompoundTag tag) {
		if (this.ownerUuid != null) {
			tag.putUUID("OwnerUuid", this.ownerUuid);
		}
		tag.putString("OwnerName", this.ownerName);
		tag.putByte("AccessMode", (byte) this.accessMode.ordinal());
		ListTag list = new ListTag();
		for (TrustedPlayer tp : this.trustedPlayers) {
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Uuid", tp.uuid());
			entry.putString("Name", tp.name());
			list.add(entry);
		}
		tag.put("TrustedPlayers", list);
	}

	private void readAccessMetadata(CompoundTag tag) {
		this.ownerUuid = tag.hasUUID("OwnerUuid") ? tag.getUUID("OwnerUuid") : null;
		this.ownerName = PaintingData.sanitizeText(tag.getString("OwnerName"), PaintingData.MAX_AUTHOR_LENGTH);
		this.accessMode = EaselAccessMode.byOrdinalSafe(tag.getByte("AccessMode"));
		this.trustedPlayers.clear();
		if (tag.contains("TrustedPlayers", Tag.TAG_LIST)) {
			ListTag list = tag.getList("TrustedPlayers", Tag.TAG_COMPOUND);
			for (int i = 0; i < list.size() && this.trustedPlayers.size() < MAX_TRUSTED_PLAYERS; i++) {
				CompoundTag entry = list.getCompound(i);
				if (entry.hasUUID("Uuid")) {
					this.trustedPlayers.add(new TrustedPlayer(
							entry.getUUID("Uuid"),
							PaintingData.sanitizeText(entry.getString("Name"), PaintingData.MAX_AUTHOR_LENGTH)
					));
				}
			}
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (!isUpperHalf()) {
			ContainerHelper.saveAllItems(tag, this.items, registries);
			writeAccessMetadata(tag);
			tag.putByte("DraftSize", (byte) this.draftSize.ordinal());
			if (this.activeDraftId != null) {
				tag.putUUID("DraftId", this.activeDraftId);
			}
			if (this.draftPngBytes.length > 0) {
				tag.putByteArray("DraftPng", this.draftPngBytes);
			}
			tag.putInt("SessionSpentPaint", this.sessionSpentPaint);
			tag.putInt("InitialPaintedCredit", this.initialInputPaintedPixels);
		}
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		this.items.clear();
		if (!isUpperHalf()) {
			ContainerHelper.loadAllItems(tag, this.items, registries);
			readAccessMetadata(tag);
			this.draftSize = PaintingSize.byIndexSafe(tag.getByte("DraftSize"));
			this.activeDraftId = tag.hasUUID("DraftId") ? tag.getUUID("DraftId") : null;
			this.sessionSpentPaint = Math.max(0, Math.min(1_000_000, tag.getInt("SessionSpentPaint")));
			this.initialInputPaintedPixels = Math.max(0, Math.min(1_000_000, tag.getInt("InitialPaintedCredit")));
			if (tag.contains("DraftPng", Tag.TAG_BYTE_ARRAY)) {
				byte[] raw = tag.getByteArray("DraftPng");
				this.draftPngBytes = raw.length <= SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES ? raw : new byte[0];
			} else if (this.level != null && !this.level.isClientSide) {
				this.draftPngBytes = new byte[0];
			}
		}
	}
}
