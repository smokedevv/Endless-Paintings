package ua.smokedev1.endlesspaintings.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.item.PaintingFrameItem;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModEntities;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import java.util.Optional;
import java.util.UUID;

public final class CustomPaintingEntity extends HangingEntity {
	public static final float DEPTH = 0.0625F;

	private static final EntityDataAccessor<String> DATA_HASH =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Integer> DATA_WIDTH =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_HEIGHT =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Byte> DATA_FIT_MODE =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<String> DATA_TITLE =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Optional<UUID>> DATA_AUTHOR_UUID =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.OPTIONAL_UUID);
	private static final EntityDataAccessor<String> DATA_AUTHOR_NAME =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Float> DATA_CROP_U0 =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> DATA_CROP_V0 =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> DATA_CROP_U1 =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> DATA_CROP_V1 =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Byte> DATA_FRAME_STYLE =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.BYTE);

	public CustomPaintingEntity(EntityType<? extends CustomPaintingEntity> entityType, Level level) {
		super(entityType, level);
	}

	private CustomPaintingEntity(Level level, BlockPos pos, Direction direction, PaintingData data) {
		super(ModEntities.CUSTOM_PAINTING, level, pos);
		applyPaintingData(data);
		this.setDirection(direction.getAxis().isHorizontal() ? direction : Direction.NORTH);
	}

	public static CustomPaintingEntity create(Level level, BlockPos pos, Direction direction, PaintingData data) {
		return new CustomPaintingEntity(level, pos, direction, data);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(DATA_HASH, "");
		builder.define(DATA_WIDTH, 1);
		builder.define(DATA_HEIGHT, 1);
		builder.define(DATA_FIT_MODE, (byte) FitMode.CONTAIN.ordinal());
		builder.define(DATA_TITLE, "");
		builder.define(DATA_AUTHOR_UUID, Optional.empty());
		builder.define(DATA_AUTHOR_NAME, "");
		builder.define(DATA_CROP_U0, 0.0F);
		builder.define(DATA_CROP_V0, 0.0F);
		builder.define(DATA_CROP_U1, 1.0F);
		builder.define(DATA_CROP_V1, 1.0F);
		builder.define(DATA_FRAME_STYLE, (byte) FrameStyle.OAK.ordinal());
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (DATA_WIDTH.equals(key) || DATA_HEIGHT.equals(key)) {
			this.recalculateBoundingBox();
		}
	}

	public void applyPaintingData(PaintingData raw) {
		PaintingData data = raw != null ? raw : PaintingData.empty();
		this.entityData.set(DATA_HASH, data.hash());
		this.entityData.set(DATA_WIDTH, data.widthBlocks());
		this.entityData.set(DATA_HEIGHT, data.heightBlocks());
		this.entityData.set(DATA_FIT_MODE, (byte) data.fitMode().ordinal());
		this.entityData.set(DATA_TITLE, data.title());
		this.entityData.set(DATA_AUTHOR_UUID, Optional.of(data.authorUuid()));
		this.entityData.set(DATA_AUTHOR_NAME, data.authorName());
		this.entityData.set(DATA_CROP_U0, data.cropU0());
		this.entityData.set(DATA_CROP_V0, data.cropV0());
		this.entityData.set(DATA_CROP_U1, data.cropU1());
		this.entityData.set(DATA_CROP_V1, data.cropV1());
		this.entityData.set(DATA_FRAME_STYLE, (byte) data.frameStyle().ordinal());
		this.recalculateBoundingBox();
	}

	public FrameStyle getFrameStyle() {
		return FrameStyle.byOrdinalSafe(this.entityData.get(DATA_FRAME_STYLE));
	}

	public void setFrameStyle(FrameStyle style) {
		this.entityData.set(DATA_FRAME_STYLE, (byte) (style != null ? style.ordinal() : FrameStyle.OAK.ordinal()));
	}

	public PaintingData getPaintingData() {
		return PaintingData.sanitized(
				this.entityData.get(DATA_HASH),
				this.entityData.get(DATA_WIDTH),
				this.entityData.get(DATA_HEIGHT),
				FitMode.byOrdinalSafe(this.entityData.get(DATA_FIT_MODE)),
				this.entityData.get(DATA_TITLE),
				this.entityData.get(DATA_AUTHOR_UUID).orElse(PaintingData.UNKNOWN_AUTHOR),
				this.entityData.get(DATA_AUTHOR_NAME),
				this.entityData.get(DATA_CROP_U0),
				this.entityData.get(DATA_CROP_V0),
				this.entityData.get(DATA_CROP_U1),
				this.entityData.get(DATA_CROP_V1),
				getFrameStyle()
		);
	}

	public String getPaintingHash() {
		return this.entityData.get(DATA_HASH);
	}

	public int getWidthBlocks() {
		return Math.max(1, Math.min(4, this.entityData.get(DATA_WIDTH)));
	}

	public int getHeightBlocks() {
		return Math.max(1, Math.min(4, this.entityData.get(DATA_HEIGHT)));
	}

	public FitMode getFitMode() {
		return FitMode.byOrdinalSafe(this.entityData.get(DATA_FIT_MODE));
	}

	@Override
	protected AABB calculateBoundingBox(BlockPos pos, Direction direction) {
		int width = getWidthBlocks();
		int height = getHeightBlocks();

		Vec3 center = Vec3.atCenterOf(pos).relative(direction, -0.46875);
		double horizontalOffset = offsetForPaintingSize(width);
		double verticalOffset = offsetForPaintingSize(height);
		Direction counterClockwise = direction.getCounterClockWise();
		Vec3 boxCenter = center.relative(counterClockwise, horizontalOffset).relative(Direction.UP, verticalOffset);

		Direction.Axis axis = direction.getAxis();
		double xSize = axis == Direction.Axis.X ? DEPTH : (double) width;
		double ySize = height;
		double zSize = axis == Direction.Axis.Z ? DEPTH : (double) width;
		return AABB.ofSize(boxCenter, xSize, ySize, zSize);
	}

	private static double offsetForPaintingSize(int blocks) {
		return blocks % 2 == 0 ? 0.5 : 0.0;
	}

	@Override
	public void dropItem(@Nullable Entity brokenEntity) {
		if (!this.level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) {
			return;
		}
		this.playSound(SoundEvents.PAINTING_BREAK, 1.0F, 1.0F);
		if (brokenEntity instanceof Player player && player.hasInfiniteMaterials()) {
			return;
		}
		FrameStyle appliedFrame = getFrameStyle();
		ItemStack paintingStack = createItemStackWithFrame(FrameStyle.OAK);
		this.spawnAtLocation(paintingStack);
		net.minecraft.world.item.Item frameItem = frameItemFor(appliedFrame);
		if (frameItem != null) {
			this.spawnAtLocation(new ItemStack(frameItem));
		}
	}

	@Override
	public void playPlacementSound() {
		this.playSound(SoundEvents.PAINTING_PLACE, 1.0F, 1.0F);
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (stack.getItem() instanceof PaintingFrameItem frameItem) {
			FrameStyle next = frameItem.getStyle();
			FrameStyle prev = getFrameStyle();
			if (prev == next) {
				return InteractionResult.PASS;
			}
			if (!this.level().isClientSide) {
				setFrameStyle(next);
				this.playSound(next.isMetallic() ? SoundEvents.ARMOR_EQUIP_GOLD.value() : SoundEvents.ITEM_FRAME_ADD_ITEM, 0.85F, 1.0F);
				if (!player.hasInfiniteMaterials()) {
					stack.shrink(1);
					net.minecraft.world.item.Item prevItem = frameItemFor(prev);
					if (prevItem != null) {
						ItemStack returned = new ItemStack(prevItem);
						if (!player.getInventory().add(returned)) {
							this.spawnAtLocation(returned);
						}
					}
				}
			}
			return InteractionResult.sidedSuccess(this.level().isClientSide);
		}
		return super.interact(player, hand);
	}

	@Override
	public ItemStack getPickResult() {
		return createItemStack();
	}

	private ItemStack createItemStack() {
		ItemStack stack = new ItemStack(ModItems.CUSTOM_PAINTING, 1);
		stack.set(ModDataComponents.PAINTING_DATA, getPaintingData());
		return stack;
	}

	private ItemStack createItemStackWithFrame(FrameStyle style) {
		PaintingData cur = getPaintingData();
		PaintingData copy = PaintingData.sanitized(
				cur.hash(), cur.widthBlocks(), cur.heightBlocks(), cur.fitMode(),
				cur.title(), cur.authorUuid(), cur.authorName(),
				cur.cropU0(), cur.cropV0(), cur.cropU1(), cur.cropV1(), style
		);
		ItemStack stack = new ItemStack(ModItems.CUSTOM_PAINTING, 1);
		stack.set(ModDataComponents.PAINTING_DATA, copy);
		return stack;
	}

	private static @Nullable net.minecraft.world.item.Item frameItemFor(FrameStyle style) {
		if (style == null) return null;
		return switch (style) {
			case OAK -> null; // Built-in default wooden frame
			case DARK_OAK -> ModItems.DARK_OAK_FRAME;
			case IRON -> ModItems.IRON_FRAME;
			case GOLD -> ModItems.GOLD_FRAME;
			case COPPER -> ModItems.COPPER_FRAME;
			case NETHERITE -> ModItems.NETHERITE_FRAME;
		};
	}

	@Override
	public void moveTo(double x, double y, double z, float yRot, float xRot) {
		this.setPos(x, y, z);
	}

	@Override
	public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
		this.setPos(x, y, z);
	}

	@Override
	public Vec3 trackingPosition() {
		return Vec3.atLowerCornerOf(this.pos);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity entity) {
		return new ClientboundAddEntityPacket(this, this.direction.get3DDataValue(), this.getPos());
	}

	@Override
	public void recreateFromPacket(ClientboundAddEntityPacket packet) {
		super.recreateFromPacket(packet);
		Direction dir = Direction.from3DDataValue(packet.getData());
		this.setDirection(dir.getAxis().isHorizontal() ? dir : Direction.NORTH);
	}

	@Override
	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		PaintingData data = getPaintingData();
		tag.putByte("facing", (byte) this.direction.get2DDataValue());
		tag.putString("PaintingHash", data.hash());
		tag.putByte("PaintingWidth", (byte) data.widthBlocks());
		tag.putByte("PaintingHeight", (byte) data.heightBlocks());
		tag.putByte("FitMode", (byte) data.fitMode().ordinal());
		tag.putString("Title", data.title());
		tag.putUUID("AuthorUuid", data.authorUuid());
		tag.putString("AuthorName", data.authorName());
		tag.putFloat("CropU0", data.cropU0());
		tag.putFloat("CropV0", data.cropV0());
		tag.putFloat("CropU1", data.cropU1());
		tag.putFloat("CropV1", data.cropV1());
		tag.putString("FrameStyle", data.frameStyle().getSerializedName());
	}

	/**
	 * Strict T-18 NBT validation: corrupted NBT NEVER crashes chunk loading.
	 * Invalid fields are sanitized to safe fallbacks with a concise WARN log.
	 */
	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		PaintingNbtSanitizer.ValidatedNbt parsed = PaintingNbtSanitizer.validateAndSanitize(tag);
		if (parsed.hadCorruption()) {
			EndlessPaintingsMod.LOGGER.warn("Sanitized corrupted CustomPaintingEntity NBT at {}: {}", this.pos, parsed.warnings());
		}
		applyPaintingData(parsed.data());
		this.setDirection(parsed.facing());
	}
}
