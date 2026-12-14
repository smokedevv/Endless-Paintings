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
					// Stepped walnut sled feet + brass shoes
					Block.box(2.0, 0.0, 2.2, 4.9, 1.1, 8.5),
					Block.box(2.45, 1.1, 3.8, 4.45, 1.7, 7.0),
					Block.box(11.1, 0.0, 2.2, 14.0, 1.1, 8.5),
					Block.box(11.55, 1.1, 3.8, 13.55, 1.7, 7.0),
					// Twin front oak uprights
					Block.box(2.7, 1.7, 4.6, 4.25, 16.0, 6.2),
					Block.box(11.75, 1.7, 4.6, 13.3, 16.0, 6.2),
					// Lower crossbar + draped linen cloth + center mast & brass ratchet
					Block.box(4.25, 3.1, 4.85, 11.75, 4.4, 5.95),
					Block.box(4.6, 1.5, 4.62, 6.5, 4.7, 6.18),
					Block.box(7.15, 4.4, 4.7, 8.85, 16.0, 6.35),
					// Under-shelf corbels, supply cabinet & ajar pastel drawer
					Block.box(2.8, 7.3, 2.55, 13.1, 11.7, 6.1),
					Block.box(8.35, 8.95, 1.92, 11.45, 11.2, 2.7),
					Block.box(4.5, 8.95, 0.45, 7.7, 11.2, 2.7),
					// Molded paint shelf + catch lip + brass end-caps
					Block.box(0.65, 11.7, 1.35, 15.35, 13.5, 6.8),
					Block.box(0.65, 13.5, 1.35, 15.35, 14.2, 2.1),
					// Ceramic brush jar & oil paint tubes on shelf
					Block.box(12.6, 13.5, 2.0, 14.5, 16.0, 3.5),
					Block.box(1.5, 13.5, 2.15, 4.9, 14.3, 3.45),
					// Hanging artist palette on right upright
					Block.box(13.3, 5.4, 3.9, 14.3, 9.6, 7.6),
					// Brass folding stay-arm + rear sled foot
					Block.box(7.1, 3.4, 5.85, 8.9, 4.4, 13.25),
					Block.box(6.75, 0.0, 12.2, 9.25, 1.85, 15.15),
					// Precision 5-step diagonal back leg (-22.5 deg around [8, 0.8, 13.8])
					Block.box(7.25, 1.8, 11.6, 8.75, 4.2, 14.1),
					Block.box(7.25, 4.2, 10.4, 8.75, 7.0, 13.2),
					Block.box(7.25, 7.0, 9.2, 8.75, 10.0, 12.0),
					Block.box(7.25, 10.0, 7.9, 8.75, 13.0, 10.8),
					Block.box(7.25, 13.0, 6.7, 8.75, 16.0, 9.5)
			)
	);
	private static final Map<Direction, VoxelShape> UPPER_COLLISION = buildRotatedShapes(
			Shapes.or(
					// Upper front uprights + center mast & brass ratchet
					Block.box(2.7, 0.0, 4.6, 4.25, 10.4, 6.2),
					Block.box(11.75, 0.0, 4.6, 13.3, 10.4, 6.2),
					Block.box(7.15, 0.0, 4.7, 8.85, 13.8, 6.35),
					// Brush tips rising from ceramic jar
					Block.box(12.5, 0.0, 2.45, 14.6, 1.9, 3.05),
					// Upper rear leg + brass pivot hinge
					Block.box(7.25, 0.0, 5.8, 8.75, 2.3, 8.2),
					Block.box(6.5, 2.3, 6.0, 9.5, 4.2, 7.5),
					// Carved walnut crown header, cornice & brass end-caps
					Block.box(2.1, 8.9, 4.48, 13.9, 10.75, 6.55),
					Block.box(1.4, 10.65, 4.45, 14.6, 11.45, 6.75),
					// Top canvas clamp & rear brass butterfly wingnut
					Block.box(6.1, 11.45, 4.5, 9.9, 12.95, 6.75),
					Block.box(6.8, 11.7, 6.75, 9.2, 12.7, 8.2),
					// Turned walnut & brass mast finial
					Block.box(6.75, 13.8, 4.8, 9.25, 14.35, 6.55),
					Block.box(7.2, 14.35, 5.1, 8.8, 15.75, 6.25)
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
