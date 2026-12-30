package com.hbm.items.special;

import java.util.List;
import java.util.Locale;

import com.hbm.items.ItemCustomLore;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

/** Something for a duck or a goose to wear. Right-click to put it on, shears take it off. */
public class ItemDuckOutfit extends ItemCustomLore {

	/** The ordinals are saved with the duck, so new ones have to go to the end */
	public static enum DuckOutfit {
		NONE,
		HAZMAT,
		STEEL(10F, 0.5F),
		DESH(15F, 0.75F),
		SCHRABIDIUM(30F, 0.95F),
		CROWN,
		CAPE,
		TOP_HAT,
		ROYAL_CAPE;

		/** Same rules as for regular armor, see DamageResistanceHandler. Ducks are fragile, so these are rather generous. */
		public final float threshold;
		public final float resistance;
		private Item item;

		private DuckOutfit() {
			this(0F, 0F);
		}

		private DuckOutfit(float threshold, float resistance) {
			this.threshold = threshold;
			this.resistance = resistance;
		}

		public boolean isArmor() {
			return threshold > 0F || resistance > 0F;
		}

		public ItemStack getStack() {
			return item == null ? null : new ItemStack(item);
		}

		public String getTexture(boolean goose) {
			return "textures/entity/" + (goose ? "goose_" : "duck_") + (this.isArmor() ? "armor_" : "") + this.name().toLowerCase(Locale.US) + ".png";
		}

		public static DuckOutfit get(int id) {
			return id >= 0 && id < values().length ? values()[id] : NONE;
		}
	}

	public final DuckOutfit outfit;

	public ItemDuckOutfit(DuckOutfit outfit) {
		this.outfit = outfit;
		outfit.item = this;
		this.setMaxStackSize(1);
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		super.addInformation(stack, player, list, ext);

		if(outfit.isArmor()) {
			list.add(EnumChatFormatting.DARK_PURPLE + I18nUtil.resolveKey("damage.item"));
			list.add(I18nUtil.resolveKey("item.duck_armor.resistance") + ": " + outfit.threshold + "/" + Math.round(outfit.resistance * 100F) + "%");
		}
	}
}
