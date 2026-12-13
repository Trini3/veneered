package io.github.trini3.veneer.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;

/**
 * The bare look of a diagonal frame: the exact faces from {@link SlopeGeometry}, textured like the frame's JSON model
 * (the split blocks' second half uses the dark checkered-frame texture so the split is visible). Everything else
 * (the breaking overlay, moving pistons, particles) comes from the stepped JSON model.
 * Built once at bake time; the result is shared by every frame with this block state.
 */
public final class SlopeFrameModel implements BlockStateModel {
	/** Quad tag of the diagonal faces between the halves of a split block (see {@link SlopeGeometry.Face#internal}). */
	public static final int INTERNAL_TAG = 1;

	private final BlockStateModel json;
	/** Faces drawn for an empty frame: everything but the hidden diagonal between two halves. */
	private final Mesh outer;
	/** Every face, for {@link VeneerBlockStateModel} to repaint per slot. */
	private final Mesh all;

	private SlopeFrameModel(BlockStateModel json, Mesh outer, Mesh all) {
		this.json = json;
		this.outer = outer;
		this.all = all;
	}

	/** Wraps a diagonal frame's JSON model, or returns it unchanged if the state isn't a diagonal frame. */
	public static BlockStateModel wrap(BlockStateModel json, BlockState state) {
		List<SlopeGeometry.Face> faces = SlopeGeometry.faces(state);

		if (faces == null) {
			return json;
		}

		// Borrow the material (atlas, render layer, shading) from the JSON model's own quads.
		BakedQuad frame = null;
		BakedQuad dark = null;
		List<BlockStateModelPart> parts = new ArrayList<>();
		json.collectParts(RandomSource.create(42L), parts);

		for (BlockStateModelPart part : parts) {
			for (int d = -1; d < Direction.values().length; d++) {
				for (BakedQuad quad : part.getQuads(d < 0 ? null : Direction.values()[d])) {
					if (quad.materialInfo().sprite().contents().name().getPath().endsWith("checkered_frame_dark")) {
						dark = dark == null ? quad : dark;
					} else {
						frame = frame == null ? quad : frame;
					}
				}
			}
		}

		if (frame == null) {
			return json; // a resource pack emptied the model: nothing to borrow a texture from
		}

		MutableMesh outer = Renderer.get().mutableMesh();
		MutableMesh all = Renderer.get().mutableMesh();

		for (SlopeGeometry.Face face : faces) {
			BakedQuad source = face.slot() == 1 && dark != null ? dark : frame;
			emit(all.emitter(), face, source);

			if (!face.internal()) {
				emit(outer.emitter(), face, source);
			}
		}

		return new SlopeFrameModel(json, outer.immutableCopy(), all.immutableCopy());
	}

	private static void emit(QuadEmitter emitter, SlopeGeometry.Face face, BakedQuad source) {
		emitter.fromBakedQuad(source);
		TextureAtlasSprite sprite = source.materialInfo().sprite();
		Direction texture = face.texture();
		float[] p = face.pos();

		for (int i = 0; i < 4; i++) {
			float x = p[i * 3], y = p[i * 3 + 1], z = p[i * 3 + 2];
			emitter.pos(i, x, y, z);
			emitter.normal(i, face.nx(), face.ny(), face.nz());
			// Project onto the texture side, like vanilla's default face UVs.
			float u = Math.clamp(VeneerBlockStateModel.projU(texture, x, y, z), 0.0F, 1.0F);
			float v = Math.clamp(VeneerBlockStateModel.projV(texture, x, y, z), 0.0F, 1.0F);
			emitter.uv(i, Mth.lerp(u, sprite.getU0(), sprite.getU1()), Mth.lerp(v, sprite.getV0(), sprite.getV1()));
		}

		// cullFace also sets the nominal face, so set the texture side after it.
		emitter.cullFace(face.cull());
		emitter.nominalFace(texture);
		emitter.tintIndex(-1);
		emitter.tag(face.internal() ? INTERNAL_TAG : 0);
		emitter.emit();
	}

	/** Every face including the diagonal between split halves, tagged {@link #INTERNAL_TAG}. */
	Mesh allFaces() {
		return all;
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
		outer.outputTo(emitter);
	}

	@Override
	public @Nullable Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		return this;
	}

	@Override
	public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		return json.particleMaterial(level, pos, state);
	}

	@Override
	@BakedQuad.MaterialFlags
	public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		return json.materialFlags(level, pos, state, random);
	}

	@Override
	public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {
		json.collectParts(random, parts);
	}

	@Override
	public Material.Baked particleMaterial() {
		return json.particleMaterial();
	}

	@Override
	@BakedQuad.MaterialFlags
	public int materialFlags() {
		return json.materialFlags();
	}
}
