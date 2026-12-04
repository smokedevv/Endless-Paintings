package ua.smokedev1.endlesspaintings.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

public final class EaselBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
	public static final MapCodec<EaselBlock> CODEC = simpleCodec(EaselBlock::new);
	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
	public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

	private static final Map<Direction, VoxelShape> LOWER_COLLISION = buildRotatedShapes(
			Shapes.or(
					// Front splayed walnut feet + brass ferrules
					Block.box(2.2, 0.0, 4.1, 4.6, 1.8, 6.8),
					Block.box(11.4, 0.0, 4.1, 13.8, 1.8, 6.8),
					// Open-frame front legs (real air gap between legs!)
					Block.box(2.7, 1.8, 4.6, 4.2, 16.0, 6.3),
					Block.box(11.8, 1.8, 4.6, 13.3, 16.0, 6.3),
					// Lower stretcher crossbar & center mast
					Block.box(4.2, 3.6, 4.85, 11.8, 5.1, 6.05),
					Block.box(7.2, 5.1, 5.0, 8.8, 16.0, 6.3),
					// Under-shelf artist supply drawer + side brackets
					Block.box(2.8, 9.6, 2.6, 13.2, 11.6, 6.2),
					// Paint shelf tray + front catch-lip + paint jar
					Block.box(0.7, 11.6, 1.7, 15.3, 13.4, 6.8),
					Block.box(0.7, 13.4, 1.7, 15.3, 14.1, 2.4),
					Block.box(13.1, 13.4, 2.5, 14.7, 15.0, 4.0),
					// Brass folding stay bar
					Block.box(7.65, 4.1, 6.05, 8.35, 4.75, 13.1),
					// Rear foot pad + ferrule
					Block.box(6.8, 0.0, 13.6, 9.2, 1.7, 15.9),
					// Precision 6-step diagonal back leg (-22.5 deg around [8, 0, 14.9])
					Block.box(7.2, 1.7, 12.6, 8.8, 4.0, 14.8),
					Block.box(7.2, 4.0, 11.4, 8.8, 6.5, 13.8),
					Block.box(7.2, 6.5, 10.3, 8.8, 9.0, 12.7),
					Block.box(7.2, 9.0, 9.3, 8.8, 11.5, 11.7),
					Block.box(7.2, 11.5, 8.2, 8.8, 14.0, 10.6),
					Block.box(7.2, 14.0, 7.4, 8.8, 16.0, 9.7)
			)
	);
	private static final Map<Direction, VoxelShape> UPPER_COLLISION = buildRotatedShapes(
			Shapes.or(
					// Upper front uprights + brass caps
					Block.box(2.7, 0.0, 4.6, 4.2, 12.4, 6.3),
					Block.box(11.8, 0.0, 4.6, 13.3, 12.4, 6.3),
					// Center mast + upper walnut rail
					Block.box(7.2, 0.0, 5.0, 8.8, 15.2, 6.3),
					Block.box(2.3, 10.3, 4.5, 13.7, 11.9, 6.5),
					// Top canvas clamp + rear brass wingnut
					Block.box(5.8, 13.0, 4.55, 10.2, 14.7, 7.6),
					// Rear brass hinge
					Block.box(6.8, 7.3, 6.3, 9.2, 9.4, 7.5),
					// Precision 3-step upper diagonal back leg (-22.5 deg around [8, 0, 8.7])
					Block.box(7.2, 0.0, 6.9, 8.8, 2.5, 9.2),
					Block.box(7.2, 2.5, 6.0, 8.8, 5.0, 8.2),
					Block.box(7.2, 5.0, 5.2, 8.8, 7.5, 7.5)
			)
	);
	// Unified full-easel selection outline (highlights both halves as one piece from either half!)
	private static final Map<Direction, VoxelShape> LOWER_OUTLINE = buildUnifiedOutline(LOWER_COLLISION, UPPER_COLLISION, true);
	private static final Map<Direction, VoxelShape> UPPER_OUTLINE = buildUnifiedOutline(LOWER_COLLISION, UPPER_COLLISION, false);

	private static Map<Direction, VoxelShape> buildUnifiedOutline(Map<Direction, VoxelShape> lower, Map<Direction, VoxelShape> upper, boolean forLower) {
		Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
		for (Direction dir : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
			VoxelShape l = lower.get(dir);
			VoxelShape u = upper.get(dir);
			map.put(dir, forLower ? Shapes.or(l, u.move(0.0, 1.0, 0.0)) : Shapes.or(l.move(0.0, -1.0, 0.0), u));
		}
		return map;
	}

	private static Map<Direction, VoxelShape> buildRotatedShapes(VoxelShape northShape) {
		Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
		VoxelShape current = northShape;
		for (Direction dir : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
			map.put(dir, current);
			current = rotateClockwiseY(current);
		}
		return map;
	}

	private static VoxelShape rotateClockwiseY(VoxelShape shape) {
		VoxelShape[] out = {Shapes.empty()};
		shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) ->
				out[0] = Shapes.or(out[0], Shapes.box(1.0 - maxZ, minY, minX, 1.0 - minZ, maxY, maxX)));
		return out[0];
	}

	public EaselBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(FACING, Direction.NORTH)
				.setValue(HALF, DoubleBlockHalf.LOWER)
				.setValue(WATERLOGGED, false));
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, HALF, WATERLOGGED);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		Level level = context.getLevel();
		if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
			return null;
		}
		FluidState fluid = level.getFluidState(pos);
		return this.defaultBlockState()
				.setValue(FACING, context.getHorizontalDirection().getOpposite())
				.setValue(HALF, DoubleBlockHalf.LOWER)
				.setValue(WATERLOGGED, fluid.getType() == Fluids.WATER);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		BlockPos above = pos.above();
		FluidState aboveFluid = level.getFluidState(above);
		level.setBlock(above, state
				.setValue(HALF, DoubleBlockHalf.UPPER)
				.setValue(WATERLOGGED, aboveFluid.getType() == Fluids.WATER), Block.UPDATE_ALL);
		if (!level.isClientSide && placer instanceof Player player) {
			BlockEntity be = level.getBlockEntity(pos);
			if (be instanceof EaselBlockEntity easel) {
				easel.setOwner(player);
			}
		}
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
		if (state.getValue(WATERLOGGED)) {
			level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
		}
		DoubleBlockHalf half = state.getValue(HALF);
		if (direction.getAxis() == Direction.Axis.Y
				&& half == DoubleBlockHalf.LOWER == (direction == Direction.UP)
				&& (!neighborState.is(this) || neighborState.getValue(HALF) == half)) {
			return Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide && player.isCreative()) {
			DoubleBlockHalf half = state.getValue(HALF);
			if (half == DoubleBlockHalf.UPPER) {
				BlockPos lowerPos = pos.below();
				BlockState lowerState = level.getBlockState(lowerPos);
				if (lowerState.is(this) && lowerState.getValue(HALF) == DoubleBlockHalf.LOWER) {
					BlockState replacement = lowerState.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
					level.setBlock(lowerPos, replacement, Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_ALL);
					level.levelEvent(player, 2001, lowerPos, Block.getId(lowerState));
				}
			}
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	protected FluidState getFluidState(BlockState state) {
		return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		Direction facing = state.getValue(FACING);
		return state.getValue(HALF) == DoubleBlockHalf.UPPER
				? UPPER_OUTLINE.getOrDefault(facing, Shapes.block())
				: LOWER_OUTLINE.getOrDefault(facing, Shapes.block());
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		Direction facing = state.getValue(FACING);
		return state.getValue(HALF) == DoubleBlockHalf.UPPER
				? UPPER_COLLISION.getOrDefault(facing, Shapes.block())
				: LOWER_COLLISION.getOrDefault(facing, Shapes.block());
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new EaselBlockEntity(pos, state);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
		if (!level.isClientSide) {
			BlockPos basePos = state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
			BlockEntity be = level.getBlockEntity(basePos);
			if (be instanceof EaselBlockEntity easel) {
				if (!easel.canAccess(player)) {
					player.displayClientMessage(
							net.minecraft.network.chat.Component.translatable("message.endless_paintings.easel_private")
									.withStyle(net.minecraft.ChatFormatting.RED),
							true
					);
					return InteractionResult.FAIL;
				}
				player.openMenu(easel);
				if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
					ua.smokedev1.endlesspaintings.network.ModNetworking.sendDraftToPlayer(sp, easel);
				}
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
		if (!state.is(newState.getBlock())) {
			if (state.getValue(HALF) == DoubleBlockHalf.LOWER) {
				BlockEntity be = level.getBlockEntity(pos);
				if (be instanceof EaselBlockEntity easel) {
					easel.flushDraftAndClearOnBreak();
					Containers.dropContents(level, pos, easel);
					level.updateNeighbourForOutputSignal(pos, this);
				}
			}
			super.onRemove(state, level, pos, newState, movedByPiston);
		}
	}
}
