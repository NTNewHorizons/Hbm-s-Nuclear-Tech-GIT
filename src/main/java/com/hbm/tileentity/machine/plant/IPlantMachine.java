package com.hbm.tileentity.machine.plant;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;

/** Implemented by the core tile of every BlockPlantMachine */
public interface IPlantMachine {

	/** Look overlay lines, called on the client. The port is null unless the player looks at a port block */
	public void addOverlay(List<String> text, PlantPort port);

	/** Screwdriver interaction, server side. Returns whether anything changed */
	public default boolean onScrewdriver(EntityPlayer player) { return false; }

	public static enum PlantPort {
		IN(0x5F9CFF), OUT(0xFFA04A), POWER(0xFFE04A), CONTROL(0x6FDC6F);

		public final int color;

		private PlantPort(int color) {
			this.color = color;
		}
	}
}
