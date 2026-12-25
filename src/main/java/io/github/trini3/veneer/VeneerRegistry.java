package io.github.trini3.veneer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;

import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;

import io.github.trini3.veneer.block.*;

public final class VeneerRegistry {
	private static final List<Block> FRAMES = new ArrayList<>();
	private static final List<Item> ITEMS = new ArrayList<>();

	public static final Block FRAME_BLOCK = register("frame_block", VeneerFullBlock::new, solidProps(Blocks.OAK_PLANKS));
	public static final Block FRAME_SLAB = register("frame_slab", VeneerSlabBlock::new, solidProps(Blocks.OAK_SLAB));
	public static final Block FRAME_PANEL = register("frame_panel", VeneerPanelBlock::new, solidProps(Blocks.OAK_SLAB));
	public static final Block FRAME_STAIRS = register("frame_stairs", p -> new VeneerStairBlock(Blocks.OAK_PLANKS.defaultBlockState(), p), solidProps(Blocks.OAK_STAIRS));
	public static final Block FRAME_CORNER = register("frame_corner", VeneerCornerBlock::block, solidProps(Blocks.OAK_PLANKS));
	public static final Block FRAME_CORNER_SLAB = register("frame_corner_slab", VeneerCornerBlock::slab, solidProps(Blocks.OAK_SLAB));
	public static final Block FRAME_QUARTER_SLAB = register("frame_quarter_slab", VeneerQuarterSlabBlock::new, solidProps(Blocks.OAK_SLAB));
	public static final Block FRAME_HORIZONTAL_QUARTER = register("frame_horizontal_quarter", VeneerHorizontalQuarterBlock::new, solidProps(Blocks.OAK_SLAB));
	public static final Block FRAME_VERTICAL_QUARTER = register("frame_vertical_quarter", VeneerVerticalQuarterBlock::new, solidProps(Blocks.OAK_SLAB));
	public static final Block FRAME_EIGHTH = register("frame_eighth", VeneerEighthBlock::new, solidProps(Blocks.OAK_SLAB));
	public static final Block FRAME_HALF_STAIRS = register("frame_half_stairs", VeneerHalfStairBlock::new, solidProps(Blocks.OAK_STAIRS));
	// Diagonal frames. Two single slopes placed together turn into the split block (looked up lazily).
	public static final Block FRAME_SLOPE = register("frame_slope", p -> new VeneerSlopeBlock(p, () -> VeneerRegistry.SPLIT_FRAME_SLOPE), solidProps(Blocks.OAK_STAIRS));
	public static final Block FRAME_VERTICAL_SLOPE = register("frame_vertical_slope", p -> new VeneerVerticalSlopeBlock(p, () -> VeneerRegistry.SPLIT_FRAME_VERTICAL_SLOPE), solidProps(Blocks.OAK_STAIRS));
	public static final Block SPLIT_FRAME_SLOPE = register("split_frame_slope", VeneerSplitSlopeBlock::new, solidProps(Blocks.OAK_PLANKS));
	public static final Block SPLIT_FRAME_VERTICAL_SLOPE = register("split_frame_vertical_slope", VeneerSplitVerticalSlopeBlock::new, solidProps(Blocks.OAK_PLANKS));
	public static final Block FRAME_WALL = register("frame_wall", VeneerWallBlock::new, props(Blocks.OAK_PLANKS).forceSolidOn());
	public static final Block FRAME_FENCE = register("frame_fence", VeneerFenceBlock::new, props(Blocks.OAK_FENCE));
	public static final Block FRAME_FENCE_GATE = register("frame_fence_gate", p -> new VeneerFenceGateBlock(WoodType.OAK, p), props(Blocks.OAK_FENCE_GATE));
	public static final Block FRAME_DOOR = register("frame_door", p -> new VeneerDoorBlock(BlockSetType.DEFAULT_WOOD, p), props(Blocks.OAK_DOOR), DoubleHighBlockItem::new);
	public static final Block FRAME_TRAPDOOR = register("frame_trapdoor", p -> new VeneerTrapDoorBlock(BlockSetType.DEFAULT_WOOD, p), props(Blocks.OAK_TRAPDOOR));
	public static final Block FRAME_PRESSURE_PLATE = register("frame_pressure_plate", p -> new VeneerPressurePlateBlock(BlockSetType.DEFAULT_WOOD, p), props(Blocks.OAK_PRESSURE_PLATE));
	public static final Block FRAME_BUTTON = register("frame_button", p -> new VeneerButtonBlock(BlockSetType.DEFAULT_WOOD, 30, p), props(Blocks.OAK_BUTTON));
	public static final Block FRAME_PANE = register("frame_pane", VeneerPaneBlock::new, props(Blocks.OAK_FENCE));

