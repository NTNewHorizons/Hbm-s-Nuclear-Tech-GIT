package com.hbm.items.special;

import java.util.List;

import com.hbm.items.ModItems;
import com.hbm.items.special.ItemSingularity.EnumSingularityType;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;

/** Keeps singularities from before the metadata rework loadable and turns them into their new counterpart. */
public class ItemSingularityLegacy extends Item {

	public final EnumSingularityType type;

	public ItemSingularityLegacy(EnumSingularityType type) {
		this.type = type;
		this.setMaxStackSize(1);
		this.setCreativeTab(null);
	}

	public ItemStack convert(ItemStack stack) {
		return new ItemStack(ModItems.singularity, stack.stackSize, type.ordinal());
	}

	@Override
	public void onUpdate(ItemStack stack, World world, Entity entity, int slot, boolean isHeld) {
		if(world.isRemote || !(entity instanceof EntityPlayer)) return;
		IInventory inv = ((EntityPlayer) entity).inventory;
		if(slot >= 0 && slot < inv.getSizeInventory() && inv.getStackInSlot(slot) == stack) {
			inv.setInventorySlotContents(slot, convert(stack));
		}
	}

	@Override
	public boolean onEntityItemUpdate(EntityItem entity) {
		if(!entity.worldObj.isRemote) entity.setEntityItemStack(convert(entity.getEntityItem()));
		return false;
	}

	@Override
	public String getItemStackDisplayName(ItemStack stack) {
		return convert(stack).getDisplayName();
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean bool) {
		list.add(EnumChatFormatting.YELLOW + I18nUtil.resolveKey("item.singularity.legacy.desc"));
	}
}
