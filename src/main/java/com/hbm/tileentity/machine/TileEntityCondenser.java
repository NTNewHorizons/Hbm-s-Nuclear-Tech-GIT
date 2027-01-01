package com.hbm.tileentity.machine;

import java.io.IOException;

import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import com.hbm.dim.CelestialBody;
import com.hbm.dim.trait.CBT_Atmosphere;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.saveddata.TomSaveData;
import com.hbm.tileentity.IBufPacketReceiver;
import com.hbm.tileentity.IFluidCopiable;
import com.hbm.tileentity.IConfigurableMachine;
import com.hbm.tileentity.TileEntityLoadedBase;
import com.hbm.tileentity.TilePortShapes;
import com.hbm.tileentity.TilePort.PortDef;
import com.hbm.util.CompatEnergyControl;
import com.hbm.util.RORFluidUtil;

import api.hbm.energymk2.IEnergyReceiverMK2.ConnectionPriority;
import api.hbm.fluidmk2.IFluidStandardTransceiverMK2;
import api.hbm.redstoneoverradio.IRORValueProvider;
import api.hbm.tile.IInfoProviderEC;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.EnumSkyBlock;

public class TileEntityCondenser extends TileEntityLoadedBase implements IFluidStandardTransceiverMK2, IInfoProviderEC, IConfigurableMachine, IBufPacketReceiver, IFluidCopiable, IRORValueProvider {

	public int age = 0;
	public FluidTank[] tanks;

	public int waterTimer = 0;
	protected int throughput;
	protected int returned;
	protected double returnRemainder;
	/** Towers from older saves keep returning all of the water */
	protected boolean fullReturn = false;
	public float syncedReturnRate = 1F;

	public boolean vacuumOptimised = false;

	//Configurable values
	public static int inputTankSize = 100;
	public static int outputTankSize = 100;

	public TileEntityCondenser() {
		tanks = new FluidTank[2];
		tanks[0] = new FluidTank(Fluids.SPENTSTEAM, inputTankSize);
		tanks[1] = new FluidTank(Fluids.WATER, outputTankSize);
	}

	@Override
	public String getConfigName() {
		return "condenser";
	}

	@Override
	public void readIfPresent(JsonObject obj) {
		inputTankSize = IConfigurableMachine.grab(obj, "I:inputTankSize", inputTankSize);
		outputTankSize = IConfigurableMachine.grab(obj, "I:outputTankSize", outputTankSize);
	}

	@Override
	public void writeConfig(JsonWriter writer) throws IOException {
		writer.name("I:inputTankSize").value(inputTankSize);
		writer.name("I:outputTankSize").value(outputTankSize);
	}
	
	protected PortDef[] cachedPorts;
	public PortDef[] getPorts() { if(cachedPorts == null) cachedPorts = TilePortShapes.around(xCoord, yCoord, zCoord); return cachedPorts; }

	@Override
	public void updateEntity() {

		if(!worldObj.isRemote) {

			age++;
			if(age >= 2) {
				age = 0;
			}

			if(this.waterTimer > 0)
				this.waterTimer--;

			if(!fullReturn && getHotwellSize() > tanks[1].getMaxFill()) tanks[1].changeTankSize(getHotwellSize());

			int convert = Math.min(tanks[0].getFill(), tanks[1].getMaxFill() - tanks[1].getFill());
			this.throughput = convert;
			this.returned = 0;

			if(extraCondition(convert)) {
				tanks[0].setFill(tanks[0].getFill() - convert);

				if(convert > 0)
					this.waterTimer = 20;

				int light = this.worldObj.getSavedLightValue(EnumSkyBlock.Sky, this.xCoord, this.yCoord, this.zCoord);

				boolean shouldEvaporate = TomSaveData.forWorld(worldObj).fire > 1e-5 && light > 7;
				if(!shouldEvaporate && !vacuumOptimised) {
					CBT_Atmosphere atmosphere = CelestialBody.getTrait(worldObj, CBT_Atmosphere.class);
					if(CelestialBody.inOrbit(worldObj) || atmosphere == null || atmosphere.getPressure() < 0.01) shouldEvaporate = true;
				}
				
				if(shouldEvaporate) { // Make both steam and water evaporate during firestorms and in vacuums
					tanks[1].setFill(Math.max(tanks[1].getFill() - convert, 0));
				} else {
					double exact = convert * (fullReturn ? 1D : getReturnRate()) + returnRemainder;
					this.returned = (int) Math.floor(exact);
					this.returnRemainder = exact - returned;
					tanks[1].setFill(tanks[1].getFill() + returned);
				}

				postConvert(convert);
			}

			this.setupAllPorts(getPorts());
			this.updatePortPIFIFO();

			networkPackNT(150);
		}
	}

