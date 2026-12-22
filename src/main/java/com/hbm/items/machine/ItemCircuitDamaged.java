package com.hbm.items.machine;

import java.util.List;

import com.hbm.config.ElectronicsConfig;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemCircuit.EnumCircuitType;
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
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IIcon;

/**
 * A damaged chip, meta = the {@link EnumCircuitType} of the chip it would have been. A separate item so that no
 * regular recipe accepts it; only tier 1-2 OpenComputers parts and recycling do.
 */
public class ItemCircuitDamaged extends Item {

	@SideOnly(Side.CLIENT) private IIcon crackIcon;

	public ItemCircuitDamaged() {
		this.setHasSubtypes(true);
		this.setMaxDamage(0);
	}

	@Override
	public String getItemStackDisplayName(ItemStack stack) {
		ItemStack chip = new ItemStack(ModItems.circuit, 1, stack.getItemDamage());
		return I18nUtil.resolveKey("item.circuit_damaged.name", chip.getDisplayName());
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		list.add(ChipQuality.DAMAGED.color + I18nUtil.resolveKey(ChipQuality.DAMAGED.getUnlocalized()));
		// only the logic chip has a use as it is (tier 2 microchips), every other damaged chip is recycled
		for(String line : I18nUtil.resolveKeyArray(stack.getItemDamage() == EnumCircuitType.CHIP_LOGIC.ordinal() ? "lithography.damagedHint.logic" : "lithography.damagedHint")) list.add(EnumChatFormatting.GRAY + line);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void getSubItems(Item item, CreativeTabs tab, List list) {
		for(EnumCircuitType type : EnumCircuitType.values()) {
			if(ChipQuality.isChip(type.ordinal()) && type != EnumCircuitType.CHIP && (ElectronicsConfig.cursedChips || type != EnumCircuitType.CHIP_DIGAMMA)) list.add(new ItemStack(item, 1, type.ordinal()));
		}
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerIcons(IIconRegister reg) {
		this.crackIcon = reg.registerIcon(RefStrings.MODID + ":circuit_damaged_overlay");
		this.itemIcon = crackIcon;
	}

	@Override @SideOnly(Side.CLIENT) public boolean requiresMultipleRenderPasses() { return true; }

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIconFromDamageForRenderPass(int meta, int pass) {
		return pass == 0 ? ModItems.circuit.getIconFromDamage(meta) : crackIcon;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public int getColorFromItemStack(ItemStack stack, int pass) {
		return pass == 0 ? 0xA09080 : 0xFFFFFF;
	}
}
