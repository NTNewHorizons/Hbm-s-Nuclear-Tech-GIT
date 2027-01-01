package com.hbm.tileentity.machine.rbmk;

import com.hbm.inventory.gui.GUIScreenPanelUnits;
import com.hbm.main.NTMSounds;
import com.hbm.tileentity.IGUIProvider;
import com.hbm.tileentity.network.RTTYSystem;
import com.hbm.util.BufferUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** Two levers with three positions each: green on top, yellow in the middle and red at the bottom */
public class TileEntityRBMKSwitch extends TileEntityRBMKPanelBase implements IGUIProvider, IPanelUnits {

	public static final int UNITS = 2;

	public SwitchUnit[] units = new SwitchUnit[UNITS];

	public TileEntityRBMKSwitch() {
		for(int i = 0; i < UNITS; i++) this.units[i] = new SwitchUnit(i);
	}

	@Override
	public void updateEntity() {
		if(!worldObj.isRemote) {
			for(SwitchUnit unit : units) unit.update();
			this.networkPackNT(50);
		} else {
			for(SwitchUnit unit : units) unit.updateClient();
		}
	}

	public class SwitchUnit {

		public boolean active;
		/** Sends the command of the current position every tick instead of once */
		public boolean polling;
		public String label;
		public String rtty = "";
		public String[] commands = {"", "", ""};
		/** 0 is green, 1 is yellow, 2 is red */
		public int position = 1;
		public float angle = 1F;
		public float lastAngle = 1F;

		public SwitchUnit(int index) {
			this.label = "Switch " + (index + 1);
		}

		public void move(int direction) {
			int next = MathHelper.clamp_int(position + direction, 0, 2);
			if(!active || next == position) return;
			this.position = next;
			worldObj.playSoundEffect(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5, NTMSounds.LEVER_STOP, 0.5F, 1.25F - next * 0.15F);
			if(!polling) this.send();
			TileEntityRBMKSwitch.this.markDirty();
		}

		private void send() {
			if(!rtty.isEmpty() && !commands[position].isEmpty()) RTTYSystem.broadcast(worldObj, rtty, commands[position]);
		}

		public void update() {
			if(active && polling) this.send();
		}

		public void updateClient() {
			this.lastAngle = this.angle;
			this.angle += MathHelper.clamp_float(position - angle, -0.25F, 0.25F);
		}
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		for(SwitchUnit unit : units) {
			buf.writeBoolean(unit.active);
			buf.writeBoolean(unit.polling);
			buf.writeByte(unit.position);
			BufferUtil.writeString(buf, unit.label);
			BufferUtil.writeString(buf, unit.rtty);
			for(String command : unit.commands) BufferUtil.writeString(buf, command);
		}
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		for(SwitchUnit unit : units) {
			unit.active = buf.readBoolean();
			unit.polling = buf.readBoolean();
			unit.position = buf.readByte();
			unit.label = BufferUtil.readString(buf);
			unit.rtty = BufferUtil.readString(buf);
			for(int i = 0; i < 3; i++) unit.commands[i] = BufferUtil.readString(buf);
		}
	}

	@Override public int getUnitCount() { return UNITS; }
	@Override public String[] getTextFields() { return new String[] {"label", "rtty", "green", "yellow", "red"}; }
	@Override public String[] getToggles() { return new String[] {"active", "polling"}; }

	@Override
	public void writeSettings(NBTTagCompound nbt) {
		for(int i = 0; i < UNITS; i++) {
			SwitchUnit unit = units[i];
			nbt.setBoolean("active" + i, unit.active);
			nbt.setBoolean("polling" + i, unit.polling);
			nbt.setString("label" + i, unit.label);
			nbt.setString("rtty" + i, unit.rtty);
			nbt.setString("green" + i, unit.commands[0]);
			nbt.setString("yellow" + i, unit.commands[1]);
			nbt.setString("red" + i, unit.commands[2]);
		}
	}

	private void readSettings(NBTTagCompound nbt) {
		for(int i = 0; i < UNITS; i++) {
			SwitchUnit unit = units[i];
			unit.active = nbt.getBoolean("active" + i);
			unit.polling = nbt.getBoolean("polling" + i);
			unit.label = nbt.getString("label" + i);
			unit.rtty = nbt.getString("rtty" + i);
			unit.commands = new String[] {nbt.getString("green" + i), nbt.getString("yellow" + i), nbt.getString("red" + i)};
		}
	}

	@Override
	public void receiveControl(EntityPlayer player, NBTTagCompound data) {
		if(this.receiveTilt(data) || !data.getBoolean("settings")) return;
		this.readSettings(data);
		this.markDirty();
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		this.readSettings(nbt);
		for(int i = 0; i < UNITS; i++) units[i].position = MathHelper.clamp_int(nbt.getInteger("position" + i), 0, 2);
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		this.writeSettings(nbt);
		for(int i = 0; i < UNITS; i++) nbt.setInteger("position" + i, units[i].position);
	}

	@Override public Container provideContainer(int ID, EntityPlayer player, World world, int x, int y, int z) { return null; }
	@Override @SideOnly(Side.CLIENT) public Object provideGUI(int ID, EntityPlayer player, World world, int x, int y, int z) { return new GUIScreenPanelUnits(this, this); }
}
