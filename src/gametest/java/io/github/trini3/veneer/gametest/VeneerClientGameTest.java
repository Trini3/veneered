package io.github.trini3.veneer.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.TagValueInput;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import io.github.trini3.veneer.VeneerRegistry;
import io.github.trini3.veneer.block.Appearance;
import io.github.trini3.veneer.block.VeneerBlockEntity;
import io.github.trini3.veneer.block.VeneerPanelBlock;
import io.github.trini3.veneer.block.Checker;
import io.github.trini3.veneer.block.VeneerHalfCheckeredBlock;
import io.github.trini3.veneer.block.VeneerProps;
import io.github.trini3.veneer.block.Slopes;
import io.github.trini3.veneer.block.VeneerHolder;
import io.github.trini3.veneer.block.VeneerFramedGlassBlock;
import io.github.trini3.veneer.block.VeneerWindowPaneBlock;
import io.github.trini3.veneer.client.SlopeGeometry;

/**
 * Places every frame shape, fills them (some through real right-click input, the rest directly), checks the
 * block entity data reaches the client, and takes screenshots of the result.
 */
public class VeneerClientGameTest implements FabricClientGameTest {
	private static final int Y = -60; // superflat surface is at y=-61

	@Override
	public void runTest(ClientGameTestContext context) {
		if (VeneerStressGameTest.ENABLED) {
			return; // stress runs measure performance only
		}

		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getConnection().waitForChunksRender();

			// --- 0. Every Veneer recipe file loaded (a bad one can stop worlds from loading, or be skipped) ---
			sp.getServer().runOnServer(server -> {
				long files = server.getResourceManager().listResources("recipe", id -> id.getNamespace().equals("veneer") && id.getPath().endsWith(".json")).size();
				long loaded = server.getRecipeManager().getRecipes().stream().filter(r -> r.id().identifier().getNamespace().equals("veneer")).count();

				if (files == 0 || loaded != files) {
					throw new AssertionError("Loaded " + loaded + " Veneer recipes out of " + files + " recipe files");
				}

				// No two crafting recipes (Veneer's or vanilla's) may match the same grid as a Veneer recipe.
				var level = server.overworld();
				var crafting = server.getRecipeManager().getRecipes().stream()
						.filter(r -> r.value() instanceof net.minecraft.world.item.crafting.CraftingRecipe).toList();
				List<String> conflicts = new java.util.ArrayList<>();

				for (var holder : crafting) {
					if (!holder.id().identifier().getNamespace().equals("veneer")) {
						continue;
					}

					net.minecraft.world.item.crafting.CraftingInput input;

					if (holder.value() instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped) {
						List<ItemStack> grid = shaped.getIngredients().stream()
								.map(slot -> slot.map(ing -> new ItemStack(ing.items().findFirst().orElseThrow().value())).orElse(ItemStack.EMPTY))
								.toList();
						input = net.minecraft.world.item.crafting.CraftingInput.of(shaped.getWidth(), shaped.getHeight(), grid);
					} else {
						List<ItemStack> items = holder.value().placementInfo().ingredients().stream()
								.map(ing -> new ItemStack(ing.items().findFirst().orElseThrow().value())).toList();
						input = net.minecraft.world.item.crafting.CraftingInput.of(items.size(), 1, items);
					}

					@SuppressWarnings("unchecked")
					List<String> matching = crafting.stream()
							.filter(other -> ((net.minecraft.world.item.crafting.Recipe<net.minecraft.world.item.crafting.CraftingInput>) other.value()).matches(input, level))
							.map(other -> other.id().identifier().toString()).toList();

					if (matching.size() != 1) {
						conflicts.add(holder.id().identifier() + " -> " + matching);
					}
				}

				if (!conflicts.isEmpty()) {
					throw new AssertionError("Crafting recipe conflicts: " + conflicts);
				}
			});
			sp.getServer().runCommand("gamemode creative @a");
			sp.getServer().runCommand("time set noon");
			sp.getServer().runCommand("gamerule advance_time false");

			// --- 1. Real right-click with a dirt item on a frame block ---
			BlockPos clickPos = new BlockPos(0, Y, 3);
			sp.getServer().runCommand("tp @a 0.5 %d 0.5 0 0".formatted(Y));
			setBlock(sp, clickPos, VeneerRegistry.FRAME_BLOCK.defaultBlockState());
			context.waitFor(client -> client.level.getBlockState(clickPos).is(VeneerRegistry.FRAME_BLOCK));
			sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT)));
			context.waitTicks(2);
			context.getInput().lookAt(clickPos);
			context.waitTick();
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			assertSlot(sp, clickPos, 0, Blocks.DIRT);
			context.waitFor(client -> client.level.getBlockEntity(clickPos) instanceof VeneerBlockEntity be && be.getRenderData() instanceof Appearance a && a.primary() != null && a.primary().is(Blocks.DIRT), 100);

			// Sneak + empty hand takes it back out.
			sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
			context.waitTicks(2);
			context.getInput().holdShift();
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			context.getInput().releaseShift();
			assertSlot(sp, clickPos, 0, null);
			context.waitFor(client -> client.level.getBlockEntity(clickPos) instanceof VeneerBlockEntity be && be.getRenderData() == null, 100);

			// Directional blocks keep the orientation they'd get when placed: clicking the north face with a log
			// gives a north-south (Z axis) log.
			sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_LOG)));
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			sp.getServer().runOnServer(server -> {
				if (!(sp.getConnection().getServerLevel().getBlockEntity(clickPos) instanceof VeneerBlockEntity be)
						|| be.get(0) == null || !be.get(0).is(Blocks.OAK_LOG)
						|| be.get(0).getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) != Direction.Axis.Z) {
					throw new AssertionError("Expected a Z-axis oak log in the frame");
				}
			});
			setBlock(sp, clickPos, Blocks.AIR.defaultBlockState());

			// Corner blocks point their small quarter at the player: standing north-west of it gives the NW quarter.
			sp.getServer().runCommand("tp @a 0.2 %d 0.5 0 60".formatted(Y));
			sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VeneerRegistry.FRAME_CORNER)));
			context.waitTicks(5);
			BlockPos cornerPos = new BlockPos(0, Y, 2);
			context.getInput().lookAt(cornerPos.below());
			context.waitTick();
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			sp.getServer().runOnServer(server -> {
				BlockState placed = sp.getConnection().getServerLevel().getBlockState(cornerPos);

				if (!placed.is(VeneerRegistry.FRAME_CORNER) || placed.getValue(io.github.trini3.veneer.block.VeneerCornerBlock.FACING) != Direction.WEST) {
					throw new AssertionError("Expected a corner block with its quarter to the north-west, got " + placed);
				}
			});
			setBlock(sp, cornerPos, Blocks.AIR.defaultBlockState());

			// Eighth blocks go in the corner you click: aim at the north-west quarter of the floor in front.
			sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VeneerRegistry.FRAME_EIGHTH)));
			context.waitTicks(5);
			{
				double dx = 0.25 - 0.2;
				double dy = -1.62;
				double dz = 2.25 - 0.5;
				float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
				float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
				context.getInput().lookAt(yaw, pitch);
			}
			context.waitTick();
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			sp.getServer().runOnServer(server -> {
				BlockState placed = sp.getConnection().getServerLevel().getBlockState(cornerPos);

				if (!placed.is(VeneerRegistry.FRAME_EIGHTH) || placed.getValue(io.github.trini3.veneer.block.VeneerEighthBlock.FACING) != Direction.WEST
						|| placed.getValue(io.github.trini3.veneer.block.VeneerEighthBlock.TOP)) {
					throw new AssertionError("Expected a bottom eighth block in the north-west corner, got " + placed);
				}
			});
			setBlock(sp, cornerPos, Blocks.AIR.defaultBlockState());

			// Half-checkered blocks put their checkered half on the clicked face: up on a floor, down on a ceiling.
			sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VeneerRegistry.HALF_CHECKERED_FRAME_BLOCK)));
			context.waitTicks(5);
			context.getInput().lookAt(cornerPos.below());
			context.waitTick();
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			BlockPos ceilingPos = cornerPos.above(2);
			setBlock(sp, ceilingPos, Blocks.STONE.defaultBlockState());
			context.waitFor(client -> client.level.getBlockState(ceilingPos).is(Blocks.STONE));
			{
				// Aim at the middle of the stone's bottom face.
				double dx = 0.5 - 0.2;
				double dy = 2.0 - 1.62;
				double dz = 2.5 - 0.5;
				float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
				float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
				context.getInput().lookAt(yaw, pitch);
			}
			context.waitTick();
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();
				BlockState floor = level.getBlockState(cornerPos);
				BlockState ceiling = level.getBlockState(cornerPos.above());

				if (!floor.is(VeneerRegistry.HALF_CHECKERED_FRAME_BLOCK) || floor.getValue(VeneerHalfCheckeredBlock.FACING) != Direction.UP
						|| !ceiling.is(VeneerRegistry.HALF_CHECKERED_FRAME_BLOCK) || ceiling.getValue(VeneerHalfCheckeredBlock.FACING) != Direction.DOWN) {
					throw new AssertionError("Expected half-checkered blocks facing up (floor) and down (ceiling), got " + floor + " and " + ceiling);
				}
			});
			setBlock(sp, cornerPos, Blocks.AIR.defaultBlockState());
			setBlock(sp, cornerPos.above(), Blocks.AIR.defaultBlockState());
			setBlock(sp, ceilingPos, Blocks.AIR.defaultBlockState());

			// --- 2. Showcase row: every shape, filled directly ---
			BlockState slabDouble = VeneerRegistry.FRAME_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE);
			BlockState panelDouble = VeneerRegistry.FRAME_PANEL.defaultBlockState().setValue(VeneerPanelBlock.FACING, Direction.SOUTH).setValue(VeneerPanelBlock.DOUBLE, true);

			record Entry(BlockState frame, Block a, Block b) { }
			List<Entry> row = List.of(
					new Entry(VeneerRegistry.FRAME_BLOCK.defaultBlockState(), Blocks.GRASS_BLOCK, null),
					new Entry(VeneerRegistry.FRAME_SLAB.defaultBlockState(), Blocks.STONE_BRICKS, null),
					new Entry(slabDouble, Blocks.COBBLESTONE, Blocks.OAK_PLANKS),
					new Entry(panelDouble, Blocks.BRICKS, Blocks.QUARTZ_BLOCK),
					new Entry(VeneerRegistry.FRAME_STAIRS.defaultBlockState(), Blocks.MOSSY_COBBLESTONE, null),
					new Entry(VeneerRegistry.FRAME_WALL.defaultBlockState(), Blocks.GRASS_BLOCK, null),
					new Entry(VeneerRegistry.FRAME_FENCE.defaultBlockState(), Blocks.BIRCH_LOG, null),
					new Entry(VeneerRegistry.FRAME_FENCE_GATE.defaultBlockState(), Blocks.DIAMOND_BLOCK, null),
					new Entry(VeneerRegistry.FRAME_TRAPDOOR.defaultBlockState(), Blocks.OAK_LEAVES, null),
					new Entry(VeneerRegistry.FRAME_PRESSURE_PLATE.defaultBlockState(), Blocks.GOLD_BLOCK, null),
					new Entry(VeneerRegistry.FRAME_BLOCK.defaultBlockState(), null, null) // empty frame for comparison
			);

			for (int i = 0; i < row.size(); i++) {
				Entry e = row.get(i);
				BlockPos pos = new BlockPos(i * 2 - 10, Y, 4);
				setBlock(sp, pos, e.frame());
				fill(sp, pos, e.a(), e.b());
			}

			// A dirt door, placed via its item so both halves exist.
			BlockPos doorPos = new BlockPos(12, Y, 4);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();
				BlockState lower = VeneerRegistry.FRAME_DOOR.defaultBlockState();
				// Flag 2 = update clients only, so the half-placed door isn't removed by shape updates.
				level.setBlock(doorPos, lower, Block.UPDATE_CLIENTS);
				level.setBlock(doorPos.above(), lower.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
			});
			context.waitTicks(2);
			fill(sp, doorPos, Blocks.DIRT, null);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();
				((io.github.trini3.veneer.block.VeneerHolder) VeneerRegistry.FRAME_DOOR).onAppearanceChanged(level, doorPos, level.getBlockState(doorPos), 0);
			});
			assertSlot(sp, doorPos.above(), 0, Blocks.DIRT);

			// Look at the row from behind and above.
			sp.getServer().runCommand("tp @a 1.0 %d -4.0 0 25".formatted(Y + 4));
			context.waitTicks(10);
			sp.getConnection().waitForChunksRender();
			context.waitTicks(10);
			context.takeScreenshot("veneer_row_front");

			sp.getServer().runCommand("tp @a 1.0 %d 12.0 180 25".formatted(Y + 4));
			context.waitTicks(10);
			sp.getConnection().waitForChunksRender();
			context.waitTicks(10);
			context.takeScreenshot("veneer_row_back");

			// Close-ups of the left and right halves of the row.
			for (int[] shot : new int[][] {{-5, 0}, {7, 1}}) {
				sp.getServer().runCommand("tp @a %d.5 %d 0.5 0 30".formatted(shot[0], Y + 2));
				context.waitTicks(10);
				sp.getConnection().waitForChunksRender();
				context.waitTicks(10);
				context.takeScreenshot("veneer_closeup_" + shot[1]);
			}

			// --- 3. Breaking a filled frame drops its contents ---
			BlockPos breakPos = new BlockPos(-10, Y, 4);
			sp.getServer().runCommand("gamemode survival @a");
			sp.getServer().runCommand("setblock -10 %d 4 minecraft:air destroy".formatted(Y));
			context.waitTicks(5);
			int grass = sp.getServer().computeOnServer(server -> sp.getConnection().getServerLevel()
					.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(breakPos).inflate(2))
					.stream().filter(it -> it.getItem().is(Items.GRASS_BLOCK)).mapToInt(it -> it.getItem().getCount()).sum());

			int frames = sp.getServer().computeOnServer(server -> sp.getConnection().getServerLevel()
					.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(breakPos).inflate(2))
					.stream().filter(it -> it.getItem().is(VeneerRegistry.FRAME_BLOCK.asItem())).mapToInt(it -> it.getItem().getCount()).sum());

			if (grass != 1 || frames != 1) {
				throw new AssertionError("Expected the broken frame to drop 1 grass block and 1 frame, got " + grass + " and " + frames);
			}

			// --- 3b. Breaking a filled frame in creative drops nothing (a real left-click) ---
			BlockPos creativePos = new BlockPos(0, Y, 2);
			sp.getServer().runCommand("kill @e[type=item]");
			setBlock(sp, creativePos, VeneerRegistry.FRAME_BLOCK.defaultBlockState());
			fill(sp, creativePos, Blocks.GRASS_BLOCK, null);
			sp.getServer().runCommand("gamemode creative @a");
			sp.getServer().runCommand("tp @a 0.5 %d 0.5 0 0".formatted(Y));
			context.waitTicks(5);
			context.getInput().lookAt(creativePos);
			context.waitTick();
			context.getInput().pressKey(options -> options.keyAttack);
			context.waitTicks(5);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();

				if (!level.getBlockState(creativePos).isAir()) {
					throw new AssertionError("Expected the creative left-click to break the frame, got " + level.getBlockState(creativePos));
				}

				int dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(creativePos).inflate(3)).size();

				if (dropped != 0) {
					throw new AssertionError("Expected no drops from a creative break, got " + dropped + " item(s)");
				}
			});

			// Same for a door broken from its upper half (the lower half is the one holding the drops).
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();
				BlockState lower = VeneerRegistry.FRAME_DOOR.defaultBlockState();
				level.setBlock(creativePos, lower, Block.UPDATE_CLIENTS);
				level.setBlock(creativePos.above(), lower.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
			});
			fill(sp, creativePos, Blocks.DIRT, null);
			context.waitTicks(10);
			sp.getServer().runOnServer(server -> {
				// Loot tables: only the lower door half drops the door, and a double slab drops two slabs.
				ServerLevel level = sp.getConnection().getServerLevel();
				var upperDrops = Block.getDrops(level.getBlockState(creativePos.above()), level, creativePos.above(), level.getBlockEntity(creativePos.above()), null, ItemStack.EMPTY);
				var lowerDrops = Block.getDrops(level.getBlockState(creativePos), level, creativePos, level.getBlockEntity(creativePos), null, ItemStack.EMPTY);
				var slabDrops = Block.getDrops(VeneerRegistry.FRAME_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE), level, creativePos, null, null, ItemStack.EMPTY);

				if (!upperDrops.isEmpty() || lowerDrops.size() != 1 || slabDrops.size() != 1 || slabDrops.getFirst().getCount() != 2) {
					throw new AssertionError("Unexpected loot: upper door " + upperDrops + ", lower door " + lowerDrops + ", double slab " + slabDrops);
				}
			});
			context.getInput().lookAt(creativePos.above());
			context.waitTick();
			context.getInput().pressKey(options -> options.keyAttack);
			context.waitTicks(5);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();

				if (!level.getBlockState(creativePos).isAir() || !level.getBlockState(creativePos.above()).isAir()) {
					throw new AssertionError("Expected the creative left-click to remove both door halves");
				}

				var dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(creativePos).inflate(3));

				if (!dropped.isEmpty()) {
					throw new AssertionError("Expected no drops from a creative door break, got " + dropped.stream().map(it -> it.getItem().toString()).toList());
				}
			});
			sp.getServer().runCommand("gamemode survival @a");

			// --- 4. Frames mine like the hardest block inside them ---
			BlockPos hardPos = new BlockPos(0, Y, -4);
			setBlock(sp, hardPos, VeneerRegistry.FRAME_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE));
			fill(sp, hardPos, Blocks.DIRT, Blocks.OBSIDIAN);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();
				var player = sp.getConnection().getServerPlayer();
				player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				float frame = level.getBlockState(hardPos).getDestroyProgress(player, level, hardPos);
				float obsidian = Blocks.OBSIDIAN.defaultBlockState().getDestroyProgress(player, level, hardPos);

				if (Math.abs(frame - obsidian) > 1e-6) {
					throw new AssertionError("Expected obsidian-filled frame to mine like obsidian: " + frame + " vs " + obsidian);
				}

				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
				float framePick = level.getBlockState(hardPos).getDestroyProgress(player, level, hardPos);
				float obsidianPick = Blocks.OBSIDIAN.defaultBlockState().getDestroyProgress(player, level, hardPos);

				if (Math.abs(framePick - obsidianPick) > 1e-6 || framePick <= frame) {
					throw new AssertionError("Expected a diamond pickaxe to mine it like obsidian: " + framePick + " vs " + obsidianPick);
				}
			});

			// --- 5. Frames take light emission and opacity from the block inside ---
			BlockPos glowPos = new BlockPos(4, Y, -4);
			BlockPos glassPos = new BlockPos(6, Y, -4);
			setBlock(sp, glowPos, VeneerRegistry.FRAME_BLOCK.defaultBlockState());
			setBlock(sp, glassPos, VeneerRegistry.FRAME_BLOCK.defaultBlockState());
			fill(sp, glowPos, Blocks.GLOWSTONE, null);
			fill(sp, glassPos, Blocks.GLASS, null);
			context.waitTicks(10);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();
				BlockState glow = level.getBlockState(glowPos);
				BlockState glass = level.getBlockState(glassPos);
				BlockState stone = level.getBlockState(hardPos);
				int lightAbove = level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, glowPos.above());

				if (glow.getLightEmission() != 15 || lightAbove < 14) {
					throw new AssertionError("Glowstone frame should glow: emission " + glow.getLightEmission() + ", light above " + lightAbove);
				}

				if (glass.getValue(VeneerProps.OPAQUE) || !glass.propagatesSkylightDown()) {
					throw new AssertionError("Glass frame should let light through: " + glass);
				}

				if (!stone.getValue(VeneerProps.OPAQUE) || stone.propagatesSkylightDown()) {
					throw new AssertionError("Obsidian/dirt frame should block light: " + stone);
				}
			});

			// --- 6. Glowing frames always glow; the pane frame accepts a block ---
			BlockPos glowingPos = new BlockPos(8, Y, -4);
			BlockPos panePos = new BlockPos(10, Y, -4);
			setBlock(sp, glowingPos, VeneerRegistry.GLOWING_FRAME_SLAB.defaultBlockState());
			setBlock(sp, panePos, VeneerRegistry.FRAME_PANE.defaultBlockState());
			fill(sp, glowingPos, Blocks.DIRT, null);
			fill(sp, panePos, Blocks.GLASS, null);
			context.waitTicks(10);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();
				int emission = level.getBlockState(glowingPos).getLightEmission();
				int emptyEmission = VeneerRegistry.GLOWING_FRAME_BLOCK.defaultBlockState().getLightEmission();

				if (emission != 15 || emptyEmission != 15) {
					throw new AssertionError("Glowing frames should emit 15 (filled with dirt: " + emission + ", empty: " + emptyEmission + ")");
				}

				// Their light never changes, so they skip the LIGHT property (a quarter of the block states).
				BlockState glowingStairs = VeneerRegistry.GLOWING_FRAME_STAIRS.defaultBlockState();

				if (glowingStairs.hasProperty(VeneerProps.LIGHT) || !glowingStairs.hasProperty(VeneerProps.OPAQUE)
						|| !VeneerRegistry.FRAME_STAIRS.defaultBlockState().hasProperty(VeneerProps.LIGHT)) {
					throw new AssertionError("Glowing frames should have OPAQUE but no LIGHT property: " + glowingStairs);
				}
			});
			assertSlot(sp, panePos, 0, Blocks.GLASS);

			// --- 8. Saved and synced data is checked like a right-click would be ---
			BlockPos dataPos = new BlockPos(14, Y, -4);
			setBlock(sp, dataPos, VeneerRegistry.FRAME_BLOCK.defaultBlockState());
			fill(sp, dataPos, Blocks.STONE, null);
			context.waitFor(client -> client.level.getBlockEntity(dataPos) instanceof VeneerBlockEntity be && be.getRenderData() != null, 100);
			// A frame inside a frame would crash every client that renders it, and commands or NBT editors can write
			// one. The glass in the other slot shows the command's data did load.
			sp.getServer().runCommand("data merge block 14 %d -4 {slot0:\"veneer:frame_block\",slot1:\"minecraft:glass\"}".formatted(Y));
			context.waitFor(client -> client.level.getBlockEntity(dataPos) instanceof VeneerBlockEntity be && be.getRenderData() instanceof Appearance a
					&& a.primary() == null && a.secondary() == Blocks.GLASS.defaultBlockState(), 100);
			// Block entity blocks (here a chest) are refused too.
			sp.getServer().runCommand("data merge block 14 %d -4 {slot1:\"minecraft:chest\"}".formatted(Y));
			context.waitFor(client -> client.level.getBlockEntity(dataPos) instanceof VeneerBlockEntity be && be.getRenderData() == null, 100);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();

				if (!(level.getBlockEntity(dataPos) instanceof VeneerBlockEntity be)) {
					throw new AssertionError("No frame block entity at " + dataPos);
				}

				if (!be.isEmpty()) {
					throw new AssertionError("Loading accepted a frame or a chest: " + be.get(0) + ", " + be.get(1));
				}

				be.set(0, VeneerRegistry.FRAME_SLAB.defaultBlockState());
				be.set(1, Blocks.FURNACE.defaultBlockState());

				if (!be.isEmpty()) {
					throw new AssertionError("set() accepted a frame or a furnace: " + be.get(0) + ", " + be.get(1));
				}

				// Slot 0 is always written (an empty update would never reach clients); an empty slot 1 is left out.
				var registries = level.registryAccess();
				CompoundTag empty = be.saveCustomOnly(registries);
				be.set(0, Blocks.DIRT.defaultBlockState());
				CompoundTag single = be.saveCustomOnly(registries);
				be.set(1, Blocks.GLASS.defaultBlockState());
				CompoundTag both = be.saveCustomOnly(registries);

				if (!empty.contains("slot0") || empty.contains("slot1") || single.contains("slot1") || !both.contains("slot1")) {
					throw new AssertionError("Unexpected saved data: empty " + empty + ", one slot " + single + ", two slots " + both);
				}

				// Loading gives the same contents back, and a missing slot 1 loads as empty.
				be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, single));

				if (be.get(0) != Blocks.DIRT.defaultBlockState() || be.get(1) != null) {
					throw new AssertionError("Loading " + single + " gave " + be.get(0) + ", " + be.get(1));
				}

				be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, both));

				if (be.get(0) != Blocks.DIRT.defaultBlockState() || be.get(1) != Blocks.GLASS.defaultBlockState()) {
					throw new AssertionError("Loading " + both + " gave " + be.get(0) + ", " + be.get(1));
				}

				be.set(0, null);
				be.set(1, null);
				level.setBlockAndUpdate(dataPos, Blocks.AIR.defaultBlockState());
			});

			// Frame data set by /setblock or /data (and by block items carrying it, like creative pick-block copies)
			// updates light and opacity too, not only a right-click.
			sp.getServer().runCommand("setblock 14 %d -4 veneer:frame_block{slot0:\"minecraft:glowstone\"}".formatted(Y));
			context.waitTicks(2);
			sp.getServer().runOnServer(server -> {
				BlockState copied = sp.getConnection().getServerLevel().getBlockState(dataPos);

				if (copied.getLightEmission() != 15) {
					throw new AssertionError("A frame given glowstone by /setblock should glow: " + copied);
				}
			});
			sp.getServer().runCommand("data merge block 14 %d -4 {slot0:\"minecraft:glass\"}".formatted(Y));
			context.waitTicks(2);
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();
				BlockState merged = level.getBlockState(dataPos);

				if (merged.getLightEmission() != 0 || merged.getValue(VeneerProps.OPAQUE)) {
					throw new AssertionError("A frame given glass by /data should be dark and see-through: " + merged);
				}

				if (level.getBlockEntity(dataPos) instanceof VeneerBlockEntity be) {
					be.set(0, null);
				}

				level.setBlockAndUpdate(dataPos, Blocks.AIR.defaultBlockState());
			});

			// --- 7. Checkered frames ---
			checkCheckerSlots();
			sp.getServer().runOnServer(server -> {
				ServerLevel level = sp.getConnection().getServerLevel();
				BlockState slab = VeneerRegistry.CHECKERED_FRAME_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE);
				BlockState panel = VeneerRegistry.CHECKERED_FRAME_PANEL.defaultBlockState().setValue(VeneerPanelBlock.DOUBLE, true);
				int slabDrops = Block.getDrops(slab, level, BlockPos.ZERO, null, null, ItemStack.EMPTY).stream().mapToInt(ItemStack::getCount).sum();
				int panelDrops = Block.getDrops(panel, level, BlockPos.ZERO, null, null, ItemStack.EMPTY).stream().mapToInt(ItemStack::getCount).sum();

				if (slabDrops != 2 || panelDrops != 2) {
					throw new AssertionError("Double checkered slab/vertical slab should drop 2, got " + slabDrops + " and " + panelDrops);
				}
			});

			// A small checkered floor plus one of each piece, filled with quartz and coal blocks.
			List<BlockState> pieces = List.of(
					VeneerRegistry.CHECKERED_FRAME_BLOCK.defaultBlockState(),
					VeneerRegistry.CHECKERED_FRAME_BLOCK.defaultBlockState(),
					VeneerRegistry.HALF_CHECKERED_FRAME_BLOCK.defaultBlockState(),
					VeneerRegistry.HALF_CHECKERED_FRAME_BLOCK.defaultBlockState().setValue(VeneerHalfCheckeredBlock.FACING, Direction.NORTH),
					VeneerRegistry.CHECKERED_FRAME_SLAB.defaultBlockState(),
					VeneerRegistry.CHECKERED_FRAME_PANEL.defaultBlockState(),
					VeneerRegistry.CHECKERED_FRAME_BLOCK.defaultBlockState() // left empty
			);

			for (int i = 0; i < pieces.size(); i++) {
				BlockPos pos = new BlockPos(i * 2 - 6, Y, -10);
				setBlock(sp, pos, pieces.get(i));

				if (i < pieces.size() - 1) {
					fill(sp, pos, Blocks.QUARTZ_BLOCK, Blocks.COAL_BLOCK);
				}
			}

			for (int x = -6; x <= -4; x++) {
				for (int z = -13; z <= -12; z++) {
					BlockPos pos = new BlockPos(x, Y - 1, z);
					setBlock(sp, pos, VeneerRegistry.CHECKERED_FRAME_BLOCK.defaultBlockState());
					fill(sp, pos, Blocks.QUARTZ_BLOCK, Blocks.COAL_BLOCK);
				}
			}

			assertSlot(sp, new BlockPos(-6, Y, -10), 1, Blocks.COAL_BLOCK);
			sp.getServer().runCommand("tp @a 0.5 %d -4.5 180 35".formatted(Y + 3));
			context.waitTicks(10);
			sp.getConnection().waitForChunksRender();
			context.waitTicks(10);
			context.takeScreenshot("veneer_checkered");

			// --- 9. Diagonal frames (slopes) ---
			context.runOnClient(client -> checkSlopeGeometry());
			testSlopes(context, sp);

			// --- 10. Framed windows ---
			context.runOnClient(client -> checkWindowFaces());
			testWindows(context, sp);
		}
	}

	/**
	 * Every face of every window model must be where Windows.java expects it: glass faces in the glass area (never
	 * repainted), frame faces in the frame area. Catches tools/gen_windows.py and Windows.java drifting apart.
	 */
	private static void checkWindowFaces() {
		List<Block> blocks = List.of(VeneerRegistry.FRAMED_WINDOW, VeneerRegistry.GRID_FRAMED_WINDOW, VeneerRegistry.FRAMED_WINDOW_PANE,
				VeneerRegistry.GRID_FRAMED_WINDOW_PANE, VeneerRegistry.FRAMED_GLASS, VeneerRegistry.GRID_FRAMED_GLASS);
		List<String> errors = new java.util.ArrayList<>();

		for (Block block : blocks) {
			VeneerHolder holder = (VeneerHolder) block;

			for (BlockState state : block.getStateDefinition().getPossibleStates()) {
				if (state.getValue(VeneerProps.LIGHT) != 0 || state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
						&& state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)) {
					continue;
				}

				var model = net.minecraft.client.Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
				List<net.minecraft.client.renderer.block.dispatch.BlockStateModelPart> parts = new java.util.ArrayList<>();
				model.collectParts(net.minecraft.util.RandomSource.create(1L), parts);
				int glass = 0;

				for (var part : parts) {
					for (int d = -1; d < 6; d++) {
						for (var quad : part.getQuads(d < 0 ? null : Direction.values()[d])) {
							boolean isGlass = quad.materialInfo().sprite().contents().name().getPath().equals("block/glass");
							float[] p = new float[12];

							for (int i = 0; i < 4; i++) {
								var v = quad.position(i);
								p[i * 3] = v.x();
								p[i * 3 + 1] = v.y();
								p[i * 3 + 2] = v.z();
							}

							double[] n = normal(p);
							double[] c = center(p);
							int slot = holder.slotForPoint(state, (float) (c[0] - n[0] * 0.01), (float) (c[1] - n[1] * 0.01), (float) (c[2] - n[2] * 0.01));
							glass += isGlass ? 1 : 0;

							if (isGlass != (slot == VeneerHolder.FIXED)) {
								errors.add(state + " " + (isGlass ? "glass" : "frame") + " face " + quad.direction() + " at " + java.util.Arrays.toString(c) + " classified " + slot);
							}
						}
					}
				}

				// A lone grid pane (no neighbours) is only its centre post, which is all frame.
				boolean lonePost = block instanceof VeneerWindowPaneBlock && Direction.Plane.HORIZONTAL.stream()
						.noneMatch(dir -> state.getValue(net.minecraft.world.level.block.CrossCollisionBlock.PROPERTY_BY_DIRECTION.get(dir)));

				if (glass == 0 && !(lonePost && block == VeneerRegistry.GRID_FRAMED_WINDOW_PANE)) {
					errors.add(state + " has no glass faces");
				}
			}
		}

		if (!errors.isEmpty()) {
			throw new AssertionError(errors.size() + " window face errors, first ones: " + errors.subList(0, Math.min(8, errors.size())));
		}
	}

	/** Places windows through real clicks, fills one by clicking its glass, then builds a wall for screenshots. */
	private static void testWindows(ClientGameTestContext context, TestSingleplayerContext sp) {
		BlockPos pos = new BlockPos(0, Y, 2);

		// A window placed on the floor ahead behaves like glass, and clicking its glass with a block fills the frame.
		sp.getServer().runCommand("tp @a 0.5 %d 0.5 0 0".formatted(Y));
		sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VeneerRegistry.FRAMED_WINDOW)));
		context.waitTicks(5);
		context.getInput().lookAt(pos.below());
		context.waitTick();
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		sp.getServer().runOnServer(server -> {
			BlockState placed = sp.getConnection().getServerLevel().getBlockState(pos);

			if (!placed.is(VeneerRegistry.FRAMED_WINDOW)) {
				throw new AssertionError("Expected a framed window, got " + placed);
			}

			if (!placed.propagatesSkylightDown() || placed.canOcclude()) {
				throw new AssertionError("A framed window should let light through like glass");
			}
		});
		sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SPRUCE_PLANKS)));
		context.waitTicks(2);
		context.getInput().lookAt(pos);
		context.waitTick();
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		assertSlot(sp, pos, 0, Blocks.SPRUCE_PLANKS);
		setBlock(sp, pos, Blocks.AIR.defaultBlockState());

		// Windows hide the faces they share with other windows, like glass, but not faces against framed glass (whose
		// open side would show the window's inside) or air.
		BlockState window = VeneerRegistry.FRAMED_WINDOW.defaultBlockState();

		if (!window.skipRendering(VeneerRegistry.GRID_FRAMED_WINDOW.defaultBlockState(), Direction.EAST)
				|| window.skipRendering(VeneerRegistry.FRAMED_GLASS.defaultBlockState(), Direction.EAST)
				|| window.skipRendering(Blocks.AIR.defaultBlockState(), Direction.EAST)) {
			throw new AssertionError("Framed windows should only hide faces against other windows");
		}

		// Framed glass placed on the floor ahead stands upright facing the player (looking south: you look through it
		// along z).
		sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VeneerRegistry.FRAMED_GLASS)));
		context.waitTicks(5);
		context.getInput().lookAt(pos.below());
		context.waitTick();
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		sp.getServer().runOnServer(server -> {
			BlockState placed = sp.getConnection().getServerLevel().getBlockState(pos);

			if (!placed.is(VeneerRegistry.FRAMED_GLASS) || placed.getValue(VeneerFramedGlassBlock.AXIS) != Direction.Axis.Z) {
				throw new AssertionError("Expected upright framed glass facing the player, got " + placed);
			}
		});
		setBlock(sp, pos, Blocks.AIR.defaultBlockState());

		// Looking steeply down (here about 70 degrees, at the floor just ahead) lays it flat as a skylight.
		sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VeneerRegistry.GRID_FRAMED_GLASS)));
		context.waitTicks(5);
		lookAtPoint(context, 0.5, 0.5, 0.5, 1.1);
		context.waitTick();
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		BlockPos below = new BlockPos(0, Y, 1);
		sp.getServer().runOnServer(server -> {
			BlockState placed = sp.getConnection().getServerLevel().getBlockState(below);

			if (!placed.is(VeneerRegistry.GRID_FRAMED_GLASS) || placed.getValue(VeneerFramedGlassBlock.AXIS) != Direction.Axis.Y) {
				throw new AssertionError("Expected flat grid framed glass when looking steeply down, got " + placed);
			}
		});
		setBlock(sp, below, Blocks.AIR.defaultBlockState());

		// A wall with windows and framed glass of each kind, and a row of panes with a corner.
		int z = 26;
		for (int x = -8; x <= 8; x++) {
			for (int y = Y; y <= Y + 3; y++) {
				setBlock(sp, new BlockPos(x, y, z), Blocks.STONE_BRICKS.defaultBlockState());
			}
		}

		record Window(int x, int y, Block block, Block frame) { }
		List<Window> windows = List.of(
				new Window(-6, Y + 1, VeneerRegistry.FRAMED_WINDOW, Blocks.SPRUCE_PLANKS),
				new Window(-6, Y + 2, VeneerRegistry.FRAMED_WINDOW, Blocks.SPRUCE_PLANKS),
				new Window(-5, Y + 1, VeneerRegistry.FRAMED_WINDOW, Blocks.SPRUCE_PLANKS),
				new Window(-5, Y + 2, VeneerRegistry.FRAMED_WINDOW, Blocks.SPRUCE_PLANKS),
				new Window(-2, Y + 1, VeneerRegistry.GRID_FRAMED_WINDOW, Blocks.QUARTZ_BLOCK),
				new Window(-2, Y + 2, VeneerRegistry.GRID_FRAMED_WINDOW, Blocks.QUARTZ_BLOCK),
				new Window(1, Y + 1, VeneerRegistry.FRAMED_WINDOW, null),
				new Window(1, Y + 2, VeneerRegistry.GRID_FRAMED_WINDOW, null),
				new Window(4, Y + 1, VeneerRegistry.GRID_FRAMED_GLASS, Blocks.DARK_OAK_LOG),
				new Window(5, Y + 1, VeneerRegistry.GRID_FRAMED_GLASS, Blocks.DARK_OAK_LOG),
				new Window(6, Y + 1, VeneerRegistry.GRID_FRAMED_GLASS, Blocks.DARK_OAK_LOG),
				new Window(5, Y + 2, VeneerRegistry.FRAMED_GLASS, null)
		);

		for (Window w : windows) {
			BlockPos at = new BlockPos(w.x(), w.y(), z);
			setBlock(sp, at, w.block().defaultBlockState());
			fill(sp, at, w.frame(), null);
		}

		// Panes in front of the wall: a two-high run of plain panes and a grid run that turns a corner.
		for (int i = 0; i < 4; i++) {
			BlockPos plain = new BlockPos(-6 + i, Y, 14);
			BlockPos grid = new BlockPos(2 + i, Y, 14);
			setBlock(sp, plain, VeneerRegistry.FRAMED_WINDOW_PANE.defaultBlockState());
			setBlock(sp, grid, VeneerRegistry.GRID_FRAMED_WINDOW_PANE.defaultBlockState());
			setBlock(sp, plain.above(), VeneerRegistry.FRAMED_WINDOW_PANE.defaultBlockState());
		}

		for (int i = 1; i <= 2; i++) {
			setBlock(sp, new BlockPos(5, Y, 14 + i), VeneerRegistry.GRID_FRAMED_WINDOW_PANE.defaultBlockState());
		}

		context.waitTicks(5); // panes connect through neighbour updates
		for (int i = 0; i < 4; i++) {
			fill(sp, new BlockPos(-6 + i, Y, 14), Blocks.OAK_PLANKS, null);
			fill(sp, new BlockPos(-6 + i, Y + 1, 14), Blocks.OAK_PLANKS, null);
			fill(sp, new BlockPos(2 + i, Y, 14), Blocks.BIRCH_PLANKS, null);
		}

		for (int i = 1; i <= 2; i++) {
			fill(sp, new BlockPos(5, Y, 14 + i), Blocks.BIRCH_PLANKS, null);
		}

		sp.getServer().runOnServer(server -> {
			BlockState pane = sp.getConnection().getServerLevel().getBlockState(new BlockPos(-5, Y, 14));

			if (!pane.getValue(net.minecraft.world.level.block.IronBarsBlock.EAST) || !pane.getValue(net.minecraft.world.level.block.IronBarsBlock.WEST)) {
				throw new AssertionError("Window panes in a row should connect, got " + pane);
			}
		});

		// Free-standing windows, to see the frame wrap around every face like glass and hide the faces they share.
		List<Window> loose = List.of(
				new Window(-11, Y, VeneerRegistry.FRAMED_WINDOW, Blocks.OAK_PLANKS),
				new Window(-10, Y, VeneerRegistry.GRID_FRAMED_WINDOW, Blocks.SPRUCE_PLANKS),
				new Window(-9, Y, VeneerRegistry.FRAMED_WINDOW, null),
				new Window(-10, Y + 1, VeneerRegistry.GRID_FRAMED_WINDOW, null)
		);

		for (Window w : loose) {
			BlockPos at = new BlockPos(w.x(), w.y(), 6);
			setBlock(sp, at, w.block().defaultBlockState());
			fill(sp, at, w.frame(), null);
		}

		// Item icons in the hotbar.
		sp.getServer().runOnServer(server -> {
			var inventory = sp.getConnection().getServerPlayer().getInventory();
			List<Block> items = List.of(VeneerRegistry.FRAMED_WINDOW, VeneerRegistry.GRID_FRAMED_WINDOW, VeneerRegistry.FRAMED_WINDOW_PANE,
					VeneerRegistry.GRID_FRAMED_WINDOW_PANE, VeneerRegistry.FRAMED_GLASS, VeneerRegistry.GRID_FRAMED_GLASS);

			for (int i = 0; i < items.size(); i++) {
				inventory.setItem(i, new ItemStack(items.get(i)));
			}

			inventory.setItem(6, ItemStack.EMPTY);
		});
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(6));

		slopeShot(context, sp, "veneer_windows_loose", -6.5, Y + 2, 2.5, 45, 25);
		slopeShot(context, sp, "veneer_windows_wall", 0.5, Y + 2, 16.5, 0, 5);
		slopeShot(context, sp, "veneer_windows_wall_closeup", -3.5, Y + 2, 22.5, 0, 10);
		slopeShot(context, sp, "veneer_windows_panes", 0.5, Y + 2, 9.5, 0, 25);
		slopeShot(context, sp, "veneer_windows_panes_closeup", -4.5, Y + 2, 11.5, 0, 25);
		// From inside, looking out through the windows.
		slopeShot(context, sp, "veneer_windows_inside", 0.5, Y + 1, 29.5, 180, 5);
	}

	/** Places slopes through real clicks, merges two into a split block, then builds a filled row for screenshots. */
	private static void testSlopes(ClientGameTestContext context, TestSingleplayerContext sp) {
		sp.getServer().runCommand("gamerule send_command_feedback false"); // keeps chat out of the screenshots
		sp.getServer().runCommand("gamemode creative @a");
		BlockPos pos = new BlockPos(0, Y, 2);

		// A slope rises away from the player: looking south gives a slope rising toward the south.
		sp.getServer().runCommand("tp @a 0.5 %d 0.5 0 0".formatted(Y));
		sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VeneerRegistry.FRAME_SLOPE)));
		context.waitTicks(5);
		context.getInput().lookAt(pos.below());
		context.waitTick();
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		sp.getServer().runOnServer(server -> {
			BlockState placed = sp.getConnection().getServerLevel().getBlockState(pos);

			if (!placed.is(VeneerRegistry.FRAME_SLOPE) || placed.getValue(Slopes.FACING) != Direction.SOUTH || placed.getValue(Slopes.TOP)) {
				throw new AssertionError("Expected a bottom slope rising toward the south, got " + placed);
			}
		});

		// Clicking its slope with another one makes the split block and keeps what the first one held.
		fill(sp, pos, Blocks.STONE, null);
		context.waitTicks(2);
		context.getInput().lookAt(pos);
		context.waitTick();
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		sp.getServer().runOnServer(server -> {
			BlockState placed = sp.getConnection().getServerLevel().getBlockState(pos);

			if (!placed.is(VeneerRegistry.SPLIT_FRAME_SLOPE) || placed.getValue(Slopes.FACING) != Direction.SOUTH || placed.getValue(Slopes.TOP)) {
				throw new AssertionError("Expected two slopes to make a split slope rising toward the south, got " + placed);
			}
		});
		assertSlot(sp, pos, 0, Blocks.STONE);
		assertSlot(sp, pos, 1, null);
		context.waitFor(client -> client.level.getBlockState(pos).is(VeneerRegistry.SPLIT_FRAME_SLOPE)
				&& client.level.getBlockEntity(pos) instanceof VeneerBlockEntity be && be.get(0) != null && be.get(0).is(Blocks.STONE), 100);
		setBlock(sp, pos, Blocks.AIR.defaultBlockState());

		// A vertical slope fills the corner the player looks toward: looking south-east gives the south-east corner.
		sp.getServer().runCommand("tp @a -1.5 %d 0.5 0 0".formatted(Y));
		sp.getServer().runOnServer(server -> sp.getConnection().getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VeneerRegistry.FRAME_VERTICAL_SLOPE)));
		context.waitTicks(5);
		lookAtPoint(context, -1.5, 0.5, 0.5, 2.5);
		context.waitTick();
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		sp.getServer().runOnServer(server -> {
			BlockState placed = sp.getConnection().getServerLevel().getBlockState(pos);

			if (!placed.is(VeneerRegistry.FRAME_VERTICAL_SLOPE) || placed.getValue(Slopes.FACING) != Direction.EAST) {
				throw new AssertionError("Expected a vertical slope in the south-east corner, got " + placed);
			}
		});
		fill(sp, pos, Blocks.OAK_PLANKS, null);
		context.waitTicks(2);
		lookAtPoint(context, -1.5, 0.5, 0.5, 2.5 + 0.0, 1.62 - 0.5);
		context.waitTick();
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		sp.getServer().runOnServer(server -> {
			BlockState placed = sp.getConnection().getServerLevel().getBlockState(pos);

			if (!placed.is(VeneerRegistry.SPLIT_FRAME_VERTICAL_SLOPE) || placed.getValue(Slopes.FACING) != Direction.EAST) {
				throw new AssertionError("Expected two vertical slopes to make a split vertical slope, got " + placed);
			}
		});
		assertSlot(sp, pos, 0, Blocks.OAK_PLANKS);
		setBlock(sp, pos, Blocks.AIR.defaultBlockState());

		// Split blocks break as one item; a filled slope's full sides hold torches like a block.
		sp.getServer().runOnServer(server -> {
			ServerLevel level = sp.getConnection().getServerLevel();

			for (Block split : List.of(VeneerRegistry.SPLIT_FRAME_SLOPE, VeneerRegistry.SPLIT_FRAME_VERTICAL_SLOPE)) {
				List<ItemStack> drops = Block.getDrops(split.defaultBlockState(), level, BlockPos.ZERO, null, null, ItemStack.EMPTY);

				if (drops.size() != 1 || !drops.get(0).is(split.asItem()) || drops.get(0).getCount() != 1) {
					throw new AssertionError("A split slope should drop itself once, got " + drops);
				}
			}

			BlockPos support = new BlockPos(0, Y, 2);
			level.setBlockAndUpdate(support, VeneerRegistry.FRAME_SLOPE.defaultBlockState());

			if (!level.getBlockState(support).isFaceSturdy(level, support, Direction.NORTH) || !level.getBlockState(support).isFaceSturdy(level, support, Direction.DOWN)
					|| level.getBlockState(support).isFaceSturdy(level, support, Direction.SOUTH)) {
				throw new AssertionError("A slope rising north should have sturdy north and bottom faces only");
			}

			level.setBlockAndUpdate(support, Blocks.AIR.defaultBlockState());
		});

		// A row of filled diagonal frames, seen from the south (where most diagonals face) and from the north.
		BlockState ramp = VeneerRegistry.FRAME_SLOPE.defaultBlockState();
		BlockState corner = VeneerRegistry.FRAME_VERTICAL_SLOPE.defaultBlockState();
		BlockState split = VeneerRegistry.SPLIT_FRAME_SLOPE.defaultBlockState();
		BlockState splitCorner = VeneerRegistry.SPLIT_FRAME_VERTICAL_SLOPE.defaultBlockState();
		record Entry(BlockState frame, Block a, Block b) { }
		List<Entry> row = List.of(
				new Entry(ramp, Blocks.GRASS_BLOCK, null),
				new Entry(ramp.setValue(Slopes.FACING, Direction.EAST), Blocks.OAK_LOG, null),
				new Entry(ramp.setValue(Slopes.TOP, true).setValue(Slopes.FACING, Direction.SOUTH), Blocks.STONE_BRICKS, null),
				new Entry(corner, Blocks.BIRCH_LOG, null),
				new Entry(corner.setValue(Slopes.FACING, Direction.WEST), Blocks.OAK_LEAVES, null),
				new Entry(split, Blocks.STONE, Blocks.OAK_PLANKS),
				new Entry(split.setValue(Slopes.FACING, Direction.WEST).setValue(Slopes.TOP, true), Blocks.BRICKS, Blocks.QUARTZ_BLOCK),
				new Entry(splitCorner, Blocks.BRICKS, Blocks.GLASS),
				new Entry(splitCorner.setValue(Slopes.FACING, Direction.EAST), Blocks.GRASS_BLOCK, null),
				new Entry(ramp, null, null),
				new Entry(corner, null, null),
				new Entry(split, null, null)
		);

		for (int i = 0; i < row.size(); i++) {
			BlockPos at = new BlockPos(i * 2 - 11, Y, 10);
			setBlock(sp, at, row.get(i).frame());
			fill(sp, at, row.get(i).a(), row.get(i).b());
		}

		// A ramp up onto a stone step, to see neighbouring slopes and culling against full blocks.
		for (int x = -2; x <= 2; x++) {
			setBlock(sp, new BlockPos(x, Y, 20), VeneerRegistry.FRAME_SLOPE.defaultBlockState());
			fill(sp, new BlockPos(x, Y, 20), Blocks.STONE, null);
			setBlock(sp, new BlockPos(x, Y, 19), Blocks.STONE.defaultBlockState());
		}

		// Item icons in the hotbar.
		sp.getServer().runOnServer(server -> {
			var inventory = sp.getConnection().getServerPlayer().getInventory();
			List<Block> items = List.of(VeneerRegistry.FRAME_SLOPE, VeneerRegistry.FRAME_VERTICAL_SLOPE, VeneerRegistry.SPLIT_FRAME_SLOPE, VeneerRegistry.SPLIT_FRAME_VERTICAL_SLOPE);

			for (int i = 0; i < items.size(); i++) {
				inventory.setItem(i, new ItemStack(items.get(i)));
			}

			inventory.setItem(4, ItemStack.EMPTY);
		});
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(4));

		slopeShot(context, sp, "veneer_slopes_ramp", 0.5, Y + 2, 24.5, 180, 25);
		slopeShot(context, sp, "veneer_slopes_north", 0.5, Y + 3, 5.5, 0, 30);

		// Close-ups from the south, where most diagonals in the row face, three frames at a time.
		for (int i = 0; i < 4; i++) {
			slopeShot(context, sp, "veneer_slopes_closeup_" + i, i * 6 - 9.0, Y + 2, 13.5, 180, 30);
		}
	}

	private static void slopeShot(ClientGameTestContext context, TestSingleplayerContext sp, String name, double x, int y, double z, int yaw, int pitch) {
		sp.getServer().runCommand("tp @a %s %d %s %d %d".formatted(x, y, z, yaw, pitch));
		context.waitTicks(10);
		sp.getConnection().waitForChunksRender();
		context.waitTicks(10);
		context.takeScreenshot(name);
	}

	/** Turns the player at (px, eye, pz) toward the top of the floor block's point (x, floor surface, z). */
	private static void lookAtPoint(ClientGameTestContext context, double px, double pz, double x, double z) {
		lookAtPoint(context, px, pz, x, z, 1.62);
	}

	/** Turns the player at (px, pz) toward the point (x, z) that lies {@code drop} below their eyes. */
	private static void lookAtPoint(ClientGameTestContext context, double px, double pz, double x, double z, double drop) {
		double dx = x - px;
		double dz = z - pz;
		float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
		float pitch = (float) -Math.toDegrees(Math.atan2(-drop, Math.hypot(dx, dz)));
		context.getInput().lookAt(yaw, pitch);
	}

	/**
	 * Every diagonal frame face, both the exact ones drawn in the world and the stepped JSON ones, must lie in the half
	 * of the block its slot covers, facing out of it. Catches a wrong turn in SlopeGeometry or tools/gen_slopes.py.
	 */
	private static void checkSlopeGeometry() {
		List<Block> blocks = List.of(VeneerRegistry.FRAME_SLOPE, VeneerRegistry.SPLIT_FRAME_SLOPE, VeneerRegistry.FRAME_VERTICAL_SLOPE, VeneerRegistry.SPLIT_FRAME_VERTICAL_SLOPE);
		List<String> errors = new java.util.ArrayList<>();

		for (Block block : blocks) {
			for (BlockState state : block.getStateDefinition().getPossibleStates()) {
				if (state.getValue(VeneerProps.OPAQUE) != Boolean.TRUE || (state.hasProperty(VeneerProps.LIGHT) && state.getValue(VeneerProps.LIGHT) != 0)) {
					continue; // light and opacity don't change the geometry
				}

				var faces = SlopeGeometry.faces(state);
				int[] perSlot = new int[2];

				for (var face : faces) {
					float[] p = face.pos();
					perSlot[face.slot()]++;

					for (int i = 0; i < 4; i++) {
						if (!inSlot(state, face.slot(), p[i * 3], p[i * 3 + 1], p[i * 3 + 2], 1e-4)) {
							errors.add(state + " world face vertex outside slot " + face.slot());
						}
					}

					double[] n = normal(p);

					if (n[0] * face.nx() + n[1] * face.ny() + n[2] * face.nz() < 0.99) {
						errors.add(state + " world face wound against its normal " + face.cull());
					}

					double[] c = center(p);

					double ox = c[0] + n[0] * 0.02, oy = c[1] + n[1] * 0.02, oz = c[2] + n[2] * 0.02;
					boolean outsideBlock = ox < 0 || ox > 1 || oy < 0 || oy > 1 || oz < 0 || oz > 1;

					if (!inSlot(state, face.slot(), c[0] - n[0] * 0.02, c[1] - n[1] * 0.02, c[2] - n[2] * 0.02, -1e-3)
							|| (!outsideBlock && inSlot(state, face.slot(), ox, oy, oz, -1e-3))) {
						errors.add(state + " world face doesn't face out of slot " + face.slot());
					}

					if (block instanceof VeneerHolder holder
							&& holder.slotForPoint(state, (float) (c[0] - n[0] * 0.01), (float) (c[1] - n[1] * 0.01), (float) (c[2] - n[2] * 0.01)) != face.slot()) {
						errors.add(state + " slotForPoint disagrees with a face of slot " + face.slot());
					}
				}

				boolean split = block == VeneerRegistry.SPLIT_FRAME_SLOPE || block == VeneerRegistry.SPLIT_FRAME_VERTICAL_SLOPE;

				if (perSlot[0] != 5 || perSlot[1] != (split ? 5 : 0)) {
					errors.add(state + " has " + perSlot[0] + " + " + perSlot[1] + " faces");
				}

				// Everything drawn can be clicked: the (stepped) outline shape covers every vertex of the real faces.
				List<net.minecraft.world.phys.AABB> boxes = state.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();

				for (var face : faces) {
					float[] p = face.pos();

					for (int i = 0; i < 4; i++) {
						var vertex = new net.minecraft.world.phys.Vec3(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]);

						if (boxes.stream().noneMatch(box -> box.inflate(1e-6).contains(vertex))) {
							errors.add(state + " outline shape doesn't cover " + vertex);
						}
					}
				}

				// The drawn outline: a triangular prism has 9 edges, a split cube 12 plus the 2 diagonals.
				int edges = io.github.trini3.veneer.client.SlopeOutline.edges(state).length / 6;

				if (edges != (split ? 14 : 9)) {
					errors.add(state + " outline has " + edges + " edges");
				}

				// The stepped JSON model (items, breaking overlay): its steps overshoot the diagonal by half a pixel.
				var model = net.minecraft.client.Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
				List<net.minecraft.client.renderer.block.dispatch.BlockStateModelPart> parts = new java.util.ArrayList<>();
				model.collectParts(net.minecraft.util.RandomSource.create(1L), parts);
				int quads = 0;

				for (var part : parts) {
					for (int d = -1; d < 6; d++) {
						for (var quad : part.getQuads(d < 0 ? null : Direction.values()[d])) {
							quads++;
							int slot = quad.materialInfo().sprite().contents().name().getPath().endsWith("checkered_frame_dark") ? 1 : 0;
							float[] p = new float[12];

							for (int i = 0; i < 4; i++) {
								var v = quad.position(i);
								p[i * 3] = v.x();
								p[i * 3 + 1] = v.y();
								p[i * 3 + 2] = v.z();

								if (!inSlot(state, slot, v.x(), v.y(), v.z(), 0.035)) {
									errors.add(state + " JSON quad " + quad.direction() + " outside slot " + slot + " at " + v);
								}
							}

							double[] n = normal(p);
							double[] c = center(p);

							if (!inSlot(state, slot, c[0] - n[0] * 0.02, c[1] - n[1] * 0.02, c[2] - n[2] * 0.02, 0.035)) {
								errors.add(state + " JSON quad " + quad.direction() + " faces into its slot " + slot);
							}
						}
					}
				}

				if (quads == 0) {
					errors.add(state + " JSON model has no quads");
				}
			}
		}

		if (!errors.isEmpty()) {
			throw new AssertionError(errors.size() + " slope geometry errors, first ones: " + errors.subList(0, Math.min(8, errors.size())));
		}
	}

	/** Whether a block-local point is in a diagonal frame's slot, allowing {@code tolerance} past the diagonal. */
	private static boolean inSlot(BlockState state, int slot, double x, double y, double z, double tolerance) {
		Direction facing = state.getValue(Slopes.FACING);
		double side; // > 0 inside the slot-0 half

		if (state.hasProperty(Slopes.TOP)) {
			double depth = depth(facing, x, z);
			side = state.getValue(Slopes.TOP) ? y - (1 - depth) : depth - y;
		} else {
			side = depth(facing, x, z) + depth(facing.getClockWise(), x, z) - 1;
		}

		return slot == 0 ? side >= -tolerance : side <= tolerance;
	}

	private static double depth(Direction side, double x, double z) {
		return switch (side) {
			case NORTH -> 1 - z;
			case SOUTH -> z;
			case WEST -> 1 - x;
			default -> x;
		};
	}

	/** The quad's unit normal as the renderer computes it: (v2 - v0) x (v3 - v1). */
	private static double[] normal(float[] p) {
		double ax = p[6] - p[0], ay = p[7] - p[1], az = p[8] - p[2];
		double bx = p[9] - p[3], by = p[10] - p[4], bz = p[11] - p[5];
		double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
		double length = Math.sqrt(cx * cx + cy * cy + cz * cz);
		return new double[] {cx / length, cy / length, cz / length};
	}

	private static double[] center(float[] p) {
		return new double[] {(p[0] + p[3] + p[6] + p[9]) / 4, (p[1] + p[4] + p[7] + p[10]) / 4, (p[2] + p[5] + p[8] + p[11]) / 4};
	}

	/** Checker cells alternate on every axis, and the half-checkered block's solid half is always slot 0. */
	private static void checkCheckerSlots() {
		var half = (VeneerHalfCheckeredBlock) VeneerRegistry.HALF_CHECKERED_FRAME_BLOCK;
		BlockState up = half.defaultBlockState().setValue(VeneerHalfCheckeredBlock.FACING, Direction.UP);
		BlockState west = half.defaultBlockState().setValue(VeneerHalfCheckeredBlock.FACING, Direction.WEST);
		var slab = (io.github.trini3.veneer.block.VeneerHolder) VeneerRegistry.CHECKERED_FRAME_SLAB;
		BlockState topSlab = VeneerRegistry.CHECKERED_FRAME_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);

		boolean ok = Checker.slot(0.25, 0.25, 0.25) == 0 && Checker.slot(0.75, 0.25, 0.25) == 1
				&& Checker.slot(0.75, 0.75, 0.25) == 0 && Checker.slot(0.75, 0.75, 0.75) == 1
				&& half.slotForPoint(up, 0.75F, 0.25F, 0.25F) == 0 // solid bottom half
				&& half.slotForPoint(up, 0.25F, 0.75F, 0.25F) == 1 && half.slotForPoint(up, 0.75F, 0.75F, 0.25F) == 0
				&& half.slotForPoint(west, 0.75F, 0.75F, 0.25F) == 0 // solid east half
				&& half.slotForPoint(west, 0.25F, 0.75F, 0.25F) == 1
				&& slab.slotForPoint(topSlab, 0.25F, 0.75F, 0.25F) == 1;

		if (!ok) {
			throw new AssertionError("Checkered slot layout is wrong");
		}
	}

	private static void setBlock(TestSingleplayerContext sp, BlockPos pos, BlockState state) {
		sp.getServer().runOnServer(server -> sp.getConnection().getServerLevel().setBlockAndUpdate(pos, state));
	}

	private static void fill(TestSingleplayerContext sp, BlockPos pos, Block a, Block b) {
		sp.getServer().runOnServer(server -> {
			if (sp.getConnection().getServerLevel().getBlockEntity(pos) instanceof VeneerBlockEntity be) {
				if (a != null) be.set(0, a.defaultBlockState());
				if (b != null) be.set(1, b.defaultBlockState());
			} else {
				throw new AssertionError("No frame block entity at " + pos);
			}
		});
	}

	private static void assertSlot(TestSingleplayerContext sp, BlockPos pos, int slot, Block expected) {
		sp.getServer().runOnServer(server -> {
			if (!(sp.getConnection().getServerLevel().getBlockEntity(pos) instanceof VeneerBlockEntity be)) {
				throw new AssertionError("No frame block entity at " + pos);
			}

			BlockState actual = be.get(slot);
			boolean ok = expected == null ? actual == null : actual != null && actual.is(expected);

			if (!ok) {
				throw new AssertionError("Slot " + slot + " at " + pos + " expected " + expected + " but was " + actual);
			}
		});
	}
}
