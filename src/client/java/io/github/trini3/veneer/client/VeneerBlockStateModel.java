package io.github.trini3.veneer.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import org.joml.Vector3fc;

import it.unimi.dsi.fastutil.ints.IntArrayList;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.blockgetter.v2.FabricBlockGetter;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BlockTintsFactory;

import io.github.trini3.veneer.block.Appearance;
import io.github.trini3.veneer.block.VeneerHolder;

/**
 * Renders a frame. The frame's own model supplies the shape (stairs, door, slab...). When the frame holds an
 * appearance, every face of that shape is repainted with the matching face of the held block: same texture,
 * same tint, same render layer, with UVs projected from the face's position so textures line up across blocks.
 *
 * <p>The frame's faces are split by appearance slot once per block state. Each slot's repainted faces are cached per
 * held model (exact parts, so per random variant) and reused by every frame showing the same thing; only the tint is
 * applied per block. Caching per slot instead of per combination keeps two-tone frames cheap: a stone/grass double
 * slab needs 4 + 4 cached meshes for all their variants, not 4 x 4.
 *
 * <p>Split diagonal frames also have faces between their two halves. Those are kept apart and only drawn when the
 * other half holds something see-through (glass, leaves), so a solid split block costs no more than a full block.
 */
public final class VeneerBlockStateModel implements BlockStateModel {
	private static final float INSET = 0.001F;
	private static final int SLOTS = 2;
	/** Index in {@link #slotFaces} of the faces that are never repainted ({@link VeneerHolder#FIXED}). */
	private static final int FIXED_FACES = SLOTS * 2;
	/** Repainted slot meshes kept per frame block state (young generation; see {@link RecentCache}). */
	private static final int CACHE_CAPACITY = 128;

	private final BlockStateModel frame;
	private final VeneerHolder holder;
	/** The block state this model was baked for; its geometry and slot layout are computed for this state. */
	private final BlockState frameState;
	/**
	 * The frame's own quads, split by the slot each face belongs to: [slot 0, slot 1, slot 0's faces against slot 1,
	 * slot 1's faces against slot 0, faces never repainted]. Built on first use.
	 */
	private volatile Mesh @Nullable [] slotFaces;
	/** Created on first use: most frame states never render with contents. */
	private volatile @Nullable RecentCache<PartsKey, Repainted> repaints;

	public VeneerBlockStateModel(BlockStateModel frame, VeneerHolder holder, BlockState frameState) {
		this.frame = frame;
		this.holder = holder;
		this.frameState = frameState;
	}

	/**
	 * A slot and exactly which held model parts it shows. Parts are compared by identity: they are baked once per
	 * resource reload and shared by every block using them, and this doesn't rely on modded parts' equals/hashCode.
	 */
	private static final class PartsKey {
		private final int slot;
		private final List<BlockStateModelPart> parts;
		private final int hash;

		PartsKey(int slot, List<BlockStateModelPart> parts) {
			this.slot = slot;
			this.parts = parts;
			int hash = slot;

			for (int i = 0; i < parts.size(); i++) {
				hash = 31 * hash + System.identityHashCode(parts.get(i));
			}

			this.hash = hash;
		}

		@Override
		public int hashCode() {
			return hash;
		}

		@Override
		public boolean equals(Object o) {
			if (!(o instanceof PartsKey other) || other.hash != hash || other.slot != slot || other.parts.size() != parts.size()) {
				return false;
			}

			for (int i = 0; i < parts.size(); i++) {
				if (other.parts.get(i) != parts.get(i)) {
					return false;
				}
			}

			return true;
		}
	}

	/** One slot's faces repainted with a held model. Tinted quads carry their tint index + 1 as the quad tag. */
	private record Repainted(Mesh mesh, boolean tinted) {
	}

	private static @Nullable Appearance appearance(BlockAndTintGetter level, BlockPos pos) {
		return ((FabricBlockGetter) level).getBlockEntityRenderData(pos) instanceof Appearance appearance ? appearance : null;
	}

