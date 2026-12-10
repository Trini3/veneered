package io.github.trini3.veneer.block;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import net.fabricmc.fabric.api.blockgetter.v2.RenderDataBlockEntity;

import io.github.trini3.veneer.VeneerRegistry;

public class VeneerBlockEntity extends BlockEntity implements RenderDataBlockEntity {
	private static final String[] SLOT_KEYS = {"slot0", "slot1"};

	private final @Nullable BlockState[] slots = new BlockState[2];
	private @Nullable Appearance renderData = null;
	/** Game time of a creative-mode break of this frame; its contents aren't dropped during that tick. */
	private long noDropsTick = Long.MIN_VALUE;

	public VeneerBlockEntity(BlockPos pos, BlockState state) {
		super(VeneerRegistry.VENEER_BLOCK_ENTITY, pos, state);
	}

	public @Nullable BlockState get(int slot) {
		return slots[slot];
	}

	/** The held block that takes longest to mine (unbreakable blocks count as hardest), or null when empty. */
	public @Nullable BlockState hardest(BlockGetter level, BlockPos pos) {
		BlockState best = null;
		float bestSpeed = 0;

		for (BlockState slot : slots) {
			if (slot == null) {
				continue;
			}

			float speed = slot.getDestroySpeed(level, pos);

			if (speed < 0) {
				speed = Float.MAX_VALUE;
			}

			if (best == null || speed > bestSpeed) {
				best = slot;
				bestSpeed = speed;
			}
		}

		return best;
	}

	public boolean isEmpty() {
		return slots[0] == null && slots[1] == null;
	}

	/** Changes one slot. Blocks a frame can't hold (see {@link VeneerLogic#canHold}) empty the slot instead. */
	public void set(int slot, @Nullable BlockState state) {
		if (state != null && !VeneerLogic.canHold(state)) {
			state = null;
		}

		if (slots[slot] == state) {
			return; // nothing to save or send (door halves copying an appearance they already have)
		}

		slots[slot] = state;
		updateRenderData();
		setChanged(); // also syncs light and opacity
	}

	/** Pushes the held blocks' light and opacity into the frame's block state, where the lighting engine reads them. */
	private void syncStateProperties() {
		// Only for the frame that is actually in the world, so a stale reference can never put a frame block back.
		// (Off the server thread getBlockEntity returns null, which also keeps setBlock off other threads.)
		if (level == null || level.isClientSide() || isRemoved() || level.getBlockEntity(worldPosition) != this) {
			return;
		}

		BlockState current = level.getBlockState(worldPosition);
		BlockState updated = VeneerProps.apply(current, slots);

		if (updated != current) {
			level.setBlock(worldPosition, updated, Block.UPDATE_ALL);
		}
	}

	private void updateRenderData() {
		renderData = isEmpty() ? null : new Appearance(slots[0], slots[1]);
	}

	@Override
	public @Nullable Object getRenderData() {
		return renderData;
	}

	@Override
	protected void loadAdditional(ValueInput data) {
		super.loadAdditional(data);
		BlockState oldFirst = slots[0];
		BlockState oldSecond = slots[1];

		for (int i = 0; i < slots.length; i++) {
			// A missing key is an empty slot. Saved and synced data is checked like a right-click would be.
			BlockState state = data.read(SLOT_KEYS[i], BlockState.CODEC).orElse(null);
			slots[i] = state == null || !VeneerLogic.canHold(state) ? null : state;
		}

		if (slots[0] == oldFirst && slots[1] == oldSecond) {
			return;
		}

		updateRenderData();

		// The new appearance needs the chunk section re-meshed. Frames that arrive inside a chunk packet are skipped:
		// their chunk isn't in the client's chunk cache yet and gets meshed as a whole once it is, so marking the
		// sections around every frame dirty (27 per frame) would only slow down loading dense builds.
		if (level != null && level.isClientSide() && level.getChunkSource().hasChunk(
				SectionPos.blockToSectionCoord(worldPosition.getX()), SectionPos.blockToSectionCoord(worldPosition.getZ()))) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
		}
	}

	@Override
	protected void saveAdditional(ValueOutput data) {
		super.saveAdditional(data);

		// Slot 0 is always written (as air when empty) so the client update tag is never empty and clearing a frame
		// always reaches clients. Slot 1 is only written when filled: most shapes have a single slot, and leaving it
		// out cuts what each frame adds to chunk packets by about 40%. Loading treats a missing slot as empty.
		data.store(SLOT_KEYS[0], BlockState.CODEC, slots[0] == null ? Blocks.AIR.defaultBlockState() : slots[0]);

		if (slots[1] != null) {
			data.store(SLOT_KEYS[1], BlockState.CODEC, slots[1]);
		}
	}

	@Override
	public void setChanged() {
		super.setChanged();

		if (level instanceof ServerLevel serverLevel) {
			serverLevel.getChunkSource().blockChanged(worldPosition);
			// /setblock and /data, structure blocks and block items carrying frame data (creative pick-block copies)
			// load the data and then call setChanged, so light and opacity are synced here and not only in set().
			syncStateProperties();
		}
	}

	/** Called when a creative player starts breaking this frame, so it is removed without dropping its contents. */
	public void skipDropsThisTick() {
		if (level != null) {
			noDropsTick = level.getGameTime();
		}
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);

		// Both door halves store the appearance; only the lower half gives the blocks back.
		if (state.hasProperty(DoorBlock.HALF) && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
			return;
		}

		if (level != null && !level.isClientSide() && level.getGameTime() != noDropsTick) {
			for (BlockState slot : slots) {
				if (slot != null) {
					Block.popResource(level, pos, new ItemStack(slot.getBlock()));
				}
			}
		}
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveCustomOnly(registries);
	}
}
