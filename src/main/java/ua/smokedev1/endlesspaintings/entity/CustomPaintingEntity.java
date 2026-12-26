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
	public static final float FRAME_PROTRUSION = 0.028F;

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
	private static final EntityDataAccessor<String> DATA_FRAME_STYLE =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Long> DATA_CREATED_AT =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.LONG);
	private static final EntityDataAccessor<Boolean> DATA_IS_COPY =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> DATA_PIXEL_WIDTH =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_PIXEL_HEIGHT =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_PAINTED_PIXELS =
			SynchedEntityData.defineId(CustomPaintingEntity.class, EntityDataSerializers.INT);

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
		builder.define(DATA_FRAME_STYLE, FrameStyle.DEFAULT.getSerializedName());
		builder.define(DATA_CREATED_AT, 0L);
		builder.define(DATA_IS_COPY, false);
		builder.define(DATA_PIXEL_WIDTH, 0);
		builder.define(DATA_PIXEL_HEIGHT, 0);
		builder.define(DATA_PAINTED_PIXELS, PaintingData.UNKNOWN_PAINTED_PIXELS);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (DATA_WIDTH.equals(key) || DATA_HEIGHT.equals(key) || DATA_FRAME_STYLE.equals(key)) {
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
		this.entityData.set(DATA_FRAME_STYLE, data.frameStyle().getSerializedName());
		this.entityData.set(DATA_CREATED_AT, data.createdAtEpochSec());
		this.entityData.set(DATA_IS_COPY, data.copy());
		this.entityData.set(DATA_PIXEL_WIDTH, data.pixelWidth());
		this.entityData.set(DATA_PIXEL_HEIGHT, data.pixelHeight());
		this.entityData.set(DATA_PAINTED_PIXELS, data.paintedPixels());
		this.recalculateBoundingBox();
	}

	public FrameStyle getFrameStyle() {
		return FrameStyle.byNameSafe(this.entityData.get(DATA_FRAME_STYLE));
	}

	public void setFrameStyle(FrameStyle style) {
		FrameStyle safe = style != null ? style : FrameStyle.DEFAULT;
		this.entityData.set(DATA_FRAME_STYLE, safe.getSerializedName());
		this.recalculateBoundingBox();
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
				getFrameStyle(),
				this.entityData.get(DATA_CREATED_AT),
				this.entityData.get(DATA_IS_COPY),
				this.entityData.get(DATA_PIXEL_WIDTH),
				this.entityData.get(DATA_PIXEL_HEIGHT),
				this.entityData.get(DATA_PAINTED_PIXELS)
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
		if (pos == null) {
			pos = this.blockPosition();
		}
		int width = getWidthBlocks();
		int height = getHeightBlocks();

		Vec3 center = Vec3.atCenterOf(pos).relative(direction, -0.46875);
		double horizontalOffset = offsetForPaintingSize(width);
		double verticalOffset = offsetForPaintingSize(height);
		Direction counterClockwise = direction.getCounterClockWise();
		Vec3 boxCenter = center.relative(counterClockwise, horizontalOffset).relative(Direction.UP, verticalOffset);

		Direction.Axis axis = direction.getAxis();
		boolean hasFrame = !getFrameStyle().isFrameless();
		double totalDepth = hasFrame ? (DEPTH + FRAME_PROTRUSION) : DEPTH;
		// Shift box center slightly outward when framed so the wall-side back stays flush while the front covers Layer B + Layer C ornament
		Vec3 adjustedCenter = hasFrame ? boxCenter.relative(direction, FRAME_PROTRUSION * 0.5) : boxCenter;
		double xSize = axis == Direction.Axis.X ? totalDepth : (double) width;
		double ySize = height;
		double zSize = axis == Direction.Axis.Z ? totalDepth : (double) width;
		return AABB.ofSize(adjustedCenter, xSize, ySize, zSize);
	}

	private static double offsetForPaintingSize(int blocks) {
		return blocks % 2 == 0 ? 0.5 : 0.0;
	}

	private BlockPos computeLampPos() {
		AABB bb = this.getBoundingBox();
		double cx = (bb.minX + bb.maxX) * 0.5;
		double cy = bb.maxY + 0.05;
		double cz = (bb.minZ + bb.maxZ) * 0.5;
		int bx = (int) Math.floor(cx);
		int by = (int) Math.floor(cy);
		int bz = (int) Math.floor(cz);
		if (getWidthBlocks() % 2 == 0) {
			if (this.direction == Direction.SOUTH) bx -= 1;
			else if (this.direction == Direction.WEST) bz -= 1;
		}
		return new BlockPos(bx, by, bz);
	}

	private BlockPos computePlaquePos() {
		AABB bb = this.getBoundingBox();
		double cx = (bb.minX + bb.maxX) * 0.5;
		double cy = bb.minY - 0.05;
		double cz = (bb.minZ + bb.maxZ) * 0.5;
		int bx = (int) Math.floor(cx);
		int by = (int) Math.floor(cy);
		int bz = (int) Math.floor(cz);
		if (getWidthBlocks() % 2 == 0) {
			if (this.direction == Direction.SOUTH) bx -= 1;
			else if (this.direction == Direction.WEST) bz -= 1;
		}
		return new BlockPos(bx, by, bz);
	}

	@Override
	public void dropItem(@Nullable Entity brokenEntity) {
		boolean creativeBreaker = brokenEntity instanceof Player player && player.hasInfiniteMaterials();
		// Auto-break any mounted Gallery Lamp directly above or Gallery Plaque directly below this painting
		if (!this.level().isClientSide) {
			boolean dropBlocks = !creativeBreaker && this.level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS);
			// A player may only take the lamp or plaque down with the painting where they may build (it can sit in another chunk)
			Player breaker = brokenEntity instanceof Player p ? p : null;
			BlockPos lampPos = computeLampPos();
			if (this.level().isInWorldBounds(lampPos)) {
				var st = this.level().getBlockState(lampPos);
				if (st.is(ua.smokedev1.endlesspaintings.registry.ModBlocks.GALLERY_LAMP)
						&& st.getValue(ua.smokedev1.endlesspaintings.block.GalleryLampBlock.FACING) == this.direction
						&& ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEdit(breaker, this.level(), lampPos)) {
					this.level().destroyBlock(lampPos, dropBlocks);
				}
			}
			BlockPos plaquePos = computePlaquePos();
			if (this.level().isInWorldBounds(plaquePos)) {
				var st = this.level().getBlockState(plaquePos);
				if (st.is(ua.smokedev1.endlesspaintings.registry.ModBlocks.GALLERY_PLAQUE)
						&& st.getValue(ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlock.FACING) == this.direction
						&& ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEdit(breaker, this.level(), plaquePos)) {
					this.level().destroyBlock(plaquePos, dropBlocks);
				}
			}
		}
		if (!this.level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) {
			return;
		}
		this.playSound(SoundEvents.PAINTING_BREAK, 1.0F, 1.0F);
		if (creativeBreaker) {
			return;
		}
		// Survival drop: Shift-breaking keeps the frame attached to the painting; normal break drops painting + frame separately!
		boolean sneakingBreaker = brokenEntity instanceof Player player && player.isShiftKeyDown();
		FrameStyle appliedFrame = getFrameStyle();
		if (sneakingBreaker) {
			this.spawnAtLocation(createItemStack());
		} else {
			this.spawnAtLocation(createItemStackWithFrame(FrameStyle.FRAMELESS));
			net.minecraft.world.item.Item frameItem = frameItemFor(appliedFrame);
			if (frameItem != null) {
				this.spawnAtLocation(new ItemStack(frameItem));
			}
		}
	}

	@Override
	public void playPlacementSound() {
		this.playSound(SoundEvents.PAINTING_PLACE, 1.0F, 1.0F);
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		// Right-clicking any hung painting with an Artist's Palette copies all colors used in that painting!
		if (stack.is(ModItems.ARTIST_PALETTE)) {
			if (stack.getCount() != 1) {
				return InteractionResult.PASS;
			}
			if (!this.level().isClientSide && ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.allowCopy(player.getUUID())) {
				PaintingData data = getPaintingData();
				String customTitle = this.hasCustomName() ? this.getCustomName().getString() : "";
				if (ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.copyPaletteFromPainting(stack, data, customTitle)) {
					var copied = ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.getData(stack);
					this.playSound(SoundEvents.DYE_USE, 0.9F, 1.1F);
					player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
							"message.endless_paintings.palette_copied",
							ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.displayPaletteName(copied),
							copied.colors().size())
							.withStyle(net.minecraft.ChatFormatting.GOLD), true);
				}
			}
			return InteractionResult.sidedSuccess(this.level().isClientSide);
		}
		// Right-clicking a painting with a Gallery Lamp mounts the lamp dead-center directly above the painting
		if (stack.is(ModItems.GALLERY_LAMP)) {
			BlockPos lampPos = computeLampPos();
			if (!player.mayBuild() || !this.level().mayInteract(player, lampPos)
					|| !ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEdit(player, this.level(), lampPos)) {
				return InteractionResult.FAIL;
			}
			if (this.level().isInWorldBounds(lampPos) && this.level().getBlockState(lampPos).canBeReplaced()) {
				if (!this.level().isClientSide) {
					boolean evenWidth = getWidthBlocks() % 2 == 0;
					net.minecraft.world.level.block.state.BlockState lampState =
							ua.smokedev1.endlesspaintings.registry.ModBlocks.GALLERY_LAMP.defaultBlockState()
									.setValue(ua.smokedev1.endlesspaintings.block.GalleryLampBlock.FACING, this.direction)
									.setValue(ua.smokedev1.endlesspaintings.block.GalleryLampBlock.LIT, true)
									.setValue(ua.smokedev1.endlesspaintings.block.GalleryLampBlock.CENTER_OFFSET, evenWidth);
					this.level().setBlock(lampPos, lampState, net.minecraft.world.level.block.Block.UPDATE_ALL);
					this.level().playSound(null, lampPos, SoundEvents.LANTERN_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 0.9F, 1.1F);
					if (!player.hasInfiniteMaterials()) {
						stack.shrink(1);
					}
				}
				return InteractionResult.sidedSuccess(this.level().isClientSide);
			}
			return InteractionResult.PASS;
		}
		// Right-clicking a painting with a Gallery Plaque mounts the nameplate dead-center directly below the painting
		if (stack.is(ModItems.GALLERY_PLAQUE)) {
			BlockPos plaquePos = computePlaquePos();
			boolean evenWidth = getWidthBlocks() % 2 == 0;
			BlockPos extPos = evenWidth ? ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlock.extensionPos(plaquePos, this.direction) : null;
			if (!player.mayBuild() || !this.level().mayInteract(player, plaquePos)
					|| (extPos != null && !this.level().mayInteract(player, extPos))
					|| !ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEdit(player, this.level(),
							extPos != null ? java.util.List.of(plaquePos, extPos) : java.util.List.of(plaquePos))) {
				return InteractionResult.FAIL;
			}
			boolean mainFree = this.level().isInWorldBounds(plaquePos) && this.level().getBlockState(plaquePos).canBeReplaced();
			boolean extFree = extPos == null || (this.level().isInWorldBounds(extPos) && this.level().getBlockState(extPos).canBeReplaced());
			if (mainFree && extFree) {
				if (!this.level().isClientSide) {
					net.minecraft.world.level.block.state.BlockState plaqueState =
							ua.smokedev1.endlesspaintings.registry.ModBlocks.GALLERY_PLAQUE.defaultBlockState()
									.setValue(ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlock.FACING, this.direction)
									.setValue(ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlock.PART,
											evenWidth ? ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlock.Part.MAIN
													: ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlock.Part.SINGLE);
					this.level().setBlock(plaquePos, plaqueState, net.minecraft.world.level.block.Block.UPDATE_ALL);
					if (extPos != null) {
						net.minecraft.world.level.block.state.BlockState extState =
								ua.smokedev1.endlesspaintings.registry.ModBlocks.GALLERY_PLAQUE.defaultBlockState()
										.setValue(ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlock.FACING, this.direction)
										.setValue(ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlock.PART,
												ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlock.Part.EXTENSION);
						this.level().setBlock(extPos, extState, net.minecraft.world.level.block.Block.UPDATE_ALL);
					}
					if (this.level().getBlockEntity(plaquePos) instanceof ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlockEntity plaqueBe) {
						plaqueBe.setOwner(player.getUUID());
					}
					this.level().playSound(null, plaquePos, SoundEvents.WOOD_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 0.9F, 1.05F);
					if (!player.hasInfiniteMaterials()) {
						stack.shrink(1);
					}
				}
				return InteractionResult.sidedSuccess(this.level().isClientSide);
			}
			return InteractionResult.PASS;
		}
		// Shears strip any installed frame back to FRAMELESS, returning the frame item and damaging shears by 1 durability
		if (stack.is(net.minecraft.world.item.Items.SHEARS)) {
			if (!player.mayBuild() || !this.level().mayInteract(player, this.blockPosition())) {
				return InteractionResult.FAIL;
			}
			FrameStyle prev = getFrameStyle();
			if (prev == FrameStyle.FRAMELESS) {
				return InteractionResult.PASS;
			}
			if (!this.level().isClientSide) {
				if (!EndlessPaintingsMod.getServerConfig().isFrameStyleAllowed(FrameStyle.FRAMELESS)) {
					return InteractionResult.FAIL;
				}
				setFrameStyle(FrameStyle.FRAMELESS);
				this.playSound(SoundEvents.SHEEP_SHEAR, 0.85F, 1.0F);
				if (!player.hasInfiniteMaterials()) {
					net.minecraft.world.item.Item prevItem = frameItemFor(prev);
					if (prevItem != null) {
						ItemStack returned = new ItemStack(prevItem);
						if (!player.getInventory().add(returned)) {
							this.spawnAtLocation(returned);
						}
					}
					stack.hurtAndBreak(1, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
				}
			}
			return InteractionResult.sidedSuccess(this.level().isClientSide);
		}
		// Right-click with any PaintingFrameItem installs it (or hot-swaps an existing frame, returning the previous one!)
		if (stack.getItem() instanceof PaintingFrameItem frameItem) {
			if (!player.mayBuild() || !this.level().mayInteract(player, this.blockPosition())) {
				return InteractionResult.FAIL;
			}
			FrameStyle next = frameItem.getStyle();
			FrameStyle prev = getFrameStyle();
			if (prev == next) {
				return InteractionResult.PASS;
			}
			if (!this.level().isClientSide) {
				if (!EndlessPaintingsMod.getServerConfig().isFrameStyleAllowed(next)) {
					return InteractionResult.FAIL;
				}
				setFrameStyle(next);
				if (next == FrameStyle.AMETHYST || next == FrameStyle.END_CRYSTAL) {
					this.playSound(SoundEvents.AMETHYST_BLOCK_PLACE, 0.9F, 1.1F);
				} else if (next == FrameStyle.SOUL_FIRE) {
					this.playSound(SoundEvents.SOUL_ESCAPE.value(), 0.9F, 1.0F);
				} else if (next == FrameStyle.CRIMSON) {
					this.playSound(SoundEvents.NETHER_WOOD_PLACE, 0.9F, 1.0F);
				} else if (next == FrameStyle.END_CHORUS) {
					this.playSound(SoundEvents.CHORUS_FLOWER_GROW, 0.85F, 1.1F);
				} else if (next == FrameStyle.PRISMARINE) {
					this.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.9F, 1.0F);
				} else if (next == FrameStyle.SCULK) {
					this.playSound(SoundEvents.SCULK_BLOCK_PLACE, 0.9F, 1.0F);
				} else if (next == FrameStyle.FESTIVE_GARLAND) {
					this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.95F, 1.2F);
				} else if (next == FrameStyle.FROST_ICE) {
					this.playSound(SoundEvents.GLASS_PLACE, 0.9F, 1.15F);
				} else if (next.isMetallic()) {
					this.playSound(SoundEvents.ARMOR_EQUIP_GOLD.value(), 0.85F, 1.0F);
				} else {
					this.playSound(SoundEvents.ITEM_FRAME_ADD_ITEM, 0.85F, 1.0F);
				}
				if (next == FrameStyle.GOLD && player instanceof ServerPlayer sp) {
					ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(sp, "gold_frame");
				}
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
		ItemStack stack = new ItemStack(ModItems.CUSTOM_PAINTING, 1);
		stack.set(ModDataComponents.PAINTING_DATA, getPaintingData().withFrame(style));
		return stack;
	}

	public static @Nullable net.minecraft.world.item.Item frameItemFor(FrameStyle style) {
		if (style == null) return null;
		return switch (style) {
			case FRAMELESS -> null;
			case OAK -> ModItems.OAK_FRAME;
			case SPRUCE -> ModItems.SPRUCE_FRAME;
			case BIRCH -> ModItems.BIRCH_FRAME;
			case JUNGLE -> ModItems.JUNGLE_FRAME;
			case ACACIA -> ModItems.ACACIA_FRAME;
			case DARK_OAK -> ModItems.DARK_OAK_FRAME;
			case MANGROVE -> ModItems.MANGROVE_FRAME;
			case CHERRY -> ModItems.CHERRY_FRAME;
			case BAMBOO -> ModItems.BAMBOO_FRAME;
			case WARPED -> ModItems.WARPED_FRAME;
			case GOLD -> ModItems.GOLD_FRAME;
			case COPPER -> ModItems.COPPER_FRAME;
			case IRON -> ModItems.IRON_FRAME;
			case AMETHYST -> ModItems.AMETHYST_FRAME;
			case IVORY -> ModItems.IVORY_FRAME;
			case NETHERITE -> ModItems.NETHERITE_FRAME;
			case CRIMSON -> ModItems.CRIMSON_FRAME;
			case SOUL_FIRE -> ModItems.SOUL_FIRE_FRAME;
			case END_CHORUS -> ModItems.END_CHORUS_FRAME;
			case END_CRYSTAL -> ModItems.END_CRYSTAL_FRAME;
			case PRISMARINE -> ModItems.PRISMARINE_FRAME;
			case SCULK -> ModItems.SCULK_FRAME;
			case FESTIVE_GARLAND -> ModItems.FESTIVE_GARLAND_FRAME;
			case FROST_ICE -> ModItems.FROST_ICE_FRAME;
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
		tag.putLong("CreatedAt", data.createdAtEpochSec());
		tag.putBoolean("IsCopy", data.copy());
		if (data.pixelWidth() > 0) {
			tag.putInt("PixelWidth", data.pixelWidth());
		}
		if (data.pixelHeight() > 0) {
			tag.putInt("PixelHeight", data.pixelHeight());
		}
		if (data.paintedPixels() >= 0) {
			tag.putInt("PaintedPixels", data.paintedPixels());
		}
		tag.putBoolean("Glowing", false);
	}

	/**
	 * Strict T-18 NBT validation: corrupted NBT NEVER crashes chunk loading.
	 * Invalid fields are sanitized to safe fallbacks with a concise WARN log.
	 */
	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		if (this.pos == null) {
			this.pos = this.blockPosition();
		}
		this.setGlowingTag(false);
		PaintingNbtSanitizer.ValidatedNbt parsed = PaintingNbtSanitizer.validateAndSanitize(tag);
		if (parsed.hadCorruption()) {
			EndlessPaintingsMod.LOGGER.warn("Sanitized corrupted CustomPaintingEntity NBT at {}: {}", this.pos, parsed.warnings());
		}
		applyPaintingData(parsed.data());
		this.setDirection(parsed.facing());
	}
}
