package io.github.trini3.veneer.block;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A window shaped and connecting like a glass pane: glass with a frame along the top, the bottom and each block edge
 * it reaches, so a row of them reads as a row of framed windows. Grid panes add a + through each block.
 */
public class VeneerWindowPaneBlock extends VeneerPaneBlock {
	private final boolean grid;

	public VeneerWindowPaneBlock(BlockBehaviour.Properties properties, boolean grid) {
		super(properties);
		this.grid = grid;
	}

	public static VeneerWindowPaneBlock plain(BlockBehaviour.Properties properties) {
		return new VeneerWindowPaneBlock(properties, false);
	}

	public static VeneerWindowPaneBlock grid(BlockBehaviour.Properties properties) {
		return new VeneerWindowPaneBlock(properties, true);
	}

	@Override
	public int slotForPoint(BlockState state, float x, float y, float z) {
		return Windows.paneSlot(grid, x, y, z);
	}
}
