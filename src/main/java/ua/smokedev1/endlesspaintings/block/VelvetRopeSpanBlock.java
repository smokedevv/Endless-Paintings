package ua.smokedev1.endlesspaintings.block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.network.ModNetworking;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import java.util.List;

/**
 * Invisible physical barrier & interaction hitbox along ALL spans (straight, diagonal, sloped, or crossing)
 * between two connected Velvet Stanchions. Shapes dynamically hug the exact 3D catenary curve.
 * Ropes can be dyed with any dye and can ONLY be cut/broken with Shears.
 */
public final class VelvetRopeSpanBlock extends Block implements net.minecraft.world.level.block.LiquidBlockContainer {
	public enum SpanShape implements StringRepresentable {
		X("x"),
		Z("z"),
		DIAG_POS("diag_pos"),
		DIAG_NEG("diag_neg"),
		CROSS("cross");

		private final String id;

		SpanShape(String id) {
			this.id = id;
		}

		@Override
		public String getSerializedName() {
			return id;
		}
	}

	public static final EnumProperty<SpanShape> SHAPE = EnumProperty.create("shape", SpanShape.class);

	private static final VoxelShape FALLBACK_OUTLINE = Block.box(6.5, 7.0, 6.5, 9.5, 12.5, 9.5);
	/** A position flagged by playerWillDestroy for the onRemove that follows in the same game tick. */
	private record TickFlag(BlockPos pos, long gameTime) {
		boolean matches(Level level, BlockPos other) {
			return pos.equals(other) && gameTime == level.getGameTime();
		}
	}

	private static final ThreadLocal<TickFlag> ALREADY_CUT_POS = new ThreadLocal<>();
	private static final ThreadLocal<TickFlag> PRESERVE_ON_REMOVE_POS = new ThreadLocal<>();

