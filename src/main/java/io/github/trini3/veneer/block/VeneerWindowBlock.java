package io.github.trini3.veneer.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * A full-block window that looks like vanilla glass in a frame: every face shows glass inside a 2-pixel border (and a +
 * for grid windows), flush with the block's surface, so it has no orientation. Neighbouring windows hide the faces
 * they share, like glass. The inset version is {@link VeneerFramedGlassBlock}.
 */
public class VeneerWindowBlock extends VeneerGlassFrameBlock {
	public VeneerWindowBlock(BlockBehaviour.Properties properties, boolean grid) {
		super(properties, grid);
		registerDefaultState(VeneerProps.defaults(stateDefinition.any()));
	}

	public static VeneerWindowBlock plain(BlockBehaviour.Properties properties) {
		return new VeneerWindowBlock(properties, false);
	}

	public static VeneerWindowBlock grid(BlockBehaviour.Properties properties) {
		return new VeneerWindowBlock(properties, true);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(VeneerProps.LIGHT);
	}

	@Override
	public int slotForPoint(BlockState state, float x, float y, float z) {
		return Windows.flatSlot(grid, x, y, z);
	}

	@Override
	protected boolean skipRendering(BlockState state, BlockState neighbor, Direction direction) {
		return neighbor.getBlock() instanceof VeneerWindowBlock || super.skipRendering(state, neighbor, direction);
	}
}
