package io.github.trini3.veneer.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Geometry and placement shared by the diagonal frames.
 *
 * <ul>
 * <li>A <b>slope</b> (ramp) is half a block cut along a diagonal that rises toward FACING: full bottom face, full
 * FACING face, triangles on the two sides. TOP hangs it from the ceiling instead (full top face).</li>
 * <li>A <b>vertical slope</b> is half a block cut along a vertical diagonal. FACING names the corner it fills, with the
 * corner blocks' convention: north = north-east, east = south-east, south = south-west, west = north-west.</li>
 * </ul>
 *
 * Their split versions are full blocks holding both halves; slot 0 is the half a single slope with the same
 * properties would fill. Shapes can only be boxes, so clicking, collision and occlusion follow the diagonal in 8 steps.
 */
public final class Slopes {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final BooleanProperty TOP = BooleanProperty.create("top");

	private static final int STEPS = 8;
	/** Thickness, in pixels, of the plates that mark a slope's full faces in its occlusion and support shapes. */
	private static final double PLATE = 1.0 / 16.0;

	/** How a step's height relates to the diagonal over it. */
	private enum Fit {
		/** Steps cover the whole half, so every visible part of it can be clicked. */
		OVER,
		/** Steps match the diagonal at their middle, so you stand within half a step of the surface. */
		MIDDLE,
		/** Steps stay inside the half (plus plates on the full sides), so they never hide anything they shouldn't. */
		UNDER
	}

	/** [fit][facing 2D value][top] */
	private static final VoxelShape[][][] RAMP = new VoxelShape[3][4][2];
	/** [fit][facing 2D value] */
	private static final VoxelShape[][] CORNER = new VoxelShape[3][4];

	static {
		for (Fit fit : Fit.values()) {
			for (Direction facing : Direction.Plane.HORIZONTAL) {
				int i = facing.get2DDataValue();

				for (int top = 0; top < 2; top++) {
					RAMP[fit.ordinal()][i][top] = rampShape(facing, top == 1, fit);
				}

				CORNER[fit.ordinal()][i] = cornerShape(facing, fit);
			}
		}
	}

	private Slopes() {
	}

	// ---- which half a point is in ----

	/** Whether a block-local point is inside the slope with these properties. */
	public static boolean inRamp(Direction facing, boolean top, double x, double y, double z) {
		double depth = VeneerShapeBlock.depthToward(facing, x, z);
		return top ? y >= 1 - depth : y <= depth;
	}

	/** Whether a block-local point is inside the vertical slope filling this corner. */
	public static boolean inCorner(Direction corner, double x, double z) {
		return VeneerShapeBlock.depthToward(corner, x, z) + VeneerShapeBlock.depthToward(corner.getClockWise(), x, z) >= 1;
	}

	// ---- shapes ----

	/**
	 * Outline and clicking: steps that cover the whole slope, so every visible part of it can be clicked. The client
	 * draws the outline along the real diagonal instead of these steps (see SlopeOutline).
	 */
	public static VoxelShape ramp(BlockState state) {
		return RAMP[Fit.OVER.ordinal()][state.getValue(FACING).get2DDataValue()][state.getValue(TOP) ? 1 : 0];
	}

	/** Collision: steps whose height matches the slope at each step's middle, which walks like a smooth ramp. */
	public static VoxelShape rampCollision(BlockState state) {
		return RAMP[Fit.MIDDLE.ordinal()][state.getValue(FACING).get2DDataValue()][state.getValue(TOP) ? 1 : 0];
	}

	/**
	 * Occlusion and support: steps that stay inside the slope (so a neighbour's face is never hidden where the
	 * diagonal leaves a gap) plus thin plates on the two full faces, so those faces still block light, hide the
	 * faces against them and hold torches like a full block side.
	 */
	public static VoxelShape rampSolid(BlockState state) {
		return RAMP[Fit.UNDER.ordinal()][state.getValue(FACING).get2DDataValue()][state.getValue(TOP) ? 1 : 0];
	}

	public static VoxelShape corner(BlockState state) {
		return CORNER[Fit.OVER.ordinal()][state.getValue(FACING).get2DDataValue()];
	}

	public static VoxelShape cornerCollision(BlockState state) {
		return CORNER[Fit.MIDDLE.ordinal()][state.getValue(FACING).get2DDataValue()];
	}