	// Windows and framed glass: glass in a frame that takes on the look of the block put in it.
	public static final Block FRAMED_WINDOW = register("framed_window", VeneerWindowBlock::plain, props(Blocks.GLASS));
	public static final Block GRID_FRAMED_WINDOW = register("grid_framed_window", VeneerWindowBlock::grid, props(Blocks.GLASS));
	public static final Block FRAMED_WINDOW_PANE = register("framed_window_pane", VeneerWindowPaneBlock::plain, props(Blocks.GLASS_PANE));
	public static final Block GRID_FRAMED_WINDOW_PANE = register("grid_framed_window_pane", VeneerWindowPaneBlock::grid, props(Blocks.GLASS_PANE));
	public static final Block FRAMED_GLASS = register("framed_glass", VeneerFramedGlassBlock::plain, props(Blocks.GLASS));
	public static final Block GRID_FRAMED_GLASS = register("grid_framed_glass", VeneerFramedGlassBlock::grid, props(Blocks.GLASS));

	// Checkered frames: two appearances in a 2x2x2 checkerboard (see Checker).
	public static final Block CHECKERED_FRAME_BLOCK = register("checkered_frame_block", VeneerCheckeredBlock::new, solidProps(Blocks.OAK_PLANKS));
	public static final Block HALF_CHECKERED_FRAME_BLOCK = register("half_checkered_frame_block", VeneerHalfCheckeredBlock::new, solidProps(Blocks.OAK_PLANKS));
	public static final Block CHECKERED_FRAME_SLAB = register("checkered_frame_slab", VeneerCheckeredSlabBlock::new, solidProps(Blocks.OAK_SLAB));
	public static final Block CHECKERED_FRAME_PANEL = register("checkered_frame_panel", VeneerCheckeredPanelBlock::new, solidProps(Blocks.OAK_SLAB));

	// Glowing frames always give off glowstone-level light, whatever they hold.
	public static final Block GLOWING_FRAME_BLOCK = register("glowing_frame_block", VeneerFullBlock::new, glowing(solidProps(Blocks.OAK_PLANKS)));
	public static final Block GLOWING_FRAME_SLAB = register("glowing_frame_slab", VeneerSlabBlock::new, glowing(solidProps(Blocks.OAK_SLAB)));
	public static final Block GLOWING_FRAME_STAIRS = register("glowing_frame_stairs", p -> new VeneerStairBlock(Blocks.OAK_PLANKS.defaultBlockState(), p), glowing(solidProps(Blocks.OAK_STAIRS)));

	public static final BlockEntityType<VeneerBlockEntity> VENEER_BLOCK_ENTITY = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE,
			Veneer.id("frame"),
			FabricBlockEntityTypeBuilder.create(VeneerBlockEntity::new, FRAMES.toArray(Block[]::new)).build()
	);

	public static final ResourceKey<CreativeModeTab> TAB = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Veneer.id("frames"));

	private VeneerRegistry() {
	}

	/**
	 * Thin shapes copy their vanilla oak counterpart and never occlude. They glow like the block inside.
	 */
	private static BlockBehaviour.Properties props(Block base) {
		return BlockBehaviour.Properties.ofFullCopy(base).noOcclusion().lightLevel(VeneerProps::lightLevel);
	}

	/**
	 * Solid shapes (block, slab, vertical slab, stairs) can occlude: whether they do depends on the block inside,
	 * see {@link VeneerProps#OPAQUE}.
	 */
	private static BlockBehaviour.Properties solidProps(Block base) {
		return BlockBehaviour.Properties.ofFullCopy(base).lightLevel(VeneerProps::lightLevel);
	}

	private static BlockBehaviour.Properties glowing(BlockBehaviour.Properties properties) {
		return VeneerProps.fixedLight(properties, 15);
	}

	private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		return register(name, factory, properties, BlockItem::new);
	}

	private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties,
			BiFunction<Block, Item.Properties, Item> itemFactory) {
		ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, Veneer.id(name));
		Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey, factory.apply(properties.setId(blockKey)));

		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, Veneer.id(name));
		Item item = Registry.register(BuiltInRegistries.ITEM, itemKey, itemFactory.apply(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));

		FRAMES.add(block);
		ITEMS.add(item);
		return block;
	}

	public static List<Block> frames() {
		return List.copyOf(FRAMES);
	}

	public static void init() {
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, TAB, FabricCreativeModeTab.builder()
				.title(Component.translatable("itemGroup.veneer.frames"))
				.icon(() -> new ItemStack(FRAME_BLOCK))
				.displayItems((context, entries) -> ITEMS.forEach(entries::accept))
				.build());
	}
}
