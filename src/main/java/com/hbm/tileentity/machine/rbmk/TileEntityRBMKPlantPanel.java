package com.hbm.tileentity.machine.rbmk;

import com.hbm.interfaces.IControlReceiver;
import com.hbm.inventory.gui.GUIChungus;
import com.hbm.tileentity.IGUIProvider;
import com.hbm.tileentity.TileEntityLoadedBase;
import com.hbm.tileentity.machine.TileEntityChungus;
import com.hbm.tileentity.machine.plant.TileEntityCirculationPump;
import com.hbm.tileentity.machine.plant.TileEntityEmergencyTank;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/** Shows and controls one machine of the power plant, what the panel looks like depends on the machine */
public class TileEntityRBMKPlantPanel extends TileEntityRBMKLinkedPanel implements IGUIProvider, IControlReceiver {

	public double phase;
	public double lastPhase;

	@Override
	public void updateEntity() {
		super.updateEntity();
		if(!worldObj.isRemote) return;
		this.lastPhase = this.phase;
		if(mirror instanceof TileEntityChungus) this.phase = ((TileEntityChungus) mirror).phase;
		// takes the short way when the needle wraps around
		if(phase - lastPhase > 180D) lastPhase += 360D;
		if(phase - lastPhase < -180D) lastPhase -= 360D;
	}

	/** Panels without a GUI are simple switches */
	public void onUse() {
		TileEntityLoadedBase target = getTarget();
		if(target instanceof TileEntityCirculationPump) {
			TileEntityCirculationPump pump = (TileEntityCirculationPump) target;
			pump.enabled = !pump.enabled;
		} else if(target instanceof TileEntityEmergencyTank) {
			TileEntityEmergencyTank tank = (TileEntityEmergencyTank) target;
			tank.rorOpen = !tank.rorOpen;
		} else {
			return;
		}
		target.markChanged();
		worldObj.playSoundEffect(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5, "hbm:block.chungusLever", 0.5F, 1.25F);
	}

	@Override
	public boolean hasPermission(EntityPlayer player) {
		return !isInvalid() && player.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) < 15 * 15;
	}

	@Override
	public void receiveControl(EntityPlayer player, NBTTagCompound data) {
		if(this.receiveTilt(data)) return;
		TileEntityLoadedBase target = getTarget();
		if(target instanceof TileEntityChungus) ((TileEntityChungus) target).receiveControl(player, data);
	}

	public boolean hasGUI() {
		if(!(mirror instanceof TileEntityChungus)) return false;
		TileEntityChungus turbine = (TileEntityChungus) mirror;
		return !turbine.classic && !turbine.damaged;
	}

	@Override
	public Container provideContainer(int ID, EntityPlayer player, World world, int x, int y, int z) {
		return null;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public Object provideGUI(int ID, EntityPlayer player, World world, int x, int y, int z) {
		return hasGUI() ? new GUIChungus((TileEntityChungus) mirror, this, x, y, z) : null;
	}
}
