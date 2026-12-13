package io.github.trini3.veneer.block;

import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A vertical slope: half a block cut along a vertical diagonal, filling the corner FACING names (see {@link Slopes}).
 * Placing a second one into its open half turns it into the split vertical slope, keeping what the first one holds.
 */
public class VeneerVerticalSlopeBlock extends VeneerShapeBlock {
	private final Supplier<Block> split;

	public VeneerVerticalSlopeBlock(BlockBehaviour.Properties properties, Supplier<Block> split) {
		super(properties);
		this.split = split;
	}

	/** The split block two of these make. */
	public Block split() {
		return split.get();
	}

	@Override
	protected BlockState initialState(BlockState any) {
		return any.setValue(Slopes.FACING, Direction.NORTH);
	}

	@Override
	protected void addProperties(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(Slopes.FACING);
	}

	@Override
	protected VoxelShape computeShape(BlockState state) {
		return Slopes.corner(state);
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Slopes.cornerCollision(state);
	}

	@Override
	protected VoxelShape getOcclusionShape(BlockState state) {
		return state.getValue(VeneerProps.OPAQUE) ? Slopes.cornerSolid(state) : Shapes.empty();
	}

	@Override
	protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Slopes.cornerSolid(state);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState existing = context.getLevel().getBlockState(context.getClickedPos());

		if (existing.is(this)) {
			return Slopes.copyLook(existing, split().defaultBlockState().setValue(Slopes.FACING, existing.getValue(Slopes.FACING)));
		}

		return Slopes.placeCorner(defaultBlockState(), context);
	}

	@Override
	protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
		if (!context.getItemInHand().is(asItem())) {
			return false;
		}

		return !context.replacingClickedOnBlock() || Slopes.isOpenCornerSide(state, context.getClickedFace());
	}
}
