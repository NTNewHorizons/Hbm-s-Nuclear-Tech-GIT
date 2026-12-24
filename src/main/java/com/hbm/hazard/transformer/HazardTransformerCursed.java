package com.hbm.hazard.transformer;

import java.util.List;

import com.hbm.hazard.HazardEntry;
import com.hbm.hazard.HazardRegistry;
import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.util.ChipQuality;

import net.minecraft.item.ItemStack;

/** Cursed (digamma lithography) wafers, crystals, chips and the computer parts made from them give off a little digamma. */
public class HazardTransformerCursed extends HazardTransformerBase {

	public static final float DIGAMMA_PER_ITEM = 0.0005F;

	@Override
	public void transformPre(ItemStack stack, List<HazardEntry> entries) { }

	@Override
	public void transformPost(ItemStack stack, List<HazardEntry> entries) {
		if(stack == null) return;
		boolean cursed = ChipQuality.of(stack) == ChipQuality.CURSED;
		if(!cursed && stack.getItem() == ModItems.litho_crystal) cursed = LithographyRecipes.crystalQuality(stack.getItemDamage()) == ChipQuality.CURSED;
		if(!cursed && stack.getItem() == ModItems.litho_wafer) cursed = ItemLithoWafer.getQuality(stack) == ChipQuality.CURSED;
		if(cursed) entries.add(new HazardEntry(HazardRegistry.DIGAMMA, DIGAMMA_PER_ITEM));
	}
}
