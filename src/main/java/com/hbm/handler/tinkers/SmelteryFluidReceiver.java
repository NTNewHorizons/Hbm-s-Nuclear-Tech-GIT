package com.hbm.handler.tinkers;

import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.util.Compat;

import api.hbm.fluidmk2.IFluidReceiverMK2;
import api.ntm1of90.compat.fluid.registry.FluidMappingRegistry;
import cpw.mods.fml.common.Loader;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidHandler;

/** Lets NTM fluid ducts fill the seared tanks and drains of the Tinkers smeltery, which only know Forge fluids */
public class SmelteryFluidReceiver implements IFluidReceiverMK2 {

	private static final boolean LOADED = Loader.isModLoaded(Compat.MOD_TIC);
	private static final int MAX_TRANSFER = 1_000_000;

	private final TileEntity tile;
	private final ForgeDirection side;

	public SmelteryFluidReceiver(TileEntity tile, ForgeDirection side) {
		this.tile = tile;
		this.side = side;
	}

	public static boolean isTinkersLoaded() { return LOADED; }

	/** side: the side of the smeltery block the duct is on */
	public static boolean canConnect(TileEntity tile, ForgeDirection side, FluidType type) {
		if(!LOADED || !(tile instanceof IFluidHandler)) return false;
		String name = tile.getClass().getName();
		if(!name.equals("tconstruct.smeltery.logic.LavaTankLogic") && !name.equals("tconstruct.smeltery.logic.SmelteryDrainLogic")) return false;
		Fluid fluid = FluidMappingRegistry.getForgeFluid(type);
		return fluid != null && ((IFluidHandler) tile).canFill(side, fluid);
	}

	private int fill(FluidType type, long amount, boolean doFill) {
		Fluid fluid = FluidMappingRegistry.getForgeFluid(type);
		if(fluid == null || amount <= 0) return 0;
		return ((IFluidHandler) tile).fill(side, new FluidStack(fluid, (int) Math.min(amount, MAX_TRANSFER)), doFill);
	}

	@Override
	public long transferFluid(FluidType type, int pressure, long amount) {
		return pressure == 0 ? amount - fill(type, amount, true) : amount;
	}

	@Override
	public long getDemand(FluidType type, int pressure) {
		return pressure == 0 ? fill(type, MAX_TRANSFER, false) : 0;
	}

	@Override public FluidTank[] getAllTanks() { return new FluidTank[0]; }

	@Override
	public boolean isLoaded() {
		World world = tile.getWorldObj();
		return !tile.isInvalid() && world != null && world.blockExists(tile.xCoord, tile.yCoord, tile.zCoord) && world.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile;
	}

	// several ducts of one network on the same block count once
	@Override public boolean equals(Object o) { return o instanceof SmelteryFluidReceiver && ((SmelteryFluidReceiver) o).tile == tile; }
	@Override public int hashCode() { return System.identityHashCode(tile); }
}
