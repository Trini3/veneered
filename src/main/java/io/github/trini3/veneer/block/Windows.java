package io.github.trini3.veneer.block;

import net.minecraft.core.Direction;

/**
 * Which faces of a window, window pane or framed glass are frame (repainted with the held block) and which are glass
 * (never repainted). The frame is a 2-pixel border around each block's glass; grid versions add a 2-pixel + through
 * the middle.
 */
final class Windows {
	private static final float BORDER = 2 / 16F;
	private static final float BAR_MIN = 7 / 16F;
	private static final float BAR_MAX = 9 / 16F;

	private Windows() {
	}

	/**
	 * Flat window ({@link VeneerWindowBlock}): every face of the cube is a window, so a point is placed on the face it's
	 * nearest to and is frame if it's in that face's border (or, for grids, on its +).
	 */
	static int flatSlot(boolean grid, float x, float y, float z) {
		float dx = Math.min(x, 1 - x);
		float dy = Math.min(y, 1 - y);
		float dz = Math.min(z, 1 - z);
		boolean frame = dz <= dx && dz <= dy ? isFrame(x, y, grid)
				: dx <= dy ? isFrame(z, y, grid)
				: isFrame(x, z, grid);
		return frame ? 0 : VeneerHolder.FIXED;
	}

	/**
	 * Framed glass ({@link VeneerFramedGlassBlock}) looked through along {@code axis}: a point is frame if it's in the
	 * border around the opening (or, for grids, on the +).
	 */
	static int insetSlot(Direction.Axis axis, boolean grid, float x, float y, float z) {
		// u, v: the two coordinates across the window opening.
		float u = axis == Direction.Axis.X ? z : x;
		float v = axis == Direction.Axis.Y ? z : y;
		return isFrame(u, v, grid) ? 0 : VeneerHolder.FIXED;
	}

	/**
	 * Window pane: frame along the top and bottom and along each block edge the pane reaches, glass elsewhere. Grids
	 * add a bar across the middle height and make the centre post frame, which gives the vertical bar.
	 */
	static int paneSlot(boolean grid, float x, float y, float z) {
		boolean frame = y < BORDER || y > 1 - BORDER
				|| x < BORDER || x > 1 - BORDER || z < BORDER || z > 1 - BORDER
				|| grid && (y > BAR_MIN && y < BAR_MAX || x > BAR_MIN && x < BAR_MAX && z > BAR_MIN && z < BAR_MAX);
		return frame ? 0 : VeneerHolder.FIXED;
	}

	private static boolean isFrame(float u, float v, boolean grid) {
		if (u < BORDER || u > 1 - BORDER || v < BORDER || v > 1 - BORDER) {
			return true;
		}

		return grid && (u > BAR_MIN && u < BAR_MAX || v > BAR_MIN && v < BAR_MAX);
	}
}
