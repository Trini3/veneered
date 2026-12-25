package io.github.trini3.veneer.client;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;

/**
 * Draws the selection outline of diagonal frames along their real edges. Their block shapes can only be boxes (steps),
 * and vanilla would draw every step. Split blocks get their cube outline plus the diagonal between the two halves.
 * Only replaces vanilla's outline for Veneer's own diagonal frames; colour, width and render type match vanilla's.
 */
public final class SlopeOutline {
	/** Line segments per frame block state: x0, y0, z0, x1, y1, z1 each. Only touched on the render thread. */
	private static final Map<BlockState, float[]> EDGES = new IdentityHashMap<>();

	private SlopeOutline() {
	}

	static void register() {
		LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register(SlopeOutline::beforeBlockOutline);
	}

	private static boolean beforeBlockOutline(LevelSubmitContext context, BlockOutlineRenderState outline) {
		var level = Minecraft.getInstance().level;

		if (level == null) {
			return true;
		}

		BlockState state = level.getBlockState(outline.pos());

		if (!SlopeGeometry.isDiagonal(state)) {
			return true; // vanilla draws everything else
		}

		float[] edges = EDGES.computeIfAbsent(state, SlopeOutline::edges);

		// Same as vanilla's block outline (LevelRenderer.submitBlockOutline), with our edges instead of the shape's.
		PoseStack poseStack = context.poseStack();
		Vec3 camera = context.levelState().cameraRenderState.pos;
		poseStack.pushPose();
		poseStack.translate(outline.pos().getX() - camera.x, outline.pos().getY() - camera.y, outline.pos().getZ() - camera.z);
		SubmitNodeCollector collector = context.submitNodeCollector();

		if (outline.highContrast()) {
			submit(collector, poseStack, RenderTypes.lines(), 0xFF000000, 7.0F, edges);
		}

		int color = outline.highContrast() ? 0xFF57FFE1 : ARGB.black(102);
		RenderType type = outline.highContrast() ? RenderTypes.linesDepthBias()
				: context.gameRenderer().useImprovedTransparency() ? RenderTypes.linesTranslucentNoDepthWrite() : RenderTypes.linesTranslucent();
		submit(collector, poseStack, type, color, context.gameRenderer().gameRenderState().windowRenderState.appropriateLineWidth, edges);
		poseStack.popPose();
		return false;
	}

	private static void submit(SubmitNodeCollector collector, PoseStack poseStack, RenderType type, int color, float width, float[] edges) {
		collector.submitCustomGeometry(poseStack, type, (pose, consumer) -> {
			Vector3f normal = new Vector3f();

			for (int i = 0; i < edges.length; i += 6) {
				normal.set(edges[i + 3] - edges[i], edges[i + 4] - edges[i + 1], edges[i + 5] - edges[i + 2]).normalize();
				consumer.addVertex(pose, edges[i], edges[i + 1], edges[i + 2]).setColor(color).setNormal(pose, normal).setLineWidth(width);
				consumer.addVertex(pose, edges[i + 3], edges[i + 4], edges[i + 5]).setColor(color).setNormal(pose, normal).setLineWidth(width);
			}
		});
	}

	/** Every distinct edge of a diagonal frame's faces. */
	public static float[] edges(BlockState state) {
		List<SlopeGeometry.Face> faces = SlopeGeometry.faces(state);

		if (faces == null) {
			return new float[0];
		}

		List<float[]> segments = new ArrayList<>();

		for (SlopeGeometry.Face face : faces) {
			float[] p = face.pos();

			for (int i = 0; i < 4; i++) {
				int j = (i + 1) % 4;
				float[] segment = {p[i * 3], p[i * 3 + 1], p[i * 3 + 2], p[j * 3], p[j * 3 + 1], p[j * 3 + 2]};

				if (!sameEnds(segment, segment, true) && segments.stream().noneMatch(other -> sameEnds(segment, other, false))) {
					segments.add(segment);
				}
			}
		}

		float[] edges = new float[segments.size() * 6];

		for (int i = 0; i < segments.size(); i++) {
			System.arraycopy(segments.get(i), 0, edges, i * 6, 6);
		}

		return edges;
	}

	/**
	 * With {@code degenerate}, whether a segment's two ends are the same point (the repeated vertex of a triangle);
	 * otherwise whether two segments join the same two points, in either direction.
	 */
	private static boolean sameEnds(float[] a, float[] b, boolean degenerate) {
		if (degenerate) {
			return a[0] == a[3] && a[1] == a[4] && a[2] == a[5];
		}

		boolean forward = a[0] == b[0] && a[1] == b[1] && a[2] == b[2] && a[3] == b[3] && a[4] == b[4] && a[5] == b[5];
		boolean backward = a[0] == b[3] && a[1] == b[4] && a[2] == b[5] && a[3] == b[0] && a[4] == b[1] && a[5] == b[2];
		return forward || backward;
	}
}
