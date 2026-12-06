package ua.smokedev1.endlesspaintings.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Compact antique-brass wall picture light that hangs neatly above a painting and toggles on right-click.
 */
public final class GalleryLampBlock extends HorizontalDirectionalBlock {
	public static final MapCodec<GalleryLampBlock> CODEC = simpleCodec(GalleryLampBlock::new);
	public static final BooleanProperty LIT = BlockStateProperties.LIT;
	public static final BooleanProperty CENTER_OFFSET = BooleanProperty.create("center_offset");

	private static final VoxelShape SHAPE_NORTH = Block.box(3.0, 0.4, 9.5, 13.0, 3.6, 16.0);
	private static final VoxelShape SHAPE_SOUTH = Block.box(3.0, 0.4, 0.0, 13.0, 3.6, 6.5);
	private static final VoxelShape SHAPE_WEST = Block.box(9.5, 0.4, 3.0, 16.0, 3.6, 13.0);
	private static final VoxelShape SHAPE_EAST = Block.box(0.0, 0.4, 3.0, 6.5, 3.6, 13.0);

	private static final VoxelShape SHAPE_NORTH_HALF = Block.box(-4.5, 0.4, 9.5, 4.5, 3.6, 16.0);
	private static final VoxelShape SHAPE_SOUTH_HALF = Block.box(11.5, 0.4, 0.0, 20.5, 3.6, 6.5);
	private static final VoxelShape SHAPE_WEST_HALF = Block.box(9.5, 0.4, 11.5, 16.0, 3.6, 20.5);
	private static final VoxelShape SHAPE_EAST_HALF = Block.box(0.0, 0.4, -4.5, 6.5, 3.6, 4.5);

	public GalleryLampBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(FACING, Direction.NORTH)
				.setValue(LIT, true)
				.setValue(CENTER_OFFSET, false));
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, LIT, CENTER_OFFSET);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction face = context.getClickedFace();
		Direction facing = face.getAxis().isHorizontal() ? face : context.getHorizontalDirection().getOpposite();
		return this.defaultBlockState().setValue(FACING, facing).setValue(LIT, true).setValue(CENTER_OFFSET, false);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		boolean half = state.getValue(CENTER_OFFSET);
		return switch (state.getValue(FACING)) {
			case SOUTH -> half ? SHAPE_SOUTH_HALF : SHAPE_SOUTH;
			case WEST -> half ? SHAPE_WEST_HALF : SHAPE_WEST;
			case EAST -> half ? SHAPE_EAST_HALF : SHAPE_EAST;
			default -> half ? SHAPE_NORTH_HALF : SHAPE_NORTH;
		};
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
		if (!level.isClientSide) {
			boolean next = !state.getValue(LIT);
			level.setBlock(pos, state.setValue(LIT, next), Block.UPDATE_ALL);
			level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F, next ? 1.1F : 0.8F);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
