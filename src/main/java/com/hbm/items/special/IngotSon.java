package com.hbm.items.special;

import com.hbm.lib.RefStrings;
import com.hbm.main.MainRegistry;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.List;

public class IngotSon extends Item {
	
	@Override
	public String getItemStackDisplayName(ItemStack stack) {
		switch(MainRegistry.polaroidID) {
			case 1:
			case 2:
				return I18nUtil.resolveKey("item.ingot_son.name.soonium");
			case 3:
			case 5:
				return I18nUtil.resolveKey("item.ingot_son.name.son");
			case 6:
			case 7:
				return I18nUtil.resolveKey("item.ingot_son.name.soninoninoninoni");
			case 8:
			case 10:
				return I18nUtil.resolveKey("item.ingot_son.name.sonium");
			case 11:
			case 12:
				return I18nUtil.resolveKey("item.ingot_son.name.onion");
			case 13:
			case 14:
				return I18nUtil.resolveKey("item.ingot_son.name.sooniun");
			case 15:
			case 16:
				return I18nUtil.resolveKey("item.ingot_son.name.bronion");
			case 17:
			case 18:
				return I18nUtil.resolveKey("item.ingot_son.name.brotato");
		}
		return I18nUtil.resolveKey("error.generic");
	}
	
	public static String getTexture() {
		switch(MainRegistry.polaroidID) {
			case 11:
			case 12:
				return "ingot_onion";
		}
		return RefStrings.MODID + "ingot_son";
	}
}
