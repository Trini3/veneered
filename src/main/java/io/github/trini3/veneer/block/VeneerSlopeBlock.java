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
 * A slope (ramp): half a block cut along a diagonal rising toward FACING, upside down when TOP (see {@link Slopes}).
 * Placing a second one into its open half turns it into the split slope, keeping what the first one holds.
 */
public class VeneerSlopeBlock extends VeneerShapeBlock {
	private final Supplier<Block> split;

	public VeneerSlopeBlock(BlockBehaviour.Properties properties, Supplier<Block> split) {
		super(properties);
		this.split = split;
	}

	/** The split block two of these make. */
	public Block split() {
		return split.get();
	}

	@Override
	protected BlockState initialState(BlockState any) {
		return any.setValue(Slopes.FACING, Direction.NORTH).setValue(Slopes.TOP, false);
	}

	@Override
	protected void addProperties(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(Slopes.FACING, Slopes.TOP);
	}

	@Override
	protected VoxelShape computeShape(BlockState state) {
		return Slopes.ramp(state);
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Slopes.rampCollision(state);
	}

	@Override
	protected VoxelShape getOcclusionShape(BlockState state) {
		return state.getValue(VeneerProps.OPAQUE) ? Slopes.rampSolid(state) : Shapes.empty();
	}

	@Override
	protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Slopes.rampSolid(state);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState existing = context.getLevel().getBlockState(context.getClickedPos());

		if (existing.is(this)) {
			return Slopes.copyLook(existing, split().defaultBlockState()
					.setValue(Slopes.FACING, existing.getValue(Slopes.FACING)).setValue(Slopes.TOP, existing.getValue(Slopes.TOP)));
		}

		return Slopes.placeRamp(defaultBlockState(), context);
	}

	@Override
	protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
		if (!context.getItemInHand().is(asItem())) {
			return false;
		}

		return !context.replacingClickedOnBlock() || Slopes.isOpenRampSide(state, context.getClickedFace());
	}
}
