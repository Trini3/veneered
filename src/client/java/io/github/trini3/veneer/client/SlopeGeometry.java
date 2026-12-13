package io.github.trini3.veneer.client;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import io.github.trini3.veneer.block.Slopes;
import io.github.trini3.veneer.block.VeneerSlopeBlock;
import io.github.trini3.veneer.block.VeneerSplitSlopeBlock;
import io.github.trini3.veneer.block.VeneerSplitVerticalSlopeBlock;
import io.github.trini3.veneer.block.VeneerVerticalSlopeBlock;

/**
 * The exact faces of the diagonal frames. Block models can only describe boxes (the JSON models are stepped
 * approximations, kept for items, the breaking overlay and moving pistons), so the world geometry is built here.
 * Triangles are quads with their last vertex repeated, which the Fabric renderer and vanilla's quad pipeline draw
 * as one triangle.
 */
public final class SlopeGeometry {
	/**
	 * One face. {@code pos} holds 4 vertices (x, y, z each, in block units) wound counter-clockwise seen from outside.
	 * {@code texture} is the side of the held block whose texture the face shows; {@code internal} marks the diagonal
	 * between the two halves of a split block, which is only visible when the other half is see-through.
	 */
	public record Face(float[] pos, float nx, float ny, float nz, @Nullable Direction cull, Direction texture, int slot, boolean internal) {
	}

	/** A face of a canonical piece: a slope rising toward north, or a vertical slope filling the north-east corner. */
	private record Piece(float[][] verts, float nx, float ny, float nz, @Nullable Direction cull, Direction texture, boolean diagonal) {
	}

	private static final float S = (float) Math.sqrt(0.5);

	/** Slope rising toward north: solid where y <= 1 - z. */
	private static final List<Piece> RAMP = List.of(
			new Piece(new float[][] {{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}}, 0, -1, 0, Direction.DOWN, Direction.DOWN, false),
			new Piece(new float[][] {{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}}, 0, 0, -1, Direction.NORTH, Direction.NORTH, false),
			new Piece(new float[][] {{0, 0, 0}, {0, 0, 1}, {0, 1, 0}}, -1, 0, 0, Direction.WEST, Direction.WEST, false),
			new Piece(new float[][] {{1, 0, 0}, {1, 1, 0}, {1, 0, 1}}, 1, 0, 0, Direction.EAST, Direction.EAST, false),
			// The slope shows the held block's top, like the top of the block it replaces.
			new Piece(new float[][] {{0, 1, 0}, {0, 0, 1}, {1, 0, 1}, {1, 1, 0}}, 0, S, S, null, Direction.UP, true));

	/** Vertical slope filling the north-east corner: solid where x >= z. */
	private static final List<Piece> CORNER = List.of(
			new Piece(new float[][] {{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}}, 0, 0, -1, Direction.NORTH, Direction.NORTH, false),
			new Piece(new float[][] {{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}}, 1, 0, 0, Direction.EAST, Direction.EAST, false),
			new Piece(new float[][] {{0, 1, 0}, {1, 1, 1}, {1, 1, 0}}, 0, 1, 0, Direction.UP, Direction.UP, false),
			new Piece(new float[][] {{0, 0, 0}, {1, 0, 0}, {1, 0, 1}}, 0, -1, 0, Direction.DOWN, Direction.DOWN, false),
			new Piece(new float[][] {{0, 0, 0}, {1, 0, 1}, {1, 1, 1}, {0, 1, 0}}, -S, 0, S, null, Direction.SOUTH, true));

	private SlopeGeometry() {
	}

	public static boolean isDiagonal(BlockState state) {
		return state.getBlock() instanceof VeneerSlopeBlock || state.getBlock() instanceof VeneerSplitSlopeBlock
				|| state.getBlock() instanceof VeneerVerticalSlopeBlock || state.getBlock() instanceof VeneerSplitVerticalSlopeBlock;
	}

