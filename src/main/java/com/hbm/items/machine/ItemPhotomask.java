package com.hbm.items.machine;

import java.util.List;

import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.items.ItemEnumMulti;
import com.hbm.lib.RefStrings;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IIcon;

/** Photomask for one crystal kind (meta = kind). A reusable tool like a blueprint: it does not wear out. */
public class ItemPhotomask extends ItemEnumMulti {

	@SideOnly(Side.CLIENT) private IIcon markIcon;

	public ItemPhotomask() {
		super(CrystalKind.class, false, false);
		this.setMaxStackSize(1);
	}

	public static CrystalKind getKind(ItemStack stack) {
		return CrystalKind.byOrdinal(stack.getItemDamage());
	}

	@Override
	public String getItemStackDisplayName(ItemStack stack) {
		return I18nUtil.resolveKey("item.photomask.name", I18nUtil.resolveKey(getKind(stack).getUnlocalized()));
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		list.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.maskReusable"));
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerIcons(IIconRegister reg) {
		super.registerIcons(reg);
		this.markIcon = reg.registerIcon(RefStrings.MODID + ":photomask_mark");
	}

	@Override @SideOnly(Side.CLIENT) public boolean requiresMultipleRenderPasses() { return true; }

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIconFromDamageForRenderPass(int meta, int pass) {
		return pass == 0 ? this.itemIcon : markIcon;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public int getColorFromItemStack(ItemStack stack, int pass) {
		return pass == 0 ? 0xFFFFFF : getKind(stack).color;
	}
}
