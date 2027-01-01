package com.hbm.tileentity.machine.rbmk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.hbm.items.machine.ItemRBMKRod;
import com.hbm.tileentity.TilePort;
import com.hbm.tileentity.machine.plant.SteamGrade;
import com.hbm.tileentity.machine.plant.TileEntitySteamDrum;
import com.hbm.util.fauxpointtwelve.BlockPos;

import io.netty.buffer.ByteBuf;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

/** Summary of a whole RBMK for the control room, made from all columns that are connected to the linked one */
public class ReactorState {

	private static final int MAX_COLUMNS = 2_500;

	private final List<TileEntityRBMKBase> columns = new ArrayList<>();
	private int timer;

	/** Average fill of the steam channels, 0 to 1 */
	public float water;
	/** Pressure of the steam drums, or how full the output of the channels is without any drums, 0 to 1 */
	public float pressure;
	/** Average share of channels without water, 0 to 1 */
	public float voids;
	/** Average extraction of the control rods, 0 to 1 */
	public float rods;
	public float xenon;
	public int temperature;
	/** mB of water boiled per tick */
	public int power;
	public int venting;
	/** mB of water that the heat stored in the fuel can still boil off */
	public int residual;
	public int channels;

	public void update(World world, int x, int y, int z) {
		if(timer % 40 == 0) this.scan(world, x, y, z);
		if(timer++ % 5 == 0) this.summarize(world);
	}

	private void scan(World world, int x, int y, int z) {
		columns.clear();
		Set<BlockPos> visited = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		BlockPos start = new BlockPos(x, y, z);
		visited.add(start);
		queue.add(start);

		while(!queue.isEmpty() && columns.size() < MAX_COLUMNS) {
			BlockPos pos = queue.poll();
			if(!world.blockExists(pos.getX(), y, pos.getZ())) continue;
			TileEntity tile = world.getTileEntity(pos.getX(), y, pos.getZ());
			if(!(tile instanceof TileEntityRBMKBase)) continue;
			columns.add((TileEntityRBMKBase) tile);
			for(int i = 0; i < 4; i++) {
				BlockPos next = new BlockPos(pos.getX() + (i == 0 ? 1 : i == 1 ? -1 : 0), y, pos.getZ() + (i == 2 ? 1 : i == 3 ? -1 : 0));
				if(visited.add(next)) queue.add(next);
			}
		}
	}

	private void summarize(World world) {
		double fill = 0, capacity = 0, steam = 0, steamMax = 0, dry = 0, level = 0, poison = 0, stored = 0, heat = 0;
		int controls = 0, fuel = 0, boiled = 0, vented = 0, count = 0;

		Set<TileEntitySteamDrum> drums = new HashSet<>();
		for(TileEntityRBMKBase column : columns) {
			if(column.isInvalid()) continue;
			heat = Math.max(heat, column.heat);

			if(column instanceof TileEntityRBMKBoiler) {
				TileEntityRBMKBoiler channel = (TileEntityRBMKBoiler) column;
				fill += channel.feed.getFill();
				capacity += channel.feed.getMaxFill();
				steam += channel.steam.getFill();
				steamMax += channel.steam.getMaxFill();
				dry += channel.getVoid();
				boiled += channel.consumption;
				vented += channel.venting;
				count++;
				if(channel.mixMode) this.findDrums(channel, drums);
			} else if(column instanceof TileEntityRBMKControl) {
				level += ((TileEntityRBMKControl) column).level;
				controls++;
			} else if(column instanceof TileEntityRBMKRod) {
				TileEntityRBMKRod rod = (TileEntityRBMKRod) column;
				if(rod.slots[0] == null || !(rod.slots[0].getItem() instanceof ItemRBMKRod)) continue;
				stored += Math.max(0, ItemRBMKRod.getCoreHeat(rod.slots[0]) - 100) + Math.max(0, ItemRBMKRod.getHullHeat(rod.slots[0]) - 100);
				poison += ItemRBMKRod.getPoisonLevel(rod.slots[0]);
				fuel++;
			}
		}

		this.channels = count;
		this.water = (float) (capacity > 0 ? fill / capacity : 0);
		double drumPressure = 0;
		for(TileEntitySteamDrum drum : drums) drumPressure += drum.getPressure() / drums.size();
		this.pressure = (float) (!drums.isEmpty() ? Math.max(drumPressure, steamMax > 0 && steam / steamMax > 0.9D ? 1D : 0D) : steamMax > 0 ? steam / steamMax : 0);
		this.voids = (float) (count > 0 ? dry / count : 0);
		this.rods = (float) (controls > 0 ? level / controls : 0);
		this.xenon = (float) (fuel > 0 ? poison / fuel : 0);
		this.temperature = (int) heat;
		this.power = boiled;
		this.venting = vented;
		this.residual = (int) Math.min(stored / Math.max(0.001D, RBMKDials.getBoilerHeatConsumption(world) * SteamGrade.STEAM_SHARE), Integer.MAX_VALUE);
	}

	private void findDrums(TileEntityRBMKBoiler channel, Set<TileEntitySteamDrum> drums) {
		if(channel.ports == null || channel.ports.outPorts == null) return;
		for(TilePort port : channel.ports.outPorts) {
			if(port == null || port.getNetwork() == null) continue;
			for(Object receiver : port.getNetwork().receiverEntries) if(receiver instanceof TileEntitySteamDrum) drums.add((TileEntitySteamDrum) receiver);
		}
	}

	public void serialize(ByteBuf buf) {
		buf.writeFloat(water);
		buf.writeFloat(pressure);
		buf.writeFloat(voids);
		buf.writeFloat(rods);
		buf.writeFloat(xenon);
		buf.writeInt(temperature);
		buf.writeInt(power);
		buf.writeInt(venting);
		buf.writeInt(residual);
		buf.writeInt(channels);
	}

	public void deserialize(ByteBuf buf) {
		this.water = buf.readFloat();
		this.pressure = buf.readFloat();
		this.voids = buf.readFloat();
		this.rods = buf.readFloat();
		this.xenon = buf.readFloat();
		this.temperature = buf.readInt();
		this.power = buf.readInt();
		this.venting = buf.readInt();
		this.residual = buf.readInt();
		this.channels = buf.readInt();
	}
}
