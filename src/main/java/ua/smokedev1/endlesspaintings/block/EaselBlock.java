package ua.smokedev1.endlesspaintings.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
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
					// Stepped sled feet + brass shoes
					Block.box(2.0, 0.0, 2.0, 5.0, 1.5, 8.5),
					Block.box(11.0, 0.0, 2.0, 14.0, 1.5, 8.5),
					// Twin front uprights + lower crossbar + center mast
					Block.box(2.5, 1.5, 4.5, 4.5, 16.0, 6.5),
					Block.box(11.5, 1.5, 4.5, 13.5, 16.0, 6.5),
					Block.box(4.5, 1.5, 4.5, 11.5, 4.5, 6.5),
					Block.box(7.0, 4.5, 4.5, 9.0, 16.0, 6.5),
					// Under-shelf cabinet + ajar drawer
					Block.box(3.0, 7.5, 1.0, 13.0, 11.5, 6.0),
					// Molded paint shelf + lip + ceramic jar
					Block.box(0.5, 11.5, 1.5, 15.5, 14.0, 7.0),
					Block.box(12.5, 14.0, 2.0, 14.5, 16.0, 3.5),
					// Hanging artist palette
					Block.box(13.5, 5.5, 4.0, 14.5, 9.5, 7.5),
					// Rear foot + stay + 3-step diagonal back leg
					Block.box(7.0, 0.0, 12.0, 9.0, 4.5, 15.0),
					Block.box(7.0, 4.5, 10.0, 9.0, 8.5, 13.0),
					Block.box(7.0, 8.5, 8.5, 9.0, 12.5, 11.5),
					Block.box(7.0, 12.5, 6.5, 9.0, 16.0, 9.5)
			)
	);
	private static final Map<Direction, VoxelShape> UPPER_COLLISION = buildRotatedShapes(
			Shapes.or(
					// Upper front uprights + center mast + finial
					Block.box(2.5, 0.0, 4.5, 4.5, 10.5, 6.5),
					Block.box(11.5, 0.0, 4.5, 13.5, 10.5, 6.5),
					Block.box(7.0, 0.0, 4.5, 9.0, 16.0, 6.5),
					// Upper rear leg + brass pivot hinge
					Block.box(7.0, 0.0, 6.0, 9.0, 4.0, 8.5),
					// Crown header + top clamp + wingnut
					Block.box(1.5, 9.0, 4.5, 14.5, 11.5, 6.5),
					Block.box(6.0, 11.5, 4.5, 10.0, 13.0, 8.0)
			)
	);
	// Lightweight 6-box unified silhouette for fast per-frame outline rendering & raycasts (avoids dense Shapes.or grid)
	private static final Map<Direction, VoxelShape> LOWER_OUTLINE = buildUnifiedOutline();
	private static final Map<Direction, VoxelShape> UPPER_OUTLINE = buildUnifiedUpperOutline();

	private static Map<Direction, VoxelShape> buildUnifiedOutline() {
		VoxelShape base = Shapes.or(
				Block.box(2.0, 0.0, 2.0, 14.0, 11.5, 7.0),
				Block.box(0.5, 11.5, 1.5, 15.5, 14.5, 7.0),
				Block.box(7.0, 0.0, 7.0, 9.0, 16.0, 15.0),
				Block.box(2.5, 14.5, 4.5, 13.5, 27.5, 6.5),
				Block.box(6.0, 27.5, 4.5, 10.0, 32.0, 7.5)
		);
		return buildRotatedShapes(base);
	}

	private static Map<Direction, VoxelShape> buildUnifiedUpperOutline() {
		Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
		for (var entry : LOWER_OUTLINE.entrySet()) {
			map.put(entry.getKey(), entry.getValue().move(0.0, -1.0, 0.0));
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
				}
			}
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	protected void spawnDestroyParticles(Level level, Player player, BlockPos pos, BlockState state) {
		var sound = state.getSoundType();
		level.playSound(player, pos, sound.getBreakSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
		if (level.isClientSide) {
			var rng = level.getRandom();
			BlockParticleOption particle = new BlockParticleOption(ParticleTypes.BLOCK, state);
			for (int i = 0; i < 10; i++) {
				double px = pos.getX() + 0.25 + rng.nextDouble() * 0.50;
				double py = pos.getY() + 0.15 + rng.nextDouble() * 0.75;
				double pz = pos.getZ() + 0.25 + rng.nextDouble() * 0.50;
				double vx = (rng.nextDouble() - 0.5) * 0.14;
				double vy = rng.nextDouble() * 0.12;
				double vz = (rng.nextDouble() - 0.5) * 0.14;
				level.addParticle(particle, px, py, pz, vx, vy, vz);
			}
		}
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
							net.minecraft.network.chat.Component.translatable(easel.hasOwner()
									? "message.endless_paintings.easel_private"
									: "message.endless_paintings.easel_unowned")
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
