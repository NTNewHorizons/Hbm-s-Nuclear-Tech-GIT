package com.hbm.items.special;

import java.util.ArrayList;
import java.util.List;

import com.hbm.inventory.gui.GUIScreenClayTablet;
import com.hbm.inventory.recipes.PedestalRecipes;
import com.hbm.inventory.recipes.PedestalRecipes.PedestalRecipe;
import com.hbm.items.ModItems;
import com.hbm.main.MainRegistry;
import com.hbm.tileentity.IGUIProvider;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;

public class ItemClayTablet extends Item implements IGUIProvider {

	/** Tablets with a rite on them show one specific recipe in full instead of the scraps of a random one */
	public static final String KEY_RITE = "tabletRite";
	public static final String RITE_DUCK = "duck";
	public static final String RITE_GOOSE = "goose";

	public ItemClayTablet() {
		this.setMaxDamage(0);
		this.setMaxStackSize(1);
	}

	@Override
	public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
		if(!world.isRemote && !stack.hasTagCompound()) {
			stack.stackTagCompound = new NBTTagCompound();
			stack.stackTagCompound.setLong("tabletSeed", player.getRNG().nextLong());
		}
		if(world.isRemote) player.openGui(MainRegistry.instance, 0, world, 0, 0, 0);
		return stack;
	}

	public static ItemStack withRite(String rite) {
		ItemStack stack = new ItemStack(ModItems.clay_tablet);
		stack.stackTagCompound = new NBTTagCompound();
		stack.stackTagCompound.setLong("tabletSeed", 0L);
		stack.stackTagCompound.setString(KEY_RITE, rite);
		return stack;
	}

	/** Returns null for regular tablets */
	public static String getRite(ItemStack stack) {
		if(stack == null || !stack.hasTagCompound() || !stack.stackTagCompound.hasKey(KEY_RITE)) return null;
		return stack.stackTagCompound.getString(KEY_RITE);
	}

	/** Everything that can be used for the rite, there's more than one way to get a duck */
	public static List<PedestalRecipe> getRiteRecipes(String rite) {
		List<PedestalRecipe> found = new ArrayList();
		if(rite != null) for(PedestalRecipe recipe : PedestalRecipes.recipes) {
			if(recipe.output == null || recipe.output.getItem() != ModItems.spawn_duck) continue;
			if(rite.equals(ItemDuckFeather.isGoose(recipe.output) ? RITE_GOOSE : RITE_DUCK)) found.add(recipe);
		}
		return found;
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		String rite = getRite(stack);
		if(rite != null) list.add(EnumChatFormatting.YELLOW + I18nUtil.resolveKey("item.clay_tablet.rite." + rite));
	}

	@Override public Container provideContainer(int ID, EntityPlayer player, World world, int x, int y, int z) { return null; }

	@Override @SideOnly(Side.CLIENT)
	public Object provideGUI(int ID, EntityPlayer player, World world, int x, int y, int z) {
		return new GUIScreenClayTablet();
	}
}
