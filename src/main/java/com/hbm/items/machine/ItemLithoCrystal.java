package com.hbm.items.machine;

import java.util.List;

import com.hbm.config.ElectronicsConfig;
import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.lib.RefStrings;
import com.hbm.util.ChipQuality;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;

/** A crystal (die) cut from a finished wafer. meta = kind * 5 + quality */
public class ItemLithoCrystal extends Item {

	@SideOnly(Side.CLIENT) private IIcon[] qualityIcons;

	public ItemLithoCrystal() {
		this.setHasSubtypes(true);
		this.setMaxDamage(0);
	}

	@Override
	public String getItemStackDisplayName(ItemStack stack) {
		CrystalKind kind = LithographyRecipes.crystalKind(stack.getItemDamage());
		return I18nUtil.resolveKey("item.litho_crystal.name", I18nUtil.resolveKey(kind.getUnlocalized()));
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		ChipQuality q = LithographyRecipes.crystalQuality(stack.getItemDamage());
		list.add(q.color + I18nUtil.resolveKey(q.getUnlocalized()));
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void getSubItems(Item item, CreativeTabs tab, List list) {
		for(CrystalKind kind : CrystalKind.values()) {
			if(kind.isCursed() && !ElectronicsConfig.cursedChips) continue;
			for(ChipQuality q : LithographyRecipes.finalQualities(kind)) {
				list.add(new ItemStack(item, 1, LithographyRecipes.encodeCrystal(kind, q)));
			}
		}
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerIcons(IIconRegister reg) {
		this.itemIcon = reg.registerIcon(RefStrings.MODID + ":litho_crystal");
		ChipQuality[] all = ChipQuality.values();
		this.qualityIcons = new IIcon[all.length];
		for(int i = 0; i < all.length; i++) {
			this.qualityIcons[i] = reg.registerIcon(RefStrings.MODID + ":litho_quality_" + all[i].name().toLowerCase(java.util.Locale.US));
		}
	}

	@Override @SideOnly(Side.CLIENT) public boolean requiresMultipleRenderPasses() { return true; }

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIconFromDamageForRenderPass(int meta, int pass) {
		return pass == 0 ? this.itemIcon : qualityIcons[LithographyRecipes.crystalQuality(meta).ordinal()];
	}

	@Override
	@SideOnly(Side.CLIENT)
	public int getColorFromItemStack(ItemStack stack, int pass) {
		// the damaged crack is a gray overlay: tinted with the kind colour it reads as a darker crack in the same crystal
		if(pass == 0 || LithographyRecipes.crystalQuality(stack.getItemDamage()) == com.hbm.util.ChipQuality.DAMAGED) return LithographyRecipes.crystalKind(stack.getItemDamage()).color;
		return 0xFFFFFF;
	}
}