	private static BlockStateModel modelOf(BlockState state) {
		return Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
		Appearance appearance = appearance(level, pos);

		if (appearance == null) {
			frame.emitQuads(emitter, level, pos, state, random, cullTest);
			return;
		}

		Mesh[] faces = slotFaces(level, pos, random);

		// faces[slot] are a slot's faces; faces[SLOTS + slot] its faces against the other half (split diagonals);
		// faces[FIXED_FACES] the faces that are never repainted (a window's glass).
		for (int index = 0; index < faces.length; index++) {
			Mesh bare = faces[index];

			if (bare.size() == 0) {
				continue; // most shapes only have slot 0
			}

			if (index == FIXED_FACES) {
				bare.outputTo(emitter);
				continue;
			}

			int slot = index % SLOTS;
			BlockState held = appearance.get(slot);

			if (index >= SLOTS) {
				BlockState other = appearance.get(1 - slot);

				if (other == null || other.canOcclude()) {
					continue; // hidden behind the other half (an empty half shows the opaque bare frame)
				}
			}

			if (held == null) {
				bare.outputTo(emitter); // this half is still empty: show the bare frame
				continue;
			}

			Repainted repainted = repainted(index, bare, held, pos, random);
			boolean opaqueLeaves = ModelBlockRenderer.forceOpaque(Minecraft.getInstance().options.cutoutLeaves().get(), held);

			if (!repainted.tinted() && !opaqueLeaves) {
				repainted.mesh().outputTo(emitter);
				continue;
			}

			emitter.pushTransform(new HeldQuadTransform(held, level, pos, cullTest, opaqueLeaves));

			try {
				repainted.mesh().outputTo(emitter);
			} finally {
				emitter.popTransform();
			}
		}
	}

	/** The frame's geometry never changes for its block state, so capture it once with no culling applied. */
	private Mesh[] slotFaces(BlockAndTintGetter level, BlockPos pos, RandomSource random) {
		Mesh[] faces = slotFaces;

		if (faces == null) {
			Mesh all;

			if (frame instanceof SlopeFrameModel slope) {
				all = slope.allFaces(); // includes the diagonal between split halves, which emitQuads leaves out
			} else {
				MutableMesh captured = Renderer.get().mutableMesh();
				frame.emitQuads(captured.emitter(), level, pos, frameState, random, face -> false);
				all = captured.immutableCopy();
			}

			MutableMesh[] split = new MutableMesh[FIXED_FACES + 1];

			for (int i = 0; i < split.length; i++) {
				split[i] = Renderer.get().mutableMesh();
			}

			all.forEach(quad -> {
				// Nudge the face's center inside along its normal (diagonal faces too) to find its slot.
				Vector3fc normal = quad.faceNormal();
				int slot = holder.slotForPoint(frameState,
						centerX(quad) - normal.x() * 0.01F,
						centerY(quad) - normal.y() * 0.01F,
						centerZ(quad) - normal.z() * 0.01F);
				int index = slot == VeneerHolder.FIXED ? FIXED_FACES
						: quad.tag() == SlopeFrameModel.INTERNAL_TAG ? SLOTS + (slot == 1 ? 1 : 0)
						: slot == 1 ? 1 : 0;
				split[index].emitter().copyFrom(quad).emit();
			});

			faces = new Mesh[split.length];

			for (int i = 0; i < split.length; i++) {
				faces[i] = split[i].immutableCopy();
			}

			slotFaces = faces;
		}

		return faces;
	}

	private Repainted repainted(int slot, Mesh bare, BlockState held, BlockPos pos, RandomSource random) {
		// Seed the way vanilla seeds the held block at this position, so each slot shows the same random variant
		// (rotated grass, mirrored stone) as the real block would, whatever the other slot holds.
		random.setSeed(held.getSeed(pos));
		List<BlockStateModelPart> parts = new ArrayList<>(1);
		modelOf(held).collectParts(random, parts);
		PartsKey key = new PartsKey(slot, parts);
		RecentCache<PartsKey, Repainted> cache = repaints;

		if (cache == null) {
			repaints = cache = new RecentCache<>(CACHE_CAPACITY);
		}

		Repainted repainted = cache.get(key);

		if (repainted == null) {
			repainted = repaint(bare, parts);
			cache.put(key, repainted);
		}

		return repainted;
	}

