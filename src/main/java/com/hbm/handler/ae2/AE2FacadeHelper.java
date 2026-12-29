package com.hbm.handler.ae2;

import appeng.api.AEApi;
import appeng.api.parts.IFacadePart;
import appeng.api.parts.IPartHost;
import appeng.facade.IFacadeItem;
import appeng.util.Platform;
import com.hbm.blocks.network.RadioTorchBase;
import com.hbm.tileentity.network.RadioTorchFacadeStorage;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Optional;
import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/**
 * Guarded helper isolating all Applied Energistics 2 facade and wrench API calls.
 * Degrades cleanly to no-ops when AE2 is not loaded.
 */
public final class AE2FacadeHelper {

	public static final String MOD_ID = "appliedenergistics2";

	private AE2FacadeHelper() { }

	public static boolean isLoaded() {
		return Loader.isModLoaded(MOD_ID);
	}

	public static boolean isFacadeItem(ItemStack stack) {
		if(stack == null || stack.getItem() == null || !isLoaded()) return false;
		return _isFacadeItem(stack);
	}

	@Optional.Method(modid = MOD_ID)
	private static boolean _isFacadeItem(ItemStack stack) {
		if(!(stack.getItem() instanceof IFacadeItem)) return false;
		return ((IFacadeItem) stack.getItem()).getBlock(stack) != null;
	}

	public static Block getFacadeBlock(ItemStack stack) {
		if(stack == null || stack.getItem() == null || !isLoaded()) return null;
		return _getFacadeBlock(stack);
	}

	@Optional.Method(modid = MOD_ID)
	private static Block _getFacadeBlock(ItemStack stack) {
		if(!(stack.getItem() instanceof IFacadeItem)) return null;
		return ((IFacadeItem) stack.getItem()).getBlock(stack);
	}

	public static int getFacadeMeta(ItemStack stack) {
		if(stack == null || stack.getItem() == null || !isLoaded()) return 0;
		return _getFacadeMeta(stack);
	}

	@Optional.Method(modid = MOD_ID)
	private static int _getFacadeMeta(ItemStack stack) {
		if(!(stack.getItem() instanceof IFacadeItem)) return 0;
		return ((IFacadeItem) stack.getItem()).getMeta(stack);
	}

	@SideOnly(Side.CLIENT)
	public static int getFacadeColor(ItemStack stack) {
		if(stack == null || stack.getItem() == null || !isLoaded()) return 0xFFFFFF;
		return _getFacadeColor(stack);
	}

	@SideOnly(Side.CLIENT)
	@Optional.Method(modid = MOD_ID)
	private static int _getFacadeColor(ItemStack stack) {
		if(!(stack.getItem() instanceof IFacadeItem)) return 0xFFFFFF;
		ItemStack textureItem = ((IFacadeItem) stack.getItem()).getTextureItem(stack);
		if(textureItem != null && textureItem.getItem() instanceof ItemBlock) {
			try {
				return textureItem.getItem().getColorFromItemStack(textureItem, 0);
			} catch(Throwable ignored) { }
		}
		return 0xFFFFFF;
	}

	public static boolean isAE2Wrench(EntityPlayer player, ItemStack stack, int x, int y, int z) {
		if(stack == null || !isLoaded()) return false;
		return _isAE2Wrench(player, stack, x, y, z);
	}

	@Optional.Method(modid = MOD_ID)
	private static boolean _isAE2Wrench(EntityPlayer player, ItemStack stack, int x, int y, int z) {
		return Platform.isWrench(player, stack, x, y, z);
	}

	@SideOnly(Side.CLIENT)
	public static boolean isTransparentFacadeMode() {
		if(!isLoaded()) return false;
		return _isTransparentFacadeMode();
	}

	@SideOnly(Side.CLIENT)
	@Optional.Method(modid = MOD_ID)
	private static boolean _isTransparentFacadeMode() {
		return AEApi.instance().partHelper().getCableRenderMode().transparentFacades;
	}

