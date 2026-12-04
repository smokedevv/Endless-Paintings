package ua.smokedev1.endlesspaintings.block;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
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
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.menu.EaselMenu;
import ua.smokedev1.endlesspaintings.registry.ModBlockEntities;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModItems;

public final class EaselBlockEntity extends BlockEntity implements WorldlyContainer, ExtendedScreenHandlerFactory<BlockPos> {
	public static final int SLOT_INPUT = 0;
	public static final int SLOT_OUTPUT = 1;
	public static final int CONTAINER_SIZE = 2;
	private static final int[] NO_AUTOMATION_SLOTS = new int[0];

	private final NonNullList<ItemStack> items = NonNullList.withSize(CONTAINER_SIZE, ItemStack.EMPTY);

	public EaselBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.EASEL, pos, state);
	}

	private boolean isUpperHalf() {
		BlockState st = getBlockState();
		return st.hasProperty(EaselBlock.HALF) && st.getValue(EaselBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER;
	}

	private @Nullable EaselBlockEntity resolveLower() {
		if (!isUpperHalf()) {
			return this;
		}
		if (this.level != null && this.level.getBlockEntity(this.worldPosition.below()) instanceof EaselBlockEntity lower && !lower.isUpperHalf()) {
			return lower;
		}
		return null;
	}

	/**
	 * Atomic server-thread creation of a painted canvas.
	 * Invariant: consumes exactly 1 Blank Canvas and outputs at most 1 Custom Painting.
	 */
	public boolean applyPaintingResult(PaintingData data) {
		if (this.isRemoved() || data == null || !data.hasValidHash()) {
			return false;
		}
		ItemStack input = items.get(SLOT_INPUT);
		ItemStack output = items.get(SLOT_OUTPUT);
		if (!input.is(ModItems.BLANK_CANVAS) || input.getCount() < 1 || !output.isEmpty()) {
			return false;
		}
		input.shrink(1);
		if (input.isEmpty()) {
			items.set(SLOT_INPUT, ItemStack.EMPTY);
		}
		ItemStack painted = new ItemStack(ModItems.CUSTOM_PAINTING, 1);
		painted.set(ModDataComponents.PAINTING_DATA, data);
		items.set(SLOT_OUTPUT, painted);
		markDirtyAndSync();
		return true;
	}

	/**
	 * Returns the canvas currently displayed physically on the easel stand:
	 * finished painting (slot 1) takes priority over blank canvas (slot 0).
	 */
	public ItemStack getDisplayedStack() {
		ItemStack out = items.get(SLOT_OUTPUT);
		if (!out.isEmpty()) return out;
		return items.get(SLOT_INPUT);
	}

	private void markDirtyAndSync() {
		setChanged();
		if (this.level != null && !this.level.isClientSide) {
			BlockState state = getBlockState();
			this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
		}
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveWithoutMetadata(registries);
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
		return new EaselMenu(syncId, playerInventory, this, this.worldPosition);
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
			markDirtyAndSync();
		}
		return result;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		if (isUpperHalf()) return ItemStack.EMPTY;
		ItemStack removed = ContainerHelper.takeItem(items, slot);
		if (!removed.isEmpty()) {
			markDirtyAndSync();
		}
		return removed;
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		if (isUpperHalf()) return;
		if (slot < 0 || slot >= items.size()) return;
		items.set(slot, stack);
		if (stack.getCount() > getMaxStackSize()) {
			stack.setCount(getMaxStackSize());
		}
		markDirtyAndSync();
	}

	@Override
	public boolean canPlaceItem(int slot, ItemStack stack) {
		return slot == SLOT_INPUT && stack.is(ModItems.BLANK_CANVAS);
	}

	@Override
	public boolean stillValid(Player player) {
		if (this.isRemoved() || this.level == null) {
			return false;
		}
		if (this.level.getBlockEntity(this.worldPosition) != this) {
			return false;
		}
		return player.distanceToSqr(
				this.worldPosition.getX() + 0.5,
				this.worldPosition.getY() + 0.5,
				this.worldPosition.getZ() + 0.5
		) <= 64.0;
	}

	@Override
	public void clearContent() {
		items.clear();
		setChanged();
	}

	// --- Persistence ---

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (!isUpperHalf()) {
			ContainerHelper.saveAllItems(tag, this.items, registries);
		}
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		this.items.clear();
		if (!isUpperHalf()) {
			ContainerHelper.loadAllItems(tag, this.items, registries);
		}
	}
}