	public static VoxelShape cornerSolid(BlockState state) {
		return CORNER[Fit.UNDER.ordinal()][state.getValue(FACING).get2DDataValue()];
	}

	/** Height (or depth) in pixels of step {@code i} of 8 for a fit. */
	private static double stepSize(int i, Fit fit) {
		double steps = switch (fit) {
			case OVER -> i + 1;
			case MIDDLE -> i + 0.5;
			case UNDER -> i;
		};
		return steps * 16.0 / STEPS;
	}

	private static VoxelShape rampShape(Direction facing, boolean top, Fit fit) {
		VoxelShape shape = Shapes.empty();

		// Facing north the slope rises toward z = 0. Step i covers depth i/8 .. (i+1)/8 from the low (south) edge.
		for (int i = 0; i < STEPS; i++) {
			double height = stepSize(i, fit);

			if (height <= 0) {
				continue;
			}

			double z0 = 16 - (i + 1) * 16.0 / STEPS;
			double z1 = 16 - i * 16.0 / STEPS;
			shape = Shapes.or(shape, top
					? VeneerShapeBlock.box(facing, 0, 16 - height, z0, 16, 16, z1)
					: VeneerShapeBlock.box(facing, 0, 0, z0, 16, height, z1));
		}

		if (fit == Fit.UNDER) {
			shape = Shapes.or(shape,
					top ? VeneerShapeBlock.box(facing, 0, 16 - PLATE, 0, 16, 16, 16) : VeneerShapeBlock.box(facing, 0, 0, 0, 16, PLATE, 16),
					VeneerShapeBlock.box(facing, 0, 0, 0, 16, 16, PLATE));
		}

		return shape.optimize();
	}

	private static VoxelShape cornerShape(Direction corner, Fit fit) {
		VoxelShape shape = Shapes.empty();

		// Facing north the slope fills the north-east corner (x >= z). Column i covers x i/8 .. (i+1)/8.
		for (int i = 0; i < STEPS; i++) {
			double depth = stepSize(i, fit);

			if (depth <= 0) {
				continue;
			}

			double x0 = i * 16.0 / STEPS;
			shape = Shapes.or(shape, VeneerShapeBlock.box(corner, x0, 0, 0, x0 + 16.0 / STEPS, 16, depth));
		}

		if (fit == Fit.UNDER) {
			shape = Shapes.or(shape,
					VeneerShapeBlock.box(corner, 0, 0, 0, 16, 16, PLATE),
					VeneerShapeBlock.box(corner, 16 - PLATE, 0, 0, 16, 16, 16));
		}

		return shape.optimize();
	}

	// ---- placement ----

	/** Like stairs: rises away from the player, hangs from the ceiling when placed against one or high on a wall. */
	public static BlockState placeRamp(BlockState state, BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		Direction clicked = context.getClickedFace();
		boolean top = clicked == Direction.DOWN || (clicked != Direction.UP && context.getClickLocation().y - pos.getY() > 0.5);
		return state.setValue(FACING, context.getHorizontalDirection()).setValue(TOP, top);
	}

	/** Fills the corner the player looks toward, so the diagonal faces them. */
	public static BlockState placeCorner(BlockState state, BlockPlaceContext context) {
		double yaw = Math.toRadians(context.getRotation());
		double lookX = -Math.sin(yaw);
		double lookZ = Math.cos(yaw);
		return state.setValue(FACING, VeneerShapeBlock.quarterAt(0.5 + lookX, 0.5 + lookZ));
	}

	/** The open sides of a single slope, where a second one can be added to make the split block. */
	public static boolean isOpenRampSide(BlockState state, Direction side) {
		return side == (state.getValue(TOP) ? Direction.DOWN : Direction.UP) || side == state.getValue(FACING).getOpposite();
	}

	public static boolean isOpenCornerSide(BlockState state, Direction side) {
		Direction corner = state.getValue(FACING);
		return side == corner.getOpposite() || side == corner.getCounterClockWise();
	}

	/** Copies what the frame shows (light, opacity) when one frame block turns into another. */
	public static BlockState copyLook(BlockState from, BlockState to) {
		if (from.hasProperty(VeneerProps.LIGHT) && to.hasProperty(VeneerProps.LIGHT)) {
			to = to.setValue(VeneerProps.LIGHT, from.getValue(VeneerProps.LIGHT));
		}

		return to.setValue(VeneerProps.OPAQUE, from.getValue(VeneerProps.OPAQUE));
	}
}
