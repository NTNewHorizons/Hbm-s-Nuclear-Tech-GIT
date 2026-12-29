package com.hbm.blocks.network;

import api.hbm.block.IToolable;
import com.hbm.blocks.ICustomBlockHighlight;
import com.hbm.blocks.ILookOverlay;
import com.hbm.blocks.ITooltipProvider;
import com.hbm.handler.ae2.AE2FacadeHelper;
import com.hbm.handler.atmosphere.IBlockSealable;
import com.hbm.main.MainRegistry;
import com.hbm.tileentity.IGUIProvider;
import com.hbm.tileentity.network.IRadioTorchFacadeHost;
import com.hbm.tileentity.network.RadioTorchFacadeStorage;
import com.hbm.util.Compat;
import cpw.mods.fml.client.registry.RenderingRegistry;
import cpw.mods.fml.common.network.internal.FMLNetworkHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IIcon;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.client.event.DrawBlockHighlightEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerDestroyItemEvent;

import java.util.List;

/**
 * Base class for all torch-like RTTY blocks
 * @author hbm
 */
public abstract class RadioTorchBase extends BlockContainer implements IGUIProvider, ILookOverlay, ITooltipProvider, IToolable, ICustomBlockHighlight, IBlockSealable {

	private static final ThreadLocal<Integer> CURRENT_RENDER_PASS = new ThreadLocal<Integer>();
	public static final ThreadLocal<FacadeRenderState> FACADE_RENDER_STATE = new ThreadLocal<FacadeRenderState>();

	public static final class FacadeRenderState {
		public final Block block;
		public final int meta;
		public final int color;
		public final int facadeSide;
		public final boolean transparent;
		public final RadioTorchFacadeStorage storage;
		public final boolean breakingOverlay;

		public FacadeRenderState(Block block, int meta, int color, int facadeSide, boolean transparent, RadioTorchFacadeStorage storage, boolean breakingOverlay) {
			this.block = block;
			this.meta = meta;
			this.color = color;
			this.facadeSide = facadeSide;
			this.transparent = transparent;
			this.storage = storage;
			this.breakingOverlay = breakingOverlay;
		}
	}

	public RadioTorchBase() {
		super(Material.circuits);
	}

	public static int renderID = RenderingRegistry.getNextAvailableRenderId();

	public static int getCurrentRenderPass() {
		Integer pass = CURRENT_RENDER_PASS.get();
		return pass != null ? pass.intValue() : 0;
	}

	public static RadioTorchFacadeStorage getFacades(IBlockAccess world, int x, int y, int z) {
		if(world == null) return null;
		TileEntity te = world.getTileEntity(x, y, z);
		if(te instanceof IRadioTorchFacadeHost) {
			return ((IRadioTorchFacadeHost) te).getFacades();
		}
		return null;
	}

	public static AxisAlignedBB getTorchBounds(IBlockAccess world, int x, int y, int z) {
		int meta = world.getBlockMetadata(x, y, z) & 7;
		ForgeDirection dir = ForgeDirection.getOrientation(meta);

		return AxisAlignedBB.getBoundingBox(
				dir.offsetX == 1 ? 0.0D : 0.375D,
				dir.offsetY == 1 ? 0.0D : 0.375D,
				dir.offsetZ == 1 ? 0.0D : 0.375D,
				dir.offsetX == -1 ? 1.0D : 0.625D,
				dir.offsetY == -1 ? 1.0D : 0.625D,
				dir.offsetZ == -1 ? 1.0D : 0.625D
		);
	}