	/** The faces of a diagonal frame state, or null if the state isn't one. */
	public static @Nullable List<Face> faces(BlockState state) {
		List<Face> faces = new ArrayList<>();

		if (state.getBlock() instanceof VeneerSlopeBlock) {
			add(faces, RAMP, state.getValue(Slopes.FACING), state.getValue(Slopes.TOP), 0, false);
		} else if (state.getBlock() instanceof VeneerSplitSlopeBlock) {
			Direction facing = state.getValue(Slopes.FACING);
			boolean top = state.getValue(Slopes.TOP);
			add(faces, RAMP, facing, top, 0, true);
			// The other half is the opposite slope, upside down.
			add(faces, RAMP, facing.getOpposite(), !top, 1, true);
		} else if (state.getBlock() instanceof VeneerVerticalSlopeBlock) {
			add(faces, CORNER, state.getValue(Slopes.FACING), false, 0, false);
		} else if (state.getBlock() instanceof VeneerSplitVerticalSlopeBlock) {
			Direction corner = state.getValue(Slopes.FACING);
			add(faces, CORNER, corner, false, 0, true);
			add(faces, CORNER, corner.getOpposite(), false, 1, true);
		} else {
			return null;
		}

		return faces;
	}

	/** Adds a canonical piece turned to face {@code facing}, mirrored upside down first when {@code flip}. */
	private static void add(List<Face> out, List<Piece> pieces, Direction facing, boolean flip, int slot, boolean split) {
		int turns = switch (facing) {
			case EAST -> 1;
			case SOUTH -> 2;
			case WEST -> 3;
			default -> 0;
		};

		for (Piece piece : pieces) {
			float[] pos = new float[12];
			int n = piece.verts().length;

			for (int i = 0; i < 4; i++) {
				float[] v = piece.verts()[Math.min(i, n - 1)]; // triangles repeat their last vertex
				float[] t = transform(v[0], v[1], v[2], flip, turns, true);
				System.arraycopy(t, 0, pos, i * 3, 3);
			}

			float[] normal = transform(piece.nx(), piece.ny(), piece.nz(), flip, turns, false);

			if (!facesAlong(pos, normal)) {
				reverse(pos); // mirroring flips the winding
			}

			out.add(new Face(pos, normal[0], normal[1], normal[2], turn(piece.cull(), flip, turns), turn(piece.texture(), flip, turns), slot, split && piece.diagonal()));
		}
	}

	/** Mirrors (y -> 1 - y) and then turns clockwise seen from above, a quarter turn at a time (north -> east). */
	private static float[] transform(float x, float y, float z, boolean flip, int turns, boolean point) {
		if (flip) {
			y = point ? 1 - y : -y;
		}

		for (int i = 0; i < turns; i++) {
			float nx = point ? 1 - z : -z;
			z = x;
			x = nx;
		}

		return new float[] {x, y, z};
	}

	private static @Nullable Direction turn(@Nullable Direction dir, boolean flip, int turns) {
		if (dir == null) {
			return null;
		}

		if (flip && dir.getAxis() == Direction.Axis.Y) {
			dir = dir.getOpposite();
		}

		for (int i = 0; i < turns && dir.getAxis() != Direction.Axis.Y; i++) {
			dir = dir.getClockWise();
		}

		return dir;
	}

	/** Whether the quad's winding normal, as the Fabric renderer computes it, points along {@code normal}. */
	private static boolean facesAlong(float[] p, float[] normal) {
		float ax = p[6] - p[0], ay = p[7] - p[1], az = p[8] - p[2];
		float bx = p[9] - p[3], by = p[10] - p[4], bz = p[11] - p[5];
		float cx = ay * bz - az * by;
		float cy = az * bx - ax * bz;
		float cz = ax * by - ay * bx;
		return cx * normal[0] + cy * normal[1] + cz * normal[2] > 0;
	}

	/** Reverses the vertex order, keeping a repeated last vertex last. */
	private static void reverse(float[] p) {
		boolean triangle = p[6] == p[9] && p[7] == p[10] && p[8] == p[11];
		int[] order = triangle ? new int[] {2, 1, 0, 0} : new int[] {3, 2, 1, 0};
		float[] copy = p.clone();

		for (int i = 0; i < 4; i++) {
			System.arraycopy(copy, order[i] * 3, p, i * 3, 3);
		}
	}
}
