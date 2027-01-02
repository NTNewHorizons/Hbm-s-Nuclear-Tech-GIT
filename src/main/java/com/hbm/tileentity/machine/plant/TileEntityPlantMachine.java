package com.hbm.tileentity.machine.plant;

import java.util.List;

import com.hbm.blocks.machine.plant.BlockPlantMachine;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.tileentity.IConfigurableMachine;
import com.hbm.tileentity.TileEntityLoadedBase;
import com.hbm.tileentity.TilePort.PortDef;
import com.hbm.util.BobMathUtil;

import api.hbm.fluidmk2.IFluidStandardTransceiverMK2;
import api.hbm.redstoneoverradio.IRORInteractive;
import api.hbm.redstoneoverradio.IRORValueProvider;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;

/** Ports, saving and the common part of the look overlay for all power plant multiblocks */
public abstract class TileEntityPlantMachine extends TileEntityLoadedBase implements IPlantMachine, IFluidStandardTransceiverMK2, IConfigurableMachine, IRORValueProvider, IRORInteractive {

	private PortDef portsIn;
	private PortDef portsOut;
	private PortDef[] portsPower;
	private int lastState;

	protected void updatePorts() {
		if(portsIn == null) {
			if(!(this.getBlockType() instanceof BlockPlantMachine)) return;
			BlockPlantMachine block = (BlockPlantMachine) this.getBlockType();
			portsIn = PortDef.combine(block.getPortDefs(this, PlantPort.IN));
			portsOut = PortDef.combine(block.getPortDefs(this, PlantPort.OUT));
			portsPower = block.getPortDefs(this, PlantPort.POWER);
		}
		this.setupFluidInPorts(getReceivingTanks(), portsIn);
		this.setupFluidOutPorts(getSendingTanks(), portsOut);
		if(portsPower.length > 0) this.setupPowerPorts(portsPower);
		this.updatePortPIFIFO();
	}

	/** Marks the chunk for saving if any tank or one of the given values is different from the last call */
	protected void saveIfChanged(double... values) {
		int state = java.util.Arrays.hashCode(values);
		for(FluidTank tank : getAllTanks()) state = state * 31 + tank.getFill();
		if(state != lastState) this.markChanged();
		lastState = state;
	}

	protected boolean isAnyBlockPowered(int height) {
		for(int x = xCoord - 1; x <= xCoord + 1; x++) {
			for(int y = yCoord; y < yCoord + height; y++) {
				for(int z = zCoord - 1; z <= zCoord + 1; z++) {
					if(worldObj.isBlockIndirectlyGettingPowered(x, y, z)) return true;
				}
			}
		}
		return false;
	}

	protected static SteamGrade parseGrade(String value) {
		return SteamGrade.values()[IRORInteractive.parseInt(value, 0, SteamGrade.values().length - 1)];
	}

	protected void sendGradeMessage(EntityPlayer player, SteamGrade grade) {
		player.addChatComponentMessage(new ChatComponentTranslation("plant.grade", new ChatComponentTranslation(grade.steam().getConditionalName())).setChatStyle(new ChatStyle().setColor(EnumChatFormatting.YELLOW)));
	}

	@Override
	public void addOverlay(List<String> text, PlantPort port) {
		if(port == null || port == PlantPort.IN) for(FluidTank tank : getReceivingTanks()) text.add(EnumChatFormatting.GREEN + "-> " + EnumChatFormatting.RESET + getTankLine(tank));
		if(port == null || port == PlantPort.OUT) for(FluidTank tank : getSendingTanks()) text.add(EnumChatFormatting.RED + "<- " + EnumChatFormatting.RESET + getTankLine(tank));
		if(port == null || port == PlantPort.POWER) this.addPowerOverlay(text);
		if(port == null || port == PlantPort.CONTROL) this.addStateOverlay(text);
	}

	private static String getTankLine(FluidTank tank) {
		String pressure = tank.getPressure() > 0 ? " (" + tank.getPressure() + " PU)" : "";
		return tank.getTankType().getLocalizedName() + pressure + ": " + BobMathUtil.format(tank.getFill()) + "/" + BobMathUtil.format(tank.getMaxFill()) + "mB";
	}

	protected void addPowerOverlay(List<String> text) { }
	protected abstract void addStateOverlay(List<String> text);

	protected static int getPercent(FluidTank tank) {
		return tank.getMaxFill() <= 0 ? 0 : (int) ((long) tank.getFill() * 100 / tank.getMaxFill());
	}

	@Override
	public String runRORFunction(String name, String[] params) {
		return null;
	}
}