	public VelvetRopeSpanBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(SHAPE, SpanShape.X));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(SHAPE);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return RopeCollisionHelper.getSpanShape(level, pos, false, FALLBACK_OUTLINE);
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return RopeCollisionHelper.getSpanShape(level, pos, true, Shapes.empty());
	}

	// Lighting must never compute the rope shape: light engines (Starlight on C2ME workers) ask for these
	// off the server thread, and the shape lookup reads neighbouring chunks. A thin rope blocks no light.

	@Override
	protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.empty();
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
		return 0;
	}

	// Flowing water/lava would otherwise replace the span cell, which onRemove treats as a cut rope

	@Override
	public boolean canPlaceLiquid(@Nullable Player player, BlockGetter level, BlockPos pos, BlockState state,
								  net.minecraft.world.level.material.Fluid fluid) {
		return false;
	}

	@Override
	public boolean placeLiquid(net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockState state,
							   net.minecraft.world.level.material.FluidState fluidState) {
		return false;
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		return player.getMainHandItem().is(Items.SHEARS) ? 1.0F : 0.0F;
	}

	@Override
	public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
		return new ItemStack(ModItems.VELVET_STANCHION);
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		boolean dye = stack.getItem() instanceof DyeItem;
		boolean shears = stack.is(Items.SHEARS);
		if (!dye && !shears) {
			return stack.getItem() instanceof BlockItem
					? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
					: ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (VelvetStanchionBlock.isRopeLocked(level, player)) {
			return ItemInteractionResult.FAIL;
		}
		Vec3 hitPos = hit.getLocation();
		BlockPos[] pair = findNearestConnectedPair(level, pos, hitPos);
		if (pair == null) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (!level.isClientSide) {
			if (!ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEditRope(player, level, pair[0], pair[1])) {
				ua.smokedev1.endlesspaintings.compat.ClaimProtection.notifyDenied(player);
				return ItemInteractionResult.FAIL;
			}
			if (dye) {
				int color = ((DyeItem) stack.getItem()).getDyeColor().getId();
				if (VelvetStanchionBlockEntity.dyePair(level, pair[0], pair[1], color)) {
					level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
					stack.consume(1, player);
				}
			} else {
				int rgb = VelvetStanchionBlockEntity.getPairRgb(level, pair[0], pair[1]);
				ModNetworking.broadcastRopeCut(level, pair[0], pair[1], hitPos, rgb);
				VelvetStanchionBlockEntity.disconnectPair(level, pair[0], pair[1]);
				VelvetStanchionBlock.playSnip(level, BlockPos.containing(hitPos));
				stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
				if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
					ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(sp, "grand_opening");
				}
			}
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (VelvetStanchionBlock.isRopeLocked(level, player)) {
			return InteractionResult.FAIL;
		}
		if (!level.isClientSide) {
			RopeCollisionHelper.PairScan scan = RopeCollisionHelper.scanEnclosingPairs(level, pos);
			if (scan.isOrphan()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			} else {
				player.displayClientMessage(Component.translatable("message.endless_paintings.rope_shears_only"), true);
			}
		}
		return InteractionResult.PASS;
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide) {
			ItemStack held = player.getMainHandItem();
			if (held.is(Items.SHEARS)) {
				Vec3 aimPoint = estimateLookPointInCell(player, pos);
				BlockPos[] pair = findNearestConnectedPair(level, pos, aimPoint);
				if (pair != null && !ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEditRope(player, level, pair[0], pair[1])) {
					// Keep the rope: the cell is put back after the break, like a bare-hand punch
					PRESERVE_ON_REMOVE_POS.set(new TickFlag(pos.immutable(), level.getGameTime()));
					ua.smokedev1.endlesspaintings.compat.ClaimProtection.notifyDenied(player);
				} else if (pair != null) {
					int rgb = VelvetStanchionBlockEntity.getPairRgb(level, pair[0], pair[1]);
					RopeCollisionHelper.RopeProjection proj = RopeCollisionHelper.projectPointOntoRope(pair[0], pair[1], aimPoint);
					ModNetworking.broadcastRopeCut(level, pair[0], pair[1], proj.point(), rgb);
					ALREADY_CUT_POS.set(new TickFlag(pos.immutable(), level.getGameTime()));
					VelvetStanchionBlockEntity.disconnectPair(level, pair[0], pair[1]);
					VelvetStanchionBlock.playSnip(level, BlockPos.containing(proj.point()));
					if (!player.isCreative()) {
						held.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
					}
					if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
						ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(sp, "grand_opening");
					}
				}
			} else {
				// Prevent Creative-mode bare-hand punch from removing velvet ropes
				PRESERVE_ON_REMOVE_POS.set(new TickFlag(pos.immutable(), level.getGameTime()));
				player.displayClientMessage(Component.translatable("message.endless_paintings.rope_shears_only"), true);
			}
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
		super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
		// Remove only if every chunk in range was read: a post in a chunk that is still loading is not "missing"
		// A cached shape means a complete scan found a rope here since the last connection change: skip the scan
		if (!level.isClientSide && !RopeCollisionHelper.hasCachedRope(level, pos)
				&& RopeCollisionHelper.scanEnclosingPairs(level, pos).isOrphan()) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
		if (!state.is(newState.getBlock()) && !level.isClientSide) {
			// A flag left over from a removal that never happened (e.g. cancelled by another mod) expires with its tick
			TickFlag already = ALREADY_CUT_POS.get();
			TickFlag preserve = PRESERVE_ON_REMOVE_POS.get();
			if (already != null && !already.matches(level, pos) && already.gameTime() != level.getGameTime()) ALREADY_CUT_POS.remove();
			if (preserve != null && !preserve.matches(level, pos) && preserve.gameTime() != level.getGameTime()) PRESERVE_ON_REMOVE_POS.remove();
			if (already != null && already.matches(level, pos)) {
				ALREADY_CUT_POS.remove();
			} else {
				if (preserve != null && preserve.matches(level, pos)) {
					PRESERVE_ON_REMOVE_POS.remove();
					var server = level.getServer();
					if (server != null) {
						BlockPos restorePos = pos.immutable();
						server.execute(() -> {
							if (level.isLoaded(restorePos) && level.getBlockState(restorePos).isAir()
									&& findEnclosingConnectedPair(level, restorePos) != null) {
								level.setBlock(restorePos, state, Block.UPDATE_ALL);
							}
						});
					}
				} else {
					BlockPos[] pair = findEnclosingConnectedPair(level, pos);
					if (pair != null) {
						VelvetStanchionBlockEntity.disconnectPair(level, pair[0], pair[1]);
						level.playSound(null, pos, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 0.85F, 0.9F);
					}
				}
			}
		}
		super.onRemove(state, level, pos, newState, movedByPiston);
	}

	/** Estimates the world point inside {@code cellPos} where the player's eye ray intersects the cell plane. */
	private static Vec3 estimateLookPointInCell(Player player, BlockPos cellPos) {
		Vec3 eye = player.getEyePosition();
		Vec3 dir = player.getLookAngle();
		Vec3 center = Vec3.atCenterOf(cellPos);
		double dist = Math.max(0.25, eye.distanceTo(center));
		Vec3 projected = eye.add(dir.scale(dist));
		return new Vec3(
				Math.max(cellPos.getX(), Math.min(cellPos.getX() + 1.0, projected.x)),
				Math.max(cellPos.getY(), Math.min(cellPos.getY() + 1.0, projected.y)),
				Math.max(cellPos.getZ(), Math.min(cellPos.getZ() + 1.0, projected.z))
		);
	}

	/**
	 * Finds any connected pair of Velvet Stanchions within 5 blocks whose traced rope span passes through {@code spanPos}.
	 */
	public static @Nullable BlockPos[] findEnclosingConnectedPair(Level level, BlockPos spanPos) {
		List<BlockPos[]> pairs = RopeCollisionHelper.findAllEnclosingPairs(level, spanPos);
		return pairs.isEmpty() ? null : pairs.get(0);
	}

	/**
	 * Finds the connected pair passing through {@code spanPos} whose catenary curve is closest to {@code worldPoint}.
	 */
	public static @Nullable BlockPos[] findNearestConnectedPair(Level level, BlockPos spanPos, Vec3 worldPoint) {
		List<BlockPos[]> pairs = RopeCollisionHelper.findAllEnclosingPairs(level, spanPos);
		if (pairs.isEmpty()) return null;
		if (pairs.size() == 1) return pairs.get(0);

		BlockPos[] best = pairs.get(0);
		double bestDistSq = Double.MAX_VALUE;
		for (BlockPos[] pair : pairs) {
			double dSq = RopeCollisionHelper.projectPointOntoRope(pair[0], pair[1], worldPoint).distSq();
			if (dSq < bestDistSq) {
				bestDistSq = dSq;
				best = pair;
			}
		}
		return best;
	}
}
