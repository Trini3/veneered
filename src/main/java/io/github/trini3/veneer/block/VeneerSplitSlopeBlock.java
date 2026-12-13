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
 * A full block split along a slope's diagonal, one appearance per half. Slot 0 is the half a {@link VeneerSlopeBlock}
 * with the same FACING and TOP fills, slot 1 the other one.
 */
public class VeneerSplitSlopeBlock extends VeneerShapeBlock {
	public VeneerSplitSlopeBlock(BlockBehaviour.Properties properties) {
		super(properties);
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
		return Shapes.block();
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		return Slopes.placeRamp(defaultBlockState(), context);
	}

	@Override
	public int slotForPoint(BlockState state, float x, float y, float z) {
		return Slopes.inRamp(state.getValue(Slopes.FACING), state.getValue(Slopes.TOP), x, y, z) ? 0 : 1;
	}

	/** A slope turning into this block (a second slope added to it) keeps its block entity and with it its contents. */
	@Override
	protected boolean shouldChangedStateKeepBlockEntity(BlockState oldState) {
		return oldState.getBlock() instanceof VeneerSlopeBlock slope && slope.split() == this;
	}
}