	public void packExtra(NBTTagCompound data) { }
	public boolean extraCondition(int convert) { return true; }
	public void postConvert(int convert) { }
	/** Size of the basin that collects the condensate, towers from older saves keep their small tank */
	public int getHotwellSize() { return 0; }
	/** Condensate is used before water from a well, otherwise the basin overflows and the turbines lose their vacuum */
	@Override public ConnectionPriority getProviderPriority() { return fullReturn ? ConnectionPriority.NORMAL : ConnectionPriority.HIGH; }
	/** Share of the condensed steam that ends up as water, 0 to 1 */
	public double getReturnRate() { return 1D; }

	@Override
	public void serialize(ByteBuf buf) {
		this.tanks[0].serialize(buf);
		this.tanks[1].serialize(buf);
		buf.writeByte(this.waterTimer);
		buf.writeFloat(this.fullReturn ? 1F : (float) this.getReturnRate());
	}

	@Override
	public void deserialize(ByteBuf buf) {
		this.tanks[0].deserialize(buf);
		this.tanks[1].deserialize(buf);
		this.waterTimer = buf.readByte();
		this.syncedReturnRate = buf.readFloat();
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		tanks[0].readFromNBT(nbt, "water");
		tanks[1].readFromNBT(nbt, "steam");
		returnRemainder = nbt.getDouble("returnRemainder");
		fullReturn = !nbt.hasKey("fullReturn") || nbt.getBoolean("fullReturn");
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		tanks[0].writeToNBT(nbt, "water");
		tanks[1].writeToNBT(nbt, "steam");
		nbt.setDouble("returnRemainder", returnRemainder);
		nbt.setBoolean("fullReturn", fullReturn);
	}

	@Override
	public FluidTank[] getSendingTanks() {
		return new FluidTank[] {tanks [1]};
	}

	@Override
	public FluidTank[] getReceivingTanks() {
		return new FluidTank[] {tanks [0]};
	}

	@Override
	public FluidTank[] getAllTanks() {
		return tanks;
	}

	@Override
	public void provideExtraInfo(NBTTagCompound data) {
		data.setDouble(CompatEnergyControl.D_CONSUMPTION_MB, throughput);
		data.setDouble(CompatEnergyControl.D_OUTPUT_MB, returned);
	}

	@Override
	public String[] getFunctionInfo() {
		return RORFluidUtil.addFixedTankInfo(new String[] {
				PREFIX_VALUE + "consumption",
				PREFIX_VALUE + "output",
				PREFIX_VALUE + "hotwell"
		}, "steam", "water");
	}

	@Override
	public String provideRORValue(String name) {
		if((PREFIX_VALUE + "consumption").equals(name))	return "" + this.throughput;
		if((PREFIX_VALUE + "output").equals(name))		return "" + this.returned;
		if((PREFIX_VALUE + "hotwell").equals(name))		return "" + (int) ((long) tanks[1].getFill() * 100 / Math.max(tanks[1].getMaxFill(), 1));
		String value = RORFluidUtil.getFixedTankValue(name, "steam", tanks[0]);
		return value != null ? value : RORFluidUtil.getFixedTankValue(name, "water", tanks[1]);
	}

	@Override
	public FluidTank getTankToPaste() {
		return null;
	}
}
