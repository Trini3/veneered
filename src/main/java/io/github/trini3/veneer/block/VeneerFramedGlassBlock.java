package io.github.trini3.veneer.block;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * Framed glass: a 2-pixel frame around the block with a pane of glass set in its middle, deep like a window in a thick
 * wall. AXIS is the direction you look through it: the way the player faces when placing it, or up and down (a
 * skylight) when they look steeply up or down. The flat, glass-like version is {@link VeneerWindowBlock}.
 */
public class VeneerFramedGlassBlock extends VeneerGlassFrameBlock {
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;

	public VeneerFramedGlassBlock(BlockBehaviour.Properties properties, boolean grid) {
		super(properties, grid);
		registerDefaultState(VeneerProps.defaults(stateDefinition.any().setValue(AXIS, Direction.Axis.Z)));
	}

	public static VeneerFramedGlassBlock plain(BlockBehaviour.Properties properties) {
		return new VeneerFramedGlassBlock(properties, false);
	}

	public static VeneerFramedGlassBlock grid(BlockBehaviour.Properties properties) {
		return new VeneerFramedGlassBlock(properties, true);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS, VeneerProps.LIGHT);
	}

	/**
	 * Upright, facing the player. Looking steeply up or down (more than 60 degrees) lays it flat as a skylight; the
	 * limit is higher than vanilla's 45 so placing one on the floor a step or two ahead still stands it up.
	 */
	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		Player player = context.getPlayer();
		boolean flat = player != null && Math.abs(player.getXRot()) > 60.0F;
		return defaultBlockState().setValue(AXIS, flat ? Direction.Axis.Y : context.getHorizontalDirection().getAxis());
	}

	@Override
	public int slotForPoint(BlockState state, float x, float y, float z) {
		return Windows.insetSlot(state.getValue(AXIS), grid, x, y, z);
	}

	/** Neighbouring framed glass facing the same way hides the frame sides they share. */
	@Override
	protected boolean skipRendering(BlockState state, BlockState neighbor, Direction direction) {
		return neighbor.getBlock() instanceof VeneerFramedGlassBlock && neighbor.getValue(AXIS) == state.getValue(AXIS)
				&& direction.getAxis() != state.getValue(AXIS) || super.skipRendering(state, neighbor, direction);
	}
}
