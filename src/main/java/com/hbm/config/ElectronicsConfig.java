package com.hbm.config;

import net.minecraftforge.common.config.Configuration;

/**
 * Electronics rework. The fields hold the effective values: an option whose prerequisite is off is off too.
 * Blocks, items and chip metadata stay registered either way, so changing an option never breaks a world.
 */
public class ElectronicsConfig {

	public static boolean photolithography = true;
	public static boolean cursedChips = true;
	public static boolean ae2StorageChips = true;
	public static boolean ocChipRecipes = true;
	public static boolean ocChipQuality = true;
	public static boolean ocOverclocking = true;
	public static boolean meDataBridge = true;
	public static int meBridgeItemsPerBlock = 64;

	public static void loadFromConfig(Configuration config) {

		final String CATEGORY = CommonConfig.CATEGORY_ELECTRONICS;
		config.setCategoryComment(CATEGORY, "Electronics rework: photolithography, chip quality for OpenComputers and the ME Data Bridge.\n"
				+ "Turning something off brings back the recipes and behavior from before the rework. Has to match between server and clients.\n"
				+ "Recipe files customized in hbmRecipes take priority over the recipe changes made here.");

		boolean enabled = CommonConfig.createConfigBool(config, CATEGORY, "21.00_enabled", "Master switch, false turns off everything in this category", true);
		photolithography = CommonConfig.createConfigBool(config, CATEGORY, "21.01_photolithography", "Advanced chips are made from wafers in the lithograph. False brings back the direct chip recipes in the assembly machine (precision assembler in 528 mode) and also turns off 21.02 to 21.06, which need lithography chips", true);
		cursedChips = CommonConfig.createConfigBool(config, CATEGORY, "21.02_cursedChips", "The hidden digamma branch of photolithography", true);
		ae2StorageChips = CommonConfig.createConfigBool(config, CATEGORY, "21.03_ae2StorageChips", "AE2 and AE2 Fluid Crafting storage components need lithography chips", true);
		ocChipRecipes = CommonConfig.createConfigBool(config, CATEGORY, "21.04_ocChipRecipes", "Tier 2 and 3 OpenComputers microchips need lithography chips. False also turns off 21.05 and 21.06", true);
		ocChipQuality = CommonConfig.createConfigBool(config, CATEGORY, "21.05_ocChipQuality", "OpenComputers parts take the quality of their worst chip, which changes their performance. False makes every part run at OpenComputers' own values and also turns off 21.06", true);
		ocOverclocking = CommonConfig.createConfigBool(config, CATEGORY, "21.06_ocOverclocking", "Perfect OpenComputers parts can be overclocked with tantalum capacitors", true);
		meDataBridge = CommonConfig.createConfigBool(config, CATEGORY, "21.07_meDataBridge", "The ME Data Bridge, which stores AE2 items as data on OpenComputers drives. When false it cannot be crafted, and bridges that already exist only give items back and take no new ones", true);
		meBridgeItemsPerBlock = Math.max(1, CommonConfig.createConfigInt(config, CATEGORY, "21.08_meBridgeItemsPerBlock", "How many items one 1 KB data block of the ME Data Bridge stands for: more items need fewer drives. "
				+ "Changing it in an existing world makes every bridge store all its data again: item types are frozen until their new blocks are on the drives", 64, 1, 1_000_000));

		photolithography &= enabled;
		meDataBridge &= enabled;
		cursedChips &= photolithography;
		ae2StorageChips &= photolithography;
		ocChipRecipes &= photolithography;
		ocChipQuality &= ocChipRecipes;
		ocOverclocking &= ocChipQuality;
	}
}
