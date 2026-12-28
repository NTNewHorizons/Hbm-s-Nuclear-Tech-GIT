package com.hbm.items.machine;

import java.util.List;

import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.items.ModItems;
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

	public static int encode(CrystalKind kind, ChipQuality quality) {
		return kind.ordinal() * ChipQuality.META_RANGE + quality.ordinal();
	}

	public static ItemStack make(CrystalKind kind, ChipQuality quality, int amount) {
		return new ItemStack(ModItems.litho_crystal, amount, encode(kind, quality));
	}

	public static CrystalKind getKind(int meta) { return CrystalKind.byOrdinal(meta / ChipQuality.META_RANGE); }
	public static ChipQuality getQuality(int meta) { return ChipQuality.byOrdinal(meta % ChipQuality.META_RANGE); }

	@Override
	public String getItemStackDisplayName(ItemStack stack) {
		CrystalKind kind = getKind(stack.getItemDamage());
		return I18nUtil.resolveKey("item.litho_crystal.name", I18nUtil.resolveKey(kind.getUnlocalized()));
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		ChipQuality q = getQuality(stack.getItemDamage());
		list.add(q.color + I18nUtil.resolveKey(q.getUnlocalized()));
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void getSubItems(Item item, CreativeTabs tab, List list) {
		for(CrystalKind kind : CrystalKind.values()) {
			if(!kind.isEnabled()) continue;
			for(ChipQuality q : LithographyRecipes.finalQualities(kind)) {
				list.add(make(kind, q, 1));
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
			this.qualityIcons[i] = reg.registerIcon(RefStrings.MODID + ":litho_quality_" + LithographyRecipes.id(all[i]));
		}
	}

	@Override @SideOnly(Side.CLIENT) public boolean requiresMultipleRenderPasses() { return true; }

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIconFromDamageForRenderPass(int meta, int pass) {
		return pass == 0 ? this.itemIcon : qualityIcons[getQuality(meta).ordinal()];
	}

	@Override
	@SideOnly(Side.CLIENT)
	public int getColorFromItemStack(ItemStack stack, int pass) {
		// the damaged crack is a gray overlay: tinted with the kind colour it reads as a darker crack in the same crystal
		if(pass == 0 || getQuality(stack.getItemDamage()) == ChipQuality.DAMAGED) return getKind(stack.getItemDamage()).color;
		return 0xFFFFFF;
	}
}
