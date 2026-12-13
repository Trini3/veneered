package io.github.trini3.veneer.block;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A full block split along a vertical diagonal, one appearance per half. Slot 0 is the corner a
 * {@link VeneerVerticalSlopeBlock} with the same FACING fills, slot 1 the opposite one.
 */
public class VeneerSplitVerticalSlopeBlock extends VeneerShapeBlock {
	public VeneerSplitVerticalSlopeBlock(BlockBehaviour.Properties properties) {
		super(properties);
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
		return Shapes.block();
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		return Slopes.placeCorner(defaultBlockState(), context);
	}

	@Override
	public int slotForPoint(BlockState state, float x, float y, float z) {
		return Slopes.inCorner(state.getValue(Slopes.FACING), x, z) ? 0 : 1;
	}

	/** A vertical slope turning into this block keeps its block entity and with it its contents. */
	@Override
	protected boolean shouldChangedStateKeepBlockEntity(BlockState oldState) {
		return oldState.getBlock() instanceof VeneerVerticalSlopeBlock slope && slope.split() == this;
	}
}
