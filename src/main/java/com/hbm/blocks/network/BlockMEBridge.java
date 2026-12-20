package com.hbm.blocks.network;

import java.util.List;

import com.hbm.blocks.IBlockMulti;
import com.hbm.blocks.ITooltipProvider;
import com.hbm.lib.RefStrings;
import com.hbm.tileentity.machine.TileEntityMEBridge;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;

/** ME Data Bridge, metadata 0-2 = tier 1-3. */
public class BlockMEBridge extends BlockContainer implements ITooltipProvider, IBlockMulti {

	@Override public int getSubCount() { return 3; }

	@SideOnly(Side.CLIENT) private IIcon[] icons;
	@SideOnly(Side.CLIENT) private IIcon top;

	public BlockMEBridge() {
		super(Material.iron);
	}

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		return new TileEntityMEBridge();
	}

	@Override
	public int damageDropped(int meta) {
		return meta;
	}

	/** Drops are made in breakBlock, with the whole index in the item: breaking a bridge never loses items */
	@Override
	public int quantityDropped(java.util.Random rand) {
		return 0;
	}

	@Override
	public void breakBlock(World world, int x, int y, int z, net.minecraft.block.Block block, int meta) {
		if(!world.isRemote) {
			TileEntity te = world.getTileEntity(x, y, z);
			ItemStack drop = new ItemStack(this, 1, meta);
			if(te instanceof TileEntityMEBridge && !((TileEntityMEBridge) te).getStorage().isEmpty()) {
				drop.stackTagCompound = new net.minecraft.nbt.NBTTagCompound();
				drop.stackTagCompound.setTag(DATA_KEY, ((TileEntityMEBridge) te).writeDropData());
			}
			net.minecraft.entity.item.EntityItem item = new net.minecraft.entity.item.EntityItem(world, x + 0.5, y + 0.5, z + 0.5, drop);
			item.delayBeforeCanPickup = 10;
			world.spawnEntityInWorld(item);
		}
		super.breakBlock(world, x, y, z, block, meta);
	}

	public static final String DATA_KEY = "bridgeData";

	@Override
	public void onBlockPlacedBy(World world, int x, int y, int z, net.minecraft.entity.EntityLivingBase placer, ItemStack stack) {
		super.onBlockPlacedBy(world, x, y, z, placer, stack);
		if(world.isRemote || !stack.hasTagCompound() || !stack.stackTagCompound.hasKey(DATA_KEY)) return;
		TileEntity te = world.getTileEntity(x, y, z);
		if(te instanceof TileEntityMEBridge) ((TileEntityMEBridge) te).readDropData(stack.stackTagCompound.getCompoundTag(DATA_KEY));
	}

	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		if(!player.isSneaking() || player.getHeldItem() != null) return false;
		if(!world.isRemote) {
			TileEntity te = world.getTileEntity(x, y, z);
			if(te instanceof TileEntityMEBridge) ((TileEntityMEBridge) te).onPlayerWriteOff(player);
		}
		return true;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void getSubBlocks(Item item, CreativeTabs tab, List list) {
		for(int i = 0; i < 3; i++) list.add(new ItemStack(item, 1, i));
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerBlockIcons(IIconRegister reg) {
		this.icons = new IIcon[3];
		if(cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")) {
			// an AE2 device, so it wears AE2's own textures (referenced from the AE2 jar, nothing is copied):
			// drive bay sides, the storage colour of the tier on top (1k orange, 64k cyan, 4096k purple)
			String[] tops = new String[] {"BlockCraftingStorage", "BlockCraftingStorage64k", "BlockCraftingStorage4096k"};
			for(int i = 0; i < 3; i++) icons[i] = reg.registerIcon("appliedenergistics2:" + tops[i]);
			this.top = reg.registerIcon("appliedenergistics2:BlockIOPortSide");
			this.bottom = reg.registerIcon("appliedenergistics2:BlockDriveBottom");
		} else {
			for(int i = 0; i < 3; i++) icons[i] = reg.registerIcon(RefStrings.MODID + ":me_bridge_" + (i + 1));
			this.top = reg.registerIcon(RefStrings.MODID + ":me_bridge_top");
			this.bottom = this.top;
		}
	}

	@SideOnly(Side.CLIENT) private IIcon bottom;

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIcon(int side, int meta) {
		int tier = Math.max(0, Math.min(2, meta));
		if(cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")) return side == 0 ? bottom : side == 1 ? icons[tier] : top;
		return side < 2 ? top : icons[tier];
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		int tier = Math.max(0, Math.min(2, stack.getItemDamage()));
		list.add(EnumChatFormatting.GOLD + I18nUtil.resolveKey("tile.machine_me_bridge.tier", tier + 1));
		list.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("tile.machine_me_bridge.types", TileEntityMEBridge.MAX_TYPES[tier]));
		list.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("tile.machine_me_bridge.cache", TileEntityMEBridge.CACHE_BYTES[tier] / 1024));
		for(String line : I18nUtil.resolveKeyArray("tile.machine_me_bridge.desc")) list.add(EnumChatFormatting.DARK_GRAY + line);
		if(stack.hasTagCompound() && stack.stackTagCompound.hasKey(DATA_KEY)) {
			int types = stack.stackTagCompound.getCompoundTag(DATA_KEY).getCompoundTag("bridge").getTagList("types", 10).tagCount();
			list.add(EnumChatFormatting.YELLOW + I18nUtil.resolveKey("tile.machine_me_bridge.carries", types));
		}
	}
}
