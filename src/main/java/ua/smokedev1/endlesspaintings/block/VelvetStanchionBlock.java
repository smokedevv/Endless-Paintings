package ua.smokedev1.endlesspaintings.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.registry.ModBlockEntities;

/**
 * Brass museum stanchion post with player-pulled crimson velvet ropes:
 * - Place stanchions freely (with 1–4 empty blocks between posts, straight, diagonal, or along stairs).
 * - Right-click a stanchion to grab its velvet rope (visibly stretching from the post to your hand!),
 *   then right-click a second stanchion (up to 5 blocks away) to hook or unhook the rope between them.
 * - Right-click a stretched rope (or Shift + Right-click a post) to unhook and open a walkway.
 */
public final class VelvetStanchionBlock extends Block implements EntityBlock, SimpleWaterloggedBlock {
	public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

	public static final VoxelShape POST_SHAPE = Shapes.or(
			Block.box(5.0, 0.0, 5.0, 11.0, 2.0, 11.0),
			Block.box(7.0, 2.0, 7.0, 9.0, 14.0, 9.0),
			Block.box(6.5, 13.5, 6.5, 9.5, 16.0, 9.5)
	);
	private static final VoxelShape POST_COLLISION = Block.box(6.0, 0.0, 6.0, 10.0, 24.0, 10.0);

	public VelvetStanchionBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(WATERLOGGED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(WATERLOGGED);
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new VelvetStanchionBlockEntity(pos, state);
	}