	/** Repaints one slot's frame faces with the held model's matching faces. */
	private static Repainted repaint(Mesh bare, List<BlockStateModelPart> parts) {
		MutableMesh mesh = Renderer.get().mutableMesh();
		QuadEmitter emitter = mesh.emitter();
		boolean[] tinted = {false};

		bare.forEach(quad -> {
			Direction face = textureFace(quad);
			boolean emitted = false;

			for (BlockStateModelPart part : parts) {
				for (BakedQuad heldQuad : part.getQuads(face)) {
					tinted[0] |= emitRepainted(emitter, quad, face, heldQuad);
					emitted = true;
				}

				for (BakedQuad heldQuad : part.getQuads(null)) {
					if (heldQuad.direction() == face) {
						tinted[0] |= emitRepainted(emitter, quad, face, heldQuad);
						emitted = true;
					}
				}
			}

			if (!emitted) {
				// The held model has nothing on this side (or no parts at all): keep the bare frame face.
				emitter.copyFrom(quad);
				emitter.emit();
			}
		});

		return new Repainted(mesh.immutableCopy(), tinted[0]);
	}

	/** Emits {@code source} reshaped onto {@code shape}. Returns whether the quad needs the held block's tint. */
	private static boolean emitRepainted(QuadEmitter emitter, QuadView shape, Direction face, BakedQuad source) {
		// Start from the held block's quad to inherit its material (render layer, atlas, emissive, shading)...
		emitter.fromBakedQuad(source);

		// ...then take the frame's geometry.
		for (int i = 0; i < 4; i++) {
			emitter.pos(i, shape.x(i), shape.y(i), shape.z(i));

			if (shape.hasNormal(i)) {
				emitter.normal(i, shape.normalX(i), shape.normalY(i), shape.normalZ(i));
			}
		}

		emitter.cullFace(shape.cullFace());
		emitter.nominalFace(shape.nominalFace());

		// Project each vertex onto the face (like vanilla's default face UVs) so textures line up across blocks...
		float minU = Float.MAX_VALUE;
		float minV = Float.MAX_VALUE;

		for (int i = 0; i < 4; i++) {
			minU = Math.min(minU, projU(face, shape.x(i), shape.y(i), shape.z(i)));
			minV = Math.min(minV, projV(face, shape.x(i), shape.y(i), shape.z(i)));
		}

		// ...shifting faces that sit outside the block (e.g. lowered fence gates) back into the 0..1 range...
		float shiftU = Mth.floor(minU + INSET);
		float shiftV = Mth.floor(minV + INSET);

		// ...then map through the held quad's own projected-position -> texture mapping. This keeps the held
		// block's texture rotation and flips (a sideways log's bark runs sideways) and any sub-region it uses.
		Vector3fc p0 = source.position0();
		Vector3fc p1 = source.position1();
		Vector3fc p2 = source.position2();
		float a0 = projU(face, p0.x(), p0.y(), p0.z()), b0 = projV(face, p0.x(), p0.y(), p0.z());
		float da1 = projU(face, p1.x(), p1.y(), p1.z()) - a0, db1 = projV(face, p1.x(), p1.y(), p1.z()) - b0;
		float da2 = projU(face, p2.x(), p2.y(), p2.z()) - a0, db2 = projV(face, p2.x(), p2.y(), p2.z()) - b0;
		float det = da1 * db2 - da2 * db1;
		long t0 = source.packedUV0(), t1 = source.packedUV1(), t2 = source.packedUV2();
		float u0 = UVPair.unpackU(t0), v0 = UVPair.unpackV(t0);
		TextureAtlasSprite sprite = source.materialInfo().sprite();
		float minSpriteU = Math.min(sprite.getU0(), sprite.getU1()), maxSpriteU = Math.max(sprite.getU0(), sprite.getU1());
		float minSpriteV = Math.min(sprite.getV0(), sprite.getV1()), maxSpriteV = Math.max(sprite.getV0(), sprite.getV1());
		boolean affine = Math.abs(det) > 1e-6F;
		float du1 = UVPair.unpackU(t1) - u0, dv1 = UVPair.unpackV(t1) - v0;
		float du2 = UVPair.unpackU(t2) - u0, dv2 = UVPair.unpackV(t2) - v0;

		for (int i = 0; i < 4; i++) {
			float pu = Math.clamp(projU(face, shape.x(i), shape.y(i), shape.z(i)) - shiftU, 0.0F, 1.0F);
			float pv = Math.clamp(projV(face, shape.x(i), shape.y(i), shape.z(i)) - shiftV, 0.0F, 1.0F);
			float u;
			float v;

			if (affine) {
				// Solve (pu, pv) - P0 = s * (P1 - P0) + t * (P2 - P0), then apply the same s, t to the UVs.
				float da = pu - a0;
				float db = pv - b0;
				float s1 = (da * db2 - da2 * db) / det;
				float s2 = (da1 * db - da * db1) / det;
				u = u0 + s1 * du1 + s2 * du2;
				v = v0 + s1 * dv1 + s2 * dv2;
			} else {
				u = Mth.lerp(pu, sprite.getU0(), sprite.getU1());
				v = Mth.lerp(pv, sprite.getV0(), sprite.getV1());
			}

			emitter.uv(i, Math.clamp(u, minSpriteU, maxSpriteU), Math.clamp(v, minSpriteV, maxSpriteV));
		}

		// The renderer would tint using the frame's block colors. Tag the quad instead, so the held block's tint
		// (grass, leaves) can be applied per position when the cached quad is emitted (see HeldQuadTransform).
		int tintIndex = source.materialInfo().tintIndex();
		boolean tinted = tintIndex >= 0;
		emitter.tintIndex(-1);
		emitter.tag(tinted ? tintIndex + 1 : 0);
		emitter.emit();
		return tinted;
	}

