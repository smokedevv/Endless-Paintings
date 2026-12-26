package ua.smokedev1.endlesspaintings.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.entity.CustomPaintingEntity;
import ua.smokedev1.endlesspaintings.registry.ModBlockEntities;

import java.util.List;
import java.util.UUID;

/**
 * Stores curator's exhibit note (up to 3 short lines / 180 chars) and owner UUID for a Gallery Plaque.
 * Dynamically resolves the hung {@link CustomPaintingEntity} directly above it for live metadata.
 */
public final class GalleryPlaqueBlockEntity extends BlockEntity {
	public static final int MAX_DESCRIPTION_LENGTH = 180;
	public static final int MAX_LINES = 3;

	private @Nullable UUID ownerUuid;
	private String description = "";

	public GalleryPlaqueBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.GALLERY_PLAQUE, pos, state);
	}

	public @Nullable UUID getOwnerUuid() {
		return ownerUuid;
	}

	public void setOwner(UUID uuid) {
		this.ownerUuid = uuid;
		markDirtyAndSync();
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String raw) {
		this.description = sanitizeDescription(raw);
		markDirtyAndSync();
	}

	public boolean canEdit(Player player) {
		if (player == null || player.isSpectator()) return false;
		// A plaque with no owner (placed by a command or a structure) is edited by admins only, like an easel
		if (ownerUuid != null && ownerUuid.equals(player.getUUID())) return true;
		return player.hasPermissions(EndlessPaintingsMod.getServerConfig().adminPermissionLevel());
	}

	/**
	 * Finds the hung CustomPaintingEntity directly above this plaque (matching wall facing).
	 */
	public @Nullable CustomPaintingEntity findLinkedPainting() {
		if (this.level == null) return null;
		BlockState st = this.getBlockState();
		Direction facing = st.hasProperty(GalleryPlaqueBlock.FACING) ? st.getValue(GalleryPlaqueBlock.FACING) : Direction.NORTH;
		boolean offset = st.hasProperty(GalleryPlaqueBlock.PART) && st.getValue(GalleryPlaqueBlock.PART) == GalleryPlaqueBlock.Part.MAIN;

		double cx = this.worldPosition.getX() + 0.5;
		double cy = this.worldPosition.getY() + 1.5;
		double cz = this.worldPosition.getZ() + 0.5;
		if (offset) {
			switch (facing) {
				case NORTH -> cx -= 0.5;
				case SOUTH -> cx += 0.5;
				case WEST -> cz += 0.5;
				case EAST -> cz -= 0.5;
				default -> {}
			}
		}

		AABB search = new AABB(cx - 1.5, this.worldPosition.getY() + 0.9, cz - 1.5,
				cx + 1.5, this.worldPosition.getY() + 3.2, cz + 1.5);
		List<CustomPaintingEntity> found = this.level.getEntitiesOfClass(CustomPaintingEntity.class, search,
				e -> e.isAlive() && e.getDirection() == facing);
		CustomPaintingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (CustomPaintingEntity e : found) {
			AABB bb = e.getBoundingBox();
			// Painting's bottom edge should be right above this plaque block (within ~1.2 blocks)
			if (bb.minY < this.worldPosition.getY() + 0.7 || bb.minY > this.worldPosition.getY() + 2.2) {
				continue;
			}
			double ex = (bb.minX + bb.maxX) * 0.5;
			double ez = (bb.minZ + bb.maxZ) * 0.5;
			double dx = ex - cx;
			double dz = ez - cz;
			double d = dx * dx + dz * dz + Math.abs(bb.minY - (this.worldPosition.getY() + 1.0));
			if (d < bestDist) {
				bestDist = d;
				best = e;
			}
		}
		return best;
	}

	public static String sanitizeDescription(@Nullable String raw) {
		if (raw == null || raw.isEmpty()) return "";
		StringBuilder sb = new StringBuilder(Math.min(raw.length(), MAX_DESCRIPTION_LENGTH));
		int newlines = 0;
		for (int i = 0; i < raw.length() && sb.length() < MAX_DESCRIPTION_LENGTH; i++) {
			char ch = raw.charAt(i);
			if (ch == '\r') continue;
			if (ch == '\n') {
				if (newlines >= MAX_LINES - 1) {
					sb.append(' ');
				} else {
					sb.append('\n');
					newlines++;
				}
				continue;
			}
			if (ch < 0x20 || ch == 0x7F || ch == '\u00A7') continue;
			sb.append(ch);
		}
		return sb.toString().trim();
	}

	private void markDirtyAndSync() {
		this.setChanged();
		if (this.level != null && !this.level.isClientSide) {
			BlockState st = this.getBlockState();
			this.level.sendBlockUpdated(this.worldPosition, st, st, Block.UPDATE_CLIENTS);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (ownerUuid != null) {
			tag.putUUID("OwnerUuid", ownerUuid);
		}
		if (!description.isEmpty()) {
			tag.putString("Description", description);
		}
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		this.ownerUuid = tag.hasUUID("OwnerUuid") ? tag.getUUID("OwnerUuid") : null;
		this.description = sanitizeDescription(tag.getString("Description"));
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
}
