package com.hbm.blocks.machine.rbmk;

import java.util.List;
import java.util.Random;

import com.hbm.blocks.IBlockMulti;
import com.hbm.items.ModItems;
import com.hbm.lib.RefStrings;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;

/** Pieces of the upper biological shield, the metadata is the ordinal of the ColumnType it used to cover */
public class RBMKShield extends Block implements IBlockMulti {

	public static final int SCORCHED = 15;

	private static final String[] TEXTURES = {
			"rbmk_blank_cover_top", "rbmk_element_cover_top", "rbmk_element_reasim_cover_top", "rbmk_control_top", "rbmk_control_auto_top",
			"rbmk_boiler_cover_top", "rbmk_moderator_cover_top", "rbmk_absorber_cover_top", "rbmk_reflector_cover_top", "rbmk_outgasser_cover_top",
			"rbmk_outgasser_cover_top", "rbmk_storage_cover_top", "rbmk_cooler_cover_top", "rbmk_heater_cover_top", "rbmk_blank_cover_top",
			"rbmk_debris_burning"
	};

	@SideOnly(Side.CLIENT) private IIcon[] icons;

	public RBMKShield() {
		super(Material.iron);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerBlockIcons(IIconRegister reg) {
		this.icons = new IIcon[TEXTURES.length];
		for(int i = 0; i < TEXTURES.length; i++) this.icons[i] = reg.registerIcon(RefStrings.MODID + ":rbmk/" + TEXTURES[i]);
		this.blockIcon = this.icons[0];
	}

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIcon(int side, int meta) {
		return this.icons[this.rectify(meta)];
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void getSubBlocks(Item item, CreativeTabs tab, List list) {
		for(int i = 0; i < this.getSubCount(); i++) list.add(new ItemStack(item, 1, i));
	}

	@Override public int getSubCount() { return TEXTURES.length; }
	@Override public Item getItemDropped(int meta, Random rand, int fortune) { return ModItems.debris_metal; }
}
