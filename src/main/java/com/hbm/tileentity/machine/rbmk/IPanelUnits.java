package com.hbm.tileentity.machine.rbmk;

import net.minecraft.nbt.NBTTagCompound;

/** For panels that are made of several identical controls and use the generic settings GUI */
public interface IPanelUnits {

	public int getUnitCount();
	/** NBT keys of all text settings, also used for the lang keys */
	public String[] getTextFields();
	/** NBT keys of all on/off settings */
	public String[] getToggles();
	/** Writes the settings of all units, every key has the index of the unit at the end */
	public void writeSettings(NBTTagCompound nbt);
}