	@Override
	public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide || type != ModBlockEntities.VELVET_STANCHION) {
			return null;
		}
		return (lvl, p, st, be) -> VelvetStanchionBlockEntity.serverTick(lvl, p, st, (VelvetStanchionBlockEntity) be);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		FluidState fluid = ctx.getLevel().getFluidState(ctx.getClickedPos());
		return this.defaultBlockState().setValue(WATERLOGGED, fluid.getType() == Fluids.WATER);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
		if (state.getValue(WATERLOGGED)) {
			level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
		}
		return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		boolean dye = stack.getItem() instanceof net.minecraft.world.item.DyeItem;
		boolean shears = stack.is(net.minecraft.world.item.Items.SHEARS);
		if (!dye && !shears) {
			// Holding a block (e.g. more stanchions): place it normally instead of grabbing the rope.
			if (stack.getItem() instanceof net.minecraft.world.item.BlockItem) {
				return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
			}
			// Any other item (or empty hand) -> default block interaction = grab / hook velvet rope
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (isRopeLocked(level, player)) {
			return ItemInteractionResult.FAIL;
		}
		if (!(level.getBlockEntity(pos) instanceof VelvetStanchionBlockEntity be)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}

		if (dye) {
			int color = ((net.minecraft.world.item.DyeItem) stack.getItem()).getDyeColor().getId();
			if (be.getRopeColor() == color && allRopesColored(be, color)) {
				return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
			}
			if (!level.isClientSide) {
				if (!ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEditAllRopes(player, level, pos, be)) {
					ua.smokedev1.endlesspaintings.compat.ClaimProtection.notifyDenied(player);
					return ItemInteractionResult.FAIL;
				}
				be.dyeAll(color);
				level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
				stack.consume(1, player);
			}
			return ItemInteractionResult.sidedSuccess(level.isClientSide);
		}

		// Shears: Shift+RMB snips all ropes on this post; RMB snips the rope the player is looking along
		if (be.getOffsets().isEmpty()) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (!level.isClientSide) {
			if (player.isShiftKeyDown()) {
				if (!ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEditAllRopes(player, level, pos, be)) {
					ua.smokedev1.endlesspaintings.compat.ClaimProtection.notifyDenied(player);
					return ItemInteractionResult.FAIL;
				}
				java.util.List<BlockPos> targets = new java.util.ArrayList<>(be.getOffsets());
				for (BlockPos rel : targets) {
					BlockPos other = pos.offset(rel);
					int rgb = VelvetStanchionBlockEntity.getPairRgb(level, pos, other);
					ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastRopeCut(level, pos, other, hit.getLocation(), rgb);
				}
				be.disconnectAll();
				playSnip(level, pos);
				stack.hurtAndBreak(1, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
				if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
					ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(sp, "grand_opening");
				}
			} else {
				BlockPos target = pickNearestRope(pos, be, hit.getLocation(), player);
				if (target != null && !ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEditRope(player, level, pos, target)) {
					ua.smokedev1.endlesspaintings.compat.ClaimProtection.notifyDenied(player);
					return ItemInteractionResult.FAIL;
				}
				if (target != null) {
					int rgb = VelvetStanchionBlockEntity.getPairRgb(level, pos, target);
					ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastRopeCut(level, pos, target, hit.getLocation(), rgb);
					if (VelvetStanchionBlockEntity.disconnectPair(level, pos, target)) {
						playSnip(level, pos);
						stack.hurtAndBreak(1, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
						if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
							ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(sp, "grand_opening");
						}
					}
				}
			}
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	private static @Nullable BlockPos pickNearestRope(BlockPos postPos, VelvetStanchionBlockEntity be, net.minecraft.world.phys.Vec3 hitPos, Player player) {
		BlockPos best = null;
		double bestDistSq = Double.MAX_VALUE;
		for (BlockPos rel : be.getOffsets()) {
			BlockPos other = postPos.offset(rel);
			double dSq = RopeCollisionHelper.projectPointOntoRope(postPos, other, hitPos).distSq();
			if (dSq < bestDistSq) {
				bestDistSq = dSq;
				best = other;
			}
		}
		return best != null ? best : be.pickRopeToward(player);
	}

	private static boolean allRopesColored(VelvetStanchionBlockEntity be, int color) {
		for (int i = 0; i < be.getOffsets().size(); i++) {
			if (be.getConnectionColor(i) != color) return false;
		}
		return true;
	}

	static void playSnip(Level level, BlockPos pos) {
		level.playSound(null, pos, SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 1.0F, 1.15F);
		level.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.7F, 0.9F);
	}

	/**
	 * Adventure mode (or anyone who may not build): every rope interaction is locked so museum barriers stay intact.
	 */
	static boolean isRopeLocked(Level level, Player player) {
		if (player.mayBuild()) return false;
		if (!level.isClientSide) {
			player.displayClientMessage(Component.translatable("message.endless_paintings.rope_locked"), true);
		}
		return true;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		return handleRopeInteraction(level, pos, player);
	}

	private InteractionResult handleRopeInteraction(Level level, BlockPos pos, Player player) {
		if (isRopeLocked(level, player)) {
			return InteractionResult.FAIL;
		}
		if (level.isClientSide) {
			return InteractionResult.SUCCESS;
		}
		if (!(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.PASS;
		}

		GlobalPos active = VelvetStanchionBlockEntity.getActivePull(player.getUUID());

		// Shift + Right-click: cancel active pull in hand (cutting hooked ropes requires Shears)
		if (player.isShiftKeyDown()) {
			if (active != null) {
				VelvetStanchionBlockEntity.cancelActivePull(serverLevel.getServer(), player.getUUID(), true);
				return InteractionResult.CONSUME;
			}
			if (serverLevel.getBlockEntity(pos) instanceof VelvetStanchionBlockEntity be && !be.getOffsets().isEmpty()) {
				player.displayClientMessage(Component.translatable("message.endless_paintings.rope_shears_only"), true);
			}
			return InteractionResult.CONSUME;
		}

		// No active rope in hand yet -> grab velvet rope from this post!
		if (active == null || !active.dimension().equals(serverLevel.dimension())
				|| !serverLevel.getBlockState(active.pos()).is(this)) {
			VelvetStanchionBlockEntity.startPulling(serverLevel, pos, player);
			serverLevel.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6F, 1.35F);
			serverLevel.playSound(null, pos, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 0.8F, 1.2F);
			player.displayClientMessage(Component.translatable("message.endless_paintings.rope_pulling"), true);
			return InteractionResult.CONSUME;
		}

		BlockPos startPos = active.pos();
		VelvetStanchionBlockEntity.cancelActivePull(serverLevel.getServer(), player.getUUID(), false);

		// Clicked the exact same post -> cancel pulling
		if (startPos.equals(pos)) {
			serverLevel.playSound(null, pos, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.6F, 1.1F);
			return InteractionResult.CONSUME;
		}

		// Already connected -> ropes can only be cut/removed with Shears
		if (serverLevel.getBlockEntity(startPos) instanceof VelvetStanchionBlockEntity startBe && startBe.isConnectedTo(pos)) {
			player.displayClientMessage(Component.translatable("message.endless_paintings.rope_shears_only"), true);
			return InteractionResult.CONSUME;
		}

		// Validate distance (up to 5 blocks horizontally, up to 2 blocks vertical slope)
		if (!VelvetStanchionBlockEntity.canConnectDistance(startPos, pos)) {
			serverLevel.playSound(null, pos, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 0.7F, 0.75F);
			player.displayClientMessage(Component.translatable("message.endless_paintings.rope_too_far"), true);
			return InteractionResult.CONSUME;
		}

		// Both posts and every cell the rope passes through must be in chunks the player may build in
		if (!ua.smokedev1.endlesspaintings.compat.ClaimProtection.mayEditRope(player, serverLevel, startPos, pos)) {
			serverLevel.playSound(null, pos, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 0.7F, 0.75F);
			ua.smokedev1.endlesspaintings.compat.ClaimProtection.notifyDenied(player);
			return InteractionResult.CONSUME;
		}

		if (VelvetStanchionBlockEntity.connectPair(serverLevel, startPos, pos)) {
			serverLevel.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.65F, 1.4F);
			serverLevel.playSound(null, pos, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 0.9F, 1.1F);
		} else {
			player.displayClientMessage(Component.translatable("message.endless_paintings.rope_limit"), true);
		}
		return InteractionResult.CONSUME;
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
		if (!state.is(newState.getBlock())) {
			if (!level.isClientSide && level.getBlockEntity(pos) instanceof VelvetStanchionBlockEntity be) {
				if (!be.getOffsets().isEmpty()) {
					level.playSound(null, pos, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 0.85F, 0.9F);
				}
				be.disconnectAll();
			}
		}
		super.onRemove(state, level, pos, newState, movedByPiston);
	}

	@Override
	protected FluidState getFluidState(BlockState state) {
		return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return RopeCollisionHelper.getStanchionShape(level, pos, POST_SHAPE, false);
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return RopeCollisionHelper.getStanchionCollisionShape(level, pos, POST_COLLISION);
	}
}
