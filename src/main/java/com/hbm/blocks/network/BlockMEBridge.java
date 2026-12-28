package com.hbm.blocks.network;

import java.util.ArrayList;
import java.util.List;

import com.hbm.blocks.ITooltipProvider;
import com.hbm.handler.mebridge.BridgeStorage;
import com.hbm.lib.RefStrings;
import com.hbm.tileentity.machine.TileEntityMEBridge;
import com.hbm.util.i18n.I18nUtil;

import api.hbm.block.IToolable;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.stats.StatList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;

/** ME Data Bridge: connects an AE2 network to an OpenComputers computer, which keeps the items as data on its drives. */
public class BlockMEBridge extends BlockContainer implements ITooltipProvider, IToolable {

	private static final boolean AE2_LOADED = Loader.isModLoaded("appliedenergistics2");

	@SideOnly(Side.CLIENT) private IIcon icon;
	@SideOnly(Side.CLIENT) private IIcon top;

	public BlockMEBridge() {
		super(Material.iron);
	}

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		return new TileEntityMEBridge();
	}

	/** Old tier 2 and 3 bridges (metadata 1, 2) are the same bridge now */
	@Override
	public int damageDropped(int meta) {
		return 0;
	}

	public static final String DATA_KEY = "bridgeData";

	/**
	 * The drop carries the id of the bridge's data (and a summary for the tooltip), never the index itself: that stays
	 * in the save (BridgeSavedData). Dropped like NTM's barrels: in onBlockHarvested while the tile still exists.
	 */
	@Override
	public ArrayList<ItemStack> getDrops(World world, int x, int y, int z, int meta, int fortune) {
		ArrayList<ItemStack> list = new ArrayList<>();
		ItemStack drop = new ItemStack(this, 1, 0);
		TileEntity te = world.getTileEntity(x, y, z);
		if(te instanceof TileEntityMEBridge && !world.isRemote) {
			TileEntityMEBridge bridge = (TileEntityMEBridge) te;
			int types = bridge.getStorage().getTypeCount();
			long items = bridge.getStorage().totalItems;
			String id = bridge.dropId();
			if(id != null) {
				NBTTagCompound data = new NBTTagCompound();
				data.setString("id", id);
				data.setInteger("types", types);
				data.setLong("items", items);
				drop.stackTagCompound = new NBTTagCompound();
				drop.stackTagCompound.setTag(DATA_KEY, data);
			}
		}
		list.add(drop);
		return list;
	}

	@Override
	public void onBlockHarvested(World world, int x, int y, int z, int meta, EntityPlayer player) {
		if(!player.capabilities.isCreativeMode) {
			harvesters.set(player);
			this.dropBlockAsItem(world, x, y, z, meta, 0);
			harvesters.set(null);
		}
	}

	/** Dropped in onBlockHarvested already */
	@Override
	public void harvestBlock(World world, EntityPlayer player, int x, int y, int z, int meta) {
		player.addStat(StatList.mineBlockStatArray[getIdFromBlock(this)], 1);
		player.addExhaustion(0.025F);
	}

	/** Explosions always drop it: it may hold a whole ME network's items */
	@Override
	public void dropBlockAsItemWithChance(World world, int x, int y, int z, int meta, float chance, int fortune) {
		super.dropBlockAsItemWithChance(world, x, y, z, meta, 1F, fortune);
	}

	@Override
	public void breakBlock(World world, int x, int y, int z, net.minecraft.block.Block block, int meta) {
		if(!world.isRemote) {
			TileEntity te = world.getTileEntity(x, y, z);
			if(te instanceof TileEntityMEBridge) ((TileEntityMEBridge) te).releaseData(); // creative or removed otherwise: unbind
		}
		super.breakBlock(world, x, y, z, block, meta);
	}

	@Override
	public void onBlockPlacedBy(World world, int x, int y, int z, net.minecraft.entity.EntityLivingBase placer, ItemStack stack) {
		super.onBlockPlacedBy(world, x, y, z, placer, stack);
		if(world.isRemote) return;
		TileEntity te = world.getTileEntity(x, y, z);
		if(!(te instanceof TileEntityMEBridge)) return;
		TileEntityMEBridge bridge = (TileEntityMEBridge) te;
		if(placer instanceof EntityPlayer) bridge.setOwner((EntityPlayer) placer);
		if(stack.hasTagCompound() && stack.stackTagCompound.hasKey(DATA_KEY)) {
			String id = stack.stackTagCompound.getCompoundTag(DATA_KEY).getString("id");
			bridge.adoptData(id);
		}
	}

	/** Screwdriver: programs may (not) change the rules and the priority */
	@Override
	public boolean onScrew(World world, EntityPlayer player, int x, int y, int z, int side, float fX, float fY, float fZ, ToolType tool) {
		if(tool != ToolType.SCREWDRIVER) return false;
		if(!world.isRemote) {
			TileEntity te = world.getTileEntity(x, y, z);
			if(te instanceof TileEntityMEBridge) ((TileEntityMEBridge) te).onPlayerTogglePolicy(player);
		}
		return true;
	}

	/** Right click with an empty hand: status; sneaking: write off lost types */
	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		if(player.getHeldItem() != null) return false;
		if(!world.isRemote) {
			TileEntity te = world.getTileEntity(x, y, z);
			if(te instanceof TileEntityMEBridge) {
				if(player.isSneaking()) ((TileEntityMEBridge) te).onPlayerWriteOff(player);
				else ((TileEntityMEBridge) te).onPlayerInspect(player);
			}
		}
		return true;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerBlockIcons(IIconRegister reg) {
		if(AE2_LOADED) {
			// an AE2 device, so it wears AE2's own textures (referenced from the AE2 jar, nothing is copied)
			this.icon = reg.registerIcon("appliedenergistics2:BlockCraftingStorage");
			this.top = reg.registerIcon("appliedenergistics2:BlockIOPortSide");
			this.bottom = reg.registerIcon("appliedenergistics2:BlockDriveBottom");
		} else {
			this.icon = reg.registerIcon(RefStrings.MODID + ":me_bridge_1");
			this.top = reg.registerIcon(RefStrings.MODID + ":me_bridge_top");
			this.bottom = this.top;
		}
	}

	@SideOnly(Side.CLIENT) private IIcon bottom;

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIcon(int side, int meta) {
		if(AE2_LOADED) return side == 0 ? bottom : side == 1 ? icon : top;
		return side < 2 ? top : icon;
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		list.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("tile.machine_me_bridge.capacity", BridgeStorage.itemsPerBlock(), BridgeStorage.BLOCK_BYTES / 1024));
		for(String line : I18nUtil.resolveKeyArray("tile.machine_me_bridge.desc")) list.add(EnumChatFormatting.DARK_GRAY + line);
		if(stack.hasTagCompound() && stack.stackTagCompound.hasKey(DATA_KEY)) {
			NBTTagCompound data = stack.stackTagCompound.getCompoundTag(DATA_KEY);
			list.add(EnumChatFormatting.YELLOW + I18nUtil.resolveKey("tile.machine_me_bridge.carries", data.getInteger("types"), data.getLong("items")));
		}
	}
}