	@Override
	public int getRenderType() {
		return renderID;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public int getRenderBlockPass() {
		return AE2FacadeHelper.isLoaded() ? 1 : 0;
	}

	@Override
	public boolean canRenderInPass(int pass) {
		CURRENT_RENDER_PASS.set(pass);
		return pass == 0 || (pass == 1 && AE2FacadeHelper.isLoaded());
	}

	@Override
	public boolean isOpaqueCube() {
		return false;
	}

	@Override
	public boolean renderAsNormalBlock() {
		return false;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public int colorMultiplier(IBlockAccess world, int x, int y, int z) {
		FacadeRenderState state = FACADE_RENDER_STATE.get();
		if(state != null) {
			return state.color;
		}
		return super.colorMultiplier(world, x, y, z);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIcon(IBlockAccess world, int x, int y, int z, int side) {
		FacadeRenderState state = FACADE_RENDER_STATE.get();
		if(state != null) {
			IIcon icon = state.block.getIcon(side, state.meta);
			return icon != null ? icon : this.blockIcon;
		}

		RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
		if(facades != null && facades.hasFacade(side)) {
			Block fb = facades.getFacadeBlock(side);
			if(fb != null) {
				IIcon icon = fb.getIcon(side, facades.getFacadeMeta(side));
				if(icon != null) return icon;
			}
		}

		return super.getIcon(world, x, y, z, side);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public boolean shouldSideBeRendered(IBlockAccess world, int adjX, int adjY, int adjZ, int side) {
		FacadeRenderState state = FACADE_RENDER_STATE.get();
		if(state == null) {
			return true;
		}

		return shouldFacadeSideBeRendered(world, adjX, adjY, adjZ, side, state.facadeSide, state.transparent, state.storage, state.breakingOverlay);
	}

	@SideOnly(Side.CLIENT)
	public static boolean shouldFacadeSideBeRendered(IBlockAccess world, int adjX, int adjY, int adjZ, int side, int facadeSide, boolean transparent, RadioTorchFacadeStorage storage, boolean breakingOverlay) {
		// Inner face facing into the torch block cavity is always rendered.
		if(side == ForgeDirection.OPPOSITES[facadeSide]) {
			return true;
		}

		// Outer face flush with the block boundary.
		if(side == facadeSide) {
			if(breakingOverlay) return true;
			return !world.getBlock(adjX, adjY, adjZ).isOpaqueCube();
		}

		// Thin edge face perpendicular to facadeSide: cull internal mitered seams within the same block.
		boolean trimmedOnSide = ((facadeSide == 2 || facadeSide == 3) && (side == 0 || side == 1))
				|| ((facadeSide == 4 || facadeSide == 5) && (side == 0 || side == 1 || side == 2 || side == 3));
		if(trimmedOnSide && storage.hasFacade(side)) {
			boolean adjTransparent = storage.isFacadeTransparent(side);
			if(!adjTransparent || transparent) {
				return false;
			}
		}

		if(breakingOverlay) {
			return true;
		}

		// Cull thin edges flush against opaque neighbors or adjacent matching facades.
		if(world.getBlock(adjX, adjY, adjZ).isOpaqueCube()) {
			return false;
		}

		TileEntity neighborTile = world.getTileEntity(adjX, adjY, adjZ);
		if(neighborTile instanceof IRadioTorchFacadeHost) {
			RadioTorchFacadeStorage nStorage = ((IRadioTorchFacadeHost) neighborTile).getFacades();
			if(nStorage.hasFacade(facadeSide) && nStorage.isFacadeTransparent(facadeSide) == transparent) {
				return false;
			}
		} else if(AE2FacadeHelper.hasMatchingCableFacade(neighborTile, facadeSide, transparent)) {
			return false;
		}

		return true;
	}

	@Override
	public boolean isSideSolid(IBlockAccess world, int x, int y, int z, ForgeDirection side) {
		RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
		return facades != null && facades.hasFacade(side);
	}

	@Override
	public boolean isSealed(World world, int x, int y, int z) {
		TileEntity te = Compat.getTileStandard(world, x, y, z);
		return te instanceof IRadioTorchFacadeHost && ((IRadioTorchFacadeHost) te).getFacades().hasAnyFacade();
	}

	@Override
	public AxisAlignedBB getCollisionBoundingBoxFromPool(World world, int x, int y, int z) {
		RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
		if(facades == null || !facades.hasAnyFacade()) return null;

		double minX = 1.0D, minY = 1.0D, minZ = 1.0D;
		double maxX = 0.0D, maxY = 0.0D, maxZ = 0.0D;
		boolean found = false;

		for(int i = 0; i < 6; i++) {
			if(!facades.hasFacade(i)) continue;
			AxisAlignedBB box = facades.getFacadeBox(i);
			if(box == null) continue;
			if(box.minX < minX) minX = box.minX;
			if(box.minY < minY) minY = box.minY;
			if(box.minZ < minZ) minZ = box.minZ;
			if(box.maxX > maxX) maxX = box.maxX;
			if(box.maxY > maxY) maxY = box.maxY;
			if(box.maxZ > maxZ) maxZ = box.maxZ;
			found = true;
		}

		return found ? AxisAlignedBB.getBoundingBox(x + minX, y + minY, z + minZ, x + maxX, y + maxY, z + maxZ) : null;
	}

	@Override
	public void addCollisionBoxesToList(World world, int x, int y, int z, AxisAlignedBB mask, List list, Entity entity) {
		RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
		if(facades == null || !facades.hasAnyFacade()) return;

		for(int i = 0; i < 6; i++) {
			if(!facades.hasFacade(i)) continue;
			AxisAlignedBB box = facades.getFacadeBox(i);
			if(box == null) continue;
			AxisAlignedBB worldBox = box.getOffsetBoundingBox(x, y, z);
			if(mask.intersectsWith(worldBox)) {
				list.add(worldBox);
			}
		}
	}

	@Override
	public void setBlockBoundsBasedOnState(IBlockAccess world, int x, int y, int z) {
		AxisAlignedBB bounds = getTorchBounds(world, x, y, z);
		RadioTorchFacadeStorage facades = getFacades(world, x, y, z);

		if(facades != null && facades.hasAnyFacade()) {
			for(int i = 0; i < 6; i++) {
				if(!facades.hasFacade(i)) continue;
				AxisAlignedBB fBox = facades.getFacadeBox(i);
				if(fBox == null) continue;
				if(fBox.minX < bounds.minX) bounds.minX = fBox.minX;
				if(fBox.minY < bounds.minY) bounds.minY = fBox.minY;
				if(fBox.minZ < bounds.minZ) bounds.minZ = fBox.minZ;
				if(fBox.maxX > bounds.maxX) bounds.maxX = fBox.maxX;
				if(fBox.maxY > bounds.maxY) bounds.maxY = fBox.maxY;
				if(fBox.maxZ > bounds.maxZ) bounds.maxZ = fBox.maxZ;
			}
		}

		this.setBlockBounds((float) bounds.minX, (float) bounds.minY, (float) bounds.minZ, (float) bounds.maxX, (float) bounds.maxY, (float) bounds.maxZ);
	}

	@Override
	public MovingObjectPosition collisionRayTrace(World world, int x, int y, int z, Vec3 vec0, Vec3 vec1) {
		Vec3 localStart = Vec3.createVectorHelper(vec0.xCoord - x, vec0.yCoord - y, vec0.zCoord - z);
		Vec3 localEnd = Vec3.createVectorHelper(vec1.xCoord - x, vec1.yCoord - y, vec1.zCoord - z);

		MovingObjectPosition best = null;
		double bestDistSq = Double.MAX_VALUE;
		int bestSubHit = -1;

		AxisAlignedBB torchBox = getTorchBounds(world, x, y, z);
		MovingObjectPosition torchHit = torchBox.calculateIntercept(localStart, localEnd);
		if(torchHit != null) {
			best = torchHit;
			bestDistSq = localStart.squareDistanceTo(torchHit.hitVec);
			bestSubHit = -1;
		}

		RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
		if(facades != null && facades.hasAnyFacade()) {
			for(int i = 0; i < 6; i++) {
				if(!facades.hasFacade(i)) continue;
				AxisAlignedBB fBox = facades.getFacadeBox(i);
				if(fBox == null) continue;
				MovingObjectPosition fHit = fBox.calculateIntercept(localStart, localEnd);
				if(fHit != null) {
					double distSq = localStart.squareDistanceTo(fHit.hitVec);
					if(distSq < bestDistSq) {
						best = fHit;
						bestDistSq = distSq;
						bestSubHit = i;
					}
				}
			}
		}

		if(best == null) return null;

		MovingObjectPosition result = new MovingObjectPosition(
				x, y, z, best.sideHit,
				Vec3.createVectorHelper(best.hitVec.xCoord + x, best.hitVec.yCoord + y, best.hitVec.zCoord + z)
		);
		result.subHit = bestSubHit;
		return result;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public boolean shouldDrawHighlight(World world, int x, int y, int z) {
		RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
		return facades != null && facades.hasAnyFacade();
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void drawHighlight(DrawBlockHighlightEvent event, World world, int x, int y, int z) {
		RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
		AxisAlignedBB box = null;

		if(event.target != null && event.target.subHit >= 0 && event.target.subHit < 6 && facades != null && facades.hasFacade(event.target.subHit)) {
			box = facades.getFacadeBox(event.target.subHit);
		}
		if(box == null) {
			box = getTorchBounds(world, x, y, z);
		}

		EntityPlayer player = event.player;
		float interp = event.partialTicks;
		double dX = player.lastTickPosX + (player.posX - player.lastTickPosX) * (double) interp;
		double dY = player.lastTickPosY + (player.posY - player.lastTickPosY) * (double) interp;
		double dZ = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * (double) interp;
		float exp = 0.002F;

		ICustomBlockHighlight.setup();
		RenderGlobal.drawOutlinedBoundingBox(box.expand(exp, exp, exp).getOffsetBoundingBox(x - dX, y - dY, z - dZ), -1);
		ICustomBlockHighlight.cleanup();
	}

	@Override
	public ItemStack getPickBlock(MovingObjectPosition target, World world, int x, int y, int z, EntityPlayer player) {
		if(target != null && target.subHit >= 0 && target.subHit < 6) {
			RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
			if(facades != null && facades.hasFacade(target.subHit)) {
				return facades.getFacadeStackCopy(target.subHit);
			}
		}
		return super.getPickBlock(target, world, x, y, z, player);
	}

	@Override
	public int onBlockPlaced(World world, int x, int y, int z, int side, float fX, float fY, float fZ, int meta) {
		return side;
	}

	@Override
	public void onNeighborBlockChange(World world, int x, int y, int z, Block block) {

		int meta = world.getBlockMetadata(x, y, z);
		ForgeDirection dir = ForgeDirection.getOrientation(meta);
		Block b = world.getBlock(x - dir.offsetX, y - dir.offsetY, z - dir.offsetZ);

		if(!canBlockStay(world, x, y, z, dir, b)) {
			this.dropBlockAsItem(world, x, y, z, meta, 0);
			world.setBlockToAir(x, y, z);
		}
	}

	@Override
	public boolean canPlaceBlockOnSide(World world, int x, int y, int z, int side) {
		if(!super.canPlaceBlockOnSide(world, x, y, z, side)) return false;

		ForgeDirection dir = ForgeDirection.getOrientation(side);
		Block b = world.getBlock(x - dir.offsetX, y - dir.offsetY, z - dir.offsetZ);

		return canBlockStay(world, x, y, z, dir, b);
	}

	public boolean canBlockStay(World world, int x, int y, int z, ForgeDirection dir, Block b) {
		return b.isSideSolid(world, x - dir.offsetX, y - dir.offsetY, z - dir.offsetZ, dir) || b.hasComparatorInputOverride() || b.canProvidePower() || (b.renderAsNormalBlock() && !b.isAir(world, x, y, z));
	}

	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		ItemStack held = player.getHeldItem();

		if(held != null && AE2FacadeHelper.isFacadeItem(held)) {
			return tryPlaceFacade(world, x, y, z, player, side, held);
		}

		if(player.isSneaking()) {
			if(held == null || AE2FacadeHelper.isAE2Wrench(player, held, x, y, z)) {
				if(tryRemoveFacade(world, x, y, z, player, side, hitX, hitY, hitZ)) {
					return true;
				}
			}
			return false;
		}

		if(held != null) {
			ToolType tool = ToolType.getType(held);
			if(tool == ToolType.WRENCH || tool == ToolType.SCREWDRIVER || tool == ToolType.HAND_DRILL) {
				RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
				if(facades != null && facades.selectFacade(side, hitX, hitY, hitZ) >= 0) {
					return false;
				}
			}
		}

		return openTorchGui(world, x, y, z, player);
	}

	protected boolean openTorchGui(World world, int x, int y, int z, EntityPlayer player) {
		if(world.isRemote) {
			FMLNetworkHandler.openGui(player, MainRegistry.instance, 0, world, x, y, z);
			return true;
		}
		return true;
	}

	@Override
	public boolean onScrew(World world, EntityPlayer player, int x, int y, int z, int side, float fX, float fY, float fZ, ToolType tool) {
		if(tool == ToolType.WRENCH || tool == ToolType.SCREWDRIVER || tool == ToolType.HAND_DRILL) {
			return tryRemoveFacade(world, x, y, z, player, side, fX, fY, fZ);
		}
		return false;
	}

	public boolean canEditFacades(World world, EntityPlayer player, int x, int y, int z, int side, ItemStack stack) {
		if(player == null) return true;
		if(!world.canMineBlock(player, x, y, z)) return false;
		return player.canPlayerEdit(x, y, z, side, stack);
	}

	public boolean tryPlaceFacade(World world, int x, int y, int z, EntityPlayer player, int side, ItemStack held) {
		if(side < 0 || side >= 6) return false;
		if(!canEditFacades(world, player, x, y, z, side, held)) return false;

		TileEntity te = world.getTileEntity(x, y, z);
		if(!(te instanceof IRadioTorchFacadeHost)) return false;

		RadioTorchFacadeStorage facades = ((IRadioTorchFacadeHost) te).getFacades();
		if(facades.hasFacade(side)) return false;

		if(!world.isRemote) {
			if(!facades.setFacade(side, held)) return false;

			if(player != null && !player.capabilities.isCreativeMode) {
				held.stackSize--;
				if(held.stackSize <= 0) {
					player.inventory.mainInventory[player.inventory.currentItem] = null;
					MinecraftForge.EVENT_BUS.post(new PlayerDestroyItemEvent(player, held));
				}
			}

			Block soundBlock = facades.getFacadeBlock(side);
			playFacadeSound(world, x, y, z, soundBlock != null ? soundBlock : this, false);
			onFacadesChanged(world, x, y, z, te);
		}

		if(player != null) {
			player.swingItem();
		}
		return true;
	}

	public boolean tryRemoveFacade(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		TileEntity te = world.getTileEntity(x, y, z);
		if(!(te instanceof IRadioTorchFacadeHost)) return false;

		RadioTorchFacadeStorage facades = ((IRadioTorchFacadeHost) te).getFacades();
		if(!facades.hasAnyFacade()) return false;

		int targetSide = facades.selectFacade(side, hitX, hitY, hitZ);
		if(targetSide < 0) return false;
		if(!canEditFacades(world, player, x, y, z, targetSide, player != null ? player.getHeldItem() : null)) return false;

		if(!world.isRemote) {
			Block soundBlock = facades.getFacadeBlock(targetSide);
			ItemStack removed = facades.removeFacade(targetSide);
			if(removed == null) return false;

			if(player == null || !player.capabilities.isCreativeMode) {
				ForgeDirection dir = ForgeDirection.getOrientation(targetSide);
				double dropX = x + 0.5D + dir.offsetX * 0.3D;
				double dropY = y + 0.5D + dir.offsetY * 0.3D;
				double dropZ = z + 0.5D + dir.offsetZ * 0.3D;
				EntityItem entityItem = new EntityItem(world, dropX, dropY, dropZ, removed);
				entityItem.delayBeforeCanPickup = 10;
				world.spawnEntityInWorld(entityItem);
			}

			playFacadeSound(world, x, y, z, soundBlock != null ? soundBlock : this, true);
			onFacadesChanged(world, x, y, z, te);
		}

		if(player != null) {
			player.swingItem();
		}
		return true;
	}

	private void playFacadeSound(World world, int x, int y, int z, Block soundBlock, boolean breaking) {
		SoundType sound = soundBlock.stepSound;
		if(sound == null) return;
		String name = breaking ? sound.getBreakSound() : sound.func_150496_b();
		world.playSoundEffect(x + 0.5D, y + 0.5D, z + 0.5D, name, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
	}

	private void onFacadesChanged(World world, int x, int y, int z, TileEntity te) {
		te.markDirty();
		world.markBlockForUpdate(x, y, z);
		world.notifyBlocksOfNeighborChange(x, y, z, this);
		updateSealedState(world, x, y, z);
	}

	@Override
	public boolean removedByPlayer(World world, EntityPlayer player, int x, int y, int z, boolean willHarvest) {
		if(!world.isRemote && player != null && player.capabilities.isCreativeMode) {
			RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
			if(facades != null) {
				facades.clearWithoutDrops();
			}
		}
		return super.removedByPlayer(world, player, x, y, z, willHarvest);
	}

	@Override
	public void breakBlock(World world, int x, int y, int z, Block block, int meta) {
		if(!world.isRemote) {
			RadioTorchFacadeStorage facades = getFacades(world, x, y, z);
			if(facades != null && facades.hasAnyFacade()) {
				for(ItemStack drop : facades.clearAndCollectDrops()) {
					EntityItem entityItem = new EntityItem(world, x + 0.5D, y + 0.5D, z + 0.5D, drop);
					entityItem.delayBeforeCanPickup = 10;
					world.spawnEntityInWorld(entityItem);
				}
			}
		}
		super.breakBlock(world, x, y, z, block, meta);
	}

	@Override public Container provideContainer(int ID, EntityPlayer player, World world, int x, int y, int z) { return null; }

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		addStandardInfo(stack, player, list, ext);
	}
}