	/**
	 * Applied while a slot's cached quads are emitted: gives tagged quads the held block's tint at this position (each
	 * colour computed at most once per block) and renders leaves opaque when the Cutout Leaves option is off, as
	 * vanilla does for real leaves. Faces about to be culled are dropped first so they skip the colour work.
	 */
	private static final class HeldQuadTransform implements QuadTransform {
		private static final int UNKNOWN = Integer.MIN_VALUE; // never a result: every colour has alpha 0xFF

		private final BlockState held;
		private final BlockAndTintGetter level;
		private final BlockPos pos;
		private final Predicate<@Nullable Direction> cullTest;
		private final boolean opaque;
		private int[] colors = new int[0];
		private @Nullable IntArrayList factoryColors;

		HeldQuadTransform(BlockState held, BlockAndTintGetter level, BlockPos pos, Predicate<@Nullable Direction> cullTest, boolean opaque) {
			this.held = held;
			this.level = level;
			this.pos = pos;
			this.cullTest = cullTest;
			this.opaque = opaque;
		}

		@Override
		public boolean transform(MutableQuadView quad) {
			Direction cull = quad.cullFace();

			if (cull != null && cullTest.test(cull)) {
				return false;
			}

			int tag = quad.tag();

			if (tag != 0) {
				quad.multiplyColor(color(tag - 1));
				quad.tag(0);
			}

			if (opaque) {
				quad.chunkLayer(ChunkSectionLayer.SOLID);
			}

			return true;
		}