	/**
	 * Checks whether an adjacent AE2 cable host has a facade on the same face with matching transparency,
	 * so adjacent RoR torch facades and AE2 cable facades tile cleanly without internal seams.
	 */
	public static boolean hasMatchingCableFacade(TileEntity neighborTile, int sideOrdinal, boolean transparent) {
		if(neighborTile == null || sideOrdinal < 0 || sideOrdinal >= 6 || !isLoaded()) return false;
		return _hasMatchingCableFacade(neighborTile, sideOrdinal, transparent);
	}

	@Optional.Method(modid = MOD_ID)
	private static boolean _hasMatchingCableFacade(TileEntity neighborTile, int sideOrdinal, boolean transparent) {
		if(neighborTile instanceof IPartHost) {
			IFacadePart fp = ((IPartHost) neighborTile).getFacadeContainer().getFacade(ForgeDirection.getOrientation(sideOrdinal));
			return fp != null && fp.isTransparent() == transparent;
		}
		return false;
	}

	/**
	 * Handles shift-right-clicking RoR torches with AE2 facades or non-sneak-bypassing wrenches,
	 * since vanilla 1.7.10 skips Block.onBlockActivated while sneaking unless Item.doesSneakBypassUse is true.
	 */
	public static class InteractionHandler {

		@SubscribeEvent(priority = EventPriority.LOW)
		public void onPlayerInteract(PlayerInteractEvent event) {
			if(event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return;
			if(event.useBlock == Event.Result.DENY || event.useItem == Event.Result.DENY) return;
			EntityPlayer player = event.entityPlayer;
			if(player == null || !player.isSneaking()) return;

			ItemStack held = player.getHeldItem();
			if(held == null || held.getItem() == null) return;

			World world = event.world;
			Block block = world.getBlock(event.x, event.y, event.z);
			if(!(block instanceof RadioTorchBase)) return;
			RadioTorchBase torch = (RadioTorchBase) block;

			if(isFacadeItem(held)) {
				if(!torch.canEditFacades(world, player, event.x, event.y, event.z, event.face, held)) return;
				if(world.isRemote) {
					RadioTorchFacadeStorage facades = RadioTorchBase.getFacades(world, event.x, event.y, event.z);
					if(facades != null && !facades.hasFacade(event.face)) {
						player.swingItem();
					}
				} else {
					if(torch.tryPlaceFacade(world, event.x, event.y, event.z, player, event.face, held)) {
						event.useBlock = Event.Result.DENY;
						event.useItem = Event.Result.DENY;
						if(player instanceof EntityPlayerMP) {
							((EntityPlayerMP) player).sendContainerToPlayer(player.inventoryContainer);
						}
					}
				}
				return;
			}

			if(isAE2Wrench(player, held, event.x, event.y, event.z) && !held.getItem().doesSneakBypassUse(world, event.x, event.y, event.z, player)) {
				if(!world.isRemote) {
					MovingObjectPosition mop = rayTracePlayer(world, event.x, event.y, event.z, player, torch);
					if(mop == null || mop.hitVec == null || mop.subHit < 0 || mop.subHit >= 6) return;

					float hitX = (float) (mop.hitVec.xCoord - event.x);
					float hitY = (float) (mop.hitVec.yCoord - event.y);
					float hitZ = (float) (mop.hitVec.zCoord - event.z);

					if(torch.tryRemoveFacade(world, event.x, event.y, event.z, player, mop.sideHit, hitX, hitY, hitZ)) {
						event.setCanceled(true);
					}
				}
			}
		}

		private static MovingObjectPosition rayTracePlayer(World world, int x, int y, int z, EntityPlayer player, RadioTorchBase torch) {
			double reach = player instanceof EntityPlayerMP ? ((EntityPlayerMP) player).theItemInWorldManager.getBlockReachDistance() : 5.0D;
			double eyeY = player.posY + player.getEyeHeight() - (player.isSneaking() ? 0.08D : 0.0D);
			Vec3 start = Vec3.createVectorHelper(player.posX, eyeY, player.posZ);
			Vec3 look = player.getLookVec();
			Vec3 end = start.addVector(look.xCoord * reach, look.yCoord * reach, look.zCoord * reach);
			return torch.collisionRayTrace(world, x, y, z, start, end);
		}
	}
}
