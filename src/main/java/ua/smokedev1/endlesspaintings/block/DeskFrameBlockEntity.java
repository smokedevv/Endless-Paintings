package ua.smokedev1.endlesspaintings.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.registry.ModBlockEntities;

public final class DeskFrameBlockEntity extends BlockEntity {
	private ItemStack painting = ItemStack.EMPTY;

	public DeskFrameBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.DESK_FRAME, pos, state);
	}

	public ItemStack getPainting() {
		return painting;
	}

	public void setPainting(ItemStack stack) {
		this.painting = stack == null ? ItemStack.EMPTY : stack.copyWithCount(1);
		markDirtyAndSync();
	}

	public ItemStack removePainting() {
		ItemStack old = this.painting;
		this.painting = ItemStack.EMPTY;
		markDirtyAndSync();
		return old;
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
		CompoundTag tag = new CompoundTag();
		saveAdditional(tag, registries);
		return tag;
	}

	@Override
	public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		boolean hasPainting = !this.painting.isEmpty();
		tag.putBoolean("HasPainting", hasPainting);
		if (hasPainting) {
			tag.put("Painting", this.painting.save(registries));
		}
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		if (tag.contains("Painting") && (!tag.contains("HasPainting") || tag.getBoolean("HasPainting"))) {
			this.painting = ItemStack.parseOptional(registries, tag.getCompound("Painting"));
		} else {
			this.painting = ItemStack.EMPTY;
		}
	}
}