		private int color(int tintIndex) {
			if (tintIndex >= colors.length) {
				int oldLength = colors.length;
				colors = Arrays.copyOf(colors, tintIndex + 1);
				Arrays.fill(colors, oldLength, colors.length, UNKNOWN);
			}

			if (colors[tintIndex] == UNKNOWN) {
				colors[tintIndex] = computeColor(tintIndex);
			}

			return colors[tintIndex];
		}

		/** Same lookup order as Fabric's renderer: vanilla tint sources first, then Fabric's tint factory for the block. */
		private int computeColor(int tintIndex) {
			List<BlockTintSource> sources = Minecraft.getInstance().getBlockColors().getTintSources(held);

			if (!sources.isEmpty()) {
				BlockTintSource source = tintIndex < sources.size() ? sources.get(tintIndex) : null;
				return source == null ? -1 : 0xFF000000 | source.colorInWorld(held, level, pos);
			}

			if (factoryColors == null) {
				factoryColors = new IntArrayList();
				BlockTintsFactory factory = BlockColorRegistry.getFactory(held);

				if (factory != null) {
					factory.collect(held, level, pos, factoryColors);
				}
			}

			return tintIndex < factoryColors.size() ? 0xFF000000 | factoryColors.getInt(tintIndex) : -1;
		}
	}

	/**
	 * The side of the held block whose texture a frame face shows: its nominal face (diagonal frames set it, e.g. the
	 * top for a slope), otherwise the side it faces.
	 */
	private static Direction textureFace(QuadView quad) {
		Direction nominal = quad.nominalFace();
		return nominal != null ? nominal : quad.lightFace();
	}

	static float projU(Direction face, float x, float y, float z) {
		return switch (face) {
			case DOWN, UP, SOUTH -> x;
			case NORTH -> 1 - x;
			case WEST -> z;
			case EAST -> 1 - z;
		};
	}

	static float projV(Direction face, float x, float y, float z) {
		return switch (face) {
			case DOWN -> 1 - z;
			case UP -> z;
			default -> 1 - y;
		};
	}

	private static float centerX(QuadView quad) {
		return (quad.x(0) + quad.x(1) + quad.x(2) + quad.x(3)) * 0.25F;
	}

	private static float centerY(QuadView quad) {
		return (quad.y(0) + quad.y(1) + quad.y(2) + quad.y(3)) * 0.25F;
	}

	private static float centerZ(QuadView quad) {
		return (quad.z(0) + quad.z(1) + quad.z(2) + quad.z(3)) * 0.25F;
	}

	@Override
	public @Nullable Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		// The output depends on block entity data and, for tinted contents, on biome colours at this position.
		return null;
	}

	@Override
	public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		Appearance appearance = appearance(level, pos);

		if (appearance != null) {
			BlockState held = appearance.primary() != null ? appearance.primary() : appearance.secondary();

			if (held != null) {
				return modelOf(held).particleMaterial(level, pos, held);
			}
		}

		return frame.particleMaterial(level, pos, state);
	}

	@Override
	@BakedQuad.MaterialFlags
	public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		@BakedQuad.MaterialFlags int flags = frame.materialFlags(level, pos, state, random);
		Appearance appearance = appearance(level, pos);

		if (appearance != null) {
			for (int slot = 0; slot < SLOTS; slot++) {
				BlockState held = appearance.get(slot);

				if (held != null) {
					random.setSeed(held.getSeed(pos)); // the same variant emitQuads picks
					flags |= modelOf(held).materialFlags(level, pos, held, random);
				}
			}
		}

		return flags;
	}

	@Override
	public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {
		// Used where the renderer API isn't (block breaking overlay, moving pistons): show the bare frame shape.
		frame.collectParts(random, parts);
	}

	@Override
	public Material.Baked particleMaterial() {
		return frame.particleMaterial();
	}

	@Override
	@BakedQuad.MaterialFlags
	public int materialFlags() {
		// A frame can hold anything, including translucent and animated blocks.
		return frame.materialFlags() | BakedQuad.FLAG_ANIMATED | BakedQuad.FLAG_TRANSLUCENT;
	}
}
