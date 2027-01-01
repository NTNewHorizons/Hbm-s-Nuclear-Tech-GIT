package com.hbm.tileentity.machine.rbmk;

import java.util.Locale;

import com.hbm.inventory.gui.GUIScreenPanelUnits;
import com.hbm.tileentity.IGUIProvider;
import com.hbm.tileentity.network.RTTYSystem;
import com.hbm.tileentity.network.RTTYSystem.RTTYChannel;
import com.hbm.util.BufferUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** Four spring-loaded knobs, the value changes for as long as the player holds a knob to one side */
public class TileEntityRBMKKnob extends TileEntityRBMKPanelBase implements IGUIProvider, IPanelUnits {

	public static final int UNITS = 4;
	/** Clicks repeat every 4 ticks while the button is held, this leaves some room for lag */
	private static final int HOLD_TICKS = 7;

	public KnobUnit[] units = new KnobUnit[UNITS];

	public TileEntityRBMKKnob() {
		for(int i = 0; i < UNITS; i++) this.units[i] = new KnobUnit(i);
	}

	@Override
	public void updateEntity() {
		if(!worldObj.isRemote) {
			for(KnobUnit unit : units) unit.update();
			this.networkPackNT(50);
		} else {
			for(KnobUnit unit : units) unit.updateClient();
		}
	}

	public class KnobUnit {

		public boolean active;
		public String label;
		/** Channel the value is sent to */
		public String rtty = "";
		/** What is sent, $ stands for the value. Empty sends only the value */
		public String command = "";
		/** Optional channel with the real value, so that the knob doesn't jump if something else changed it */
		public String feedback = "";
		public double min = 0;
		public double max = 100;
		/** Change per second */
		public double speed = 5;

		public double value;
		public int direction;
		private int holdTimer;
		private int heldFor;
		private int feedbackDelay;
		private String lastSent = "";

		public float angle;
		public float lastAngle;

		public KnobUnit(int index) {
			this.label = "Knob " + (index + 1);
		}

		public void hold(int direction) {
			if(!active) return;
			if(this.direction != direction) {
				this.heldFor = 0;
				worldObj.playSoundEffect(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5, "random.click", 0.3F, direction > 0 ? 1.1F : 0.9F);
			}
			this.direction = direction;
			this.holdTimer = HOLD_TICKS;
		}

		public void update() {
			if(!active) {
				this.direction = 0;
				return;
			}

			if(holdTimer > 0) {
				this.holdTimer--;
				this.heldFor++;
				this.feedbackDelay = 20;
				// starts slowly, so that a short turn can be used for fine adjustments
				double factor = Math.min(1D, 0.2D + heldFor / 40D);
				this.value = MathHelper.clamp_double(value + direction * speed * factor / 20D, min, max);
				this.send();

				if(holdTimer <= 0) {
					this.direction = 0;
					this.heldFor = 0;
					worldObj.playSoundEffect(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5, "random.click", 0.2F, 0.7F);
					TileEntityRBMKKnob.this.markDirty();
				}
			} else if(feedbackDelay > 0) {
				this.feedbackDelay--;
			} else if(!feedback.isEmpty()) {
				RTTYChannel channel = RTTYSystem.listen(worldObj, feedback);
				if(channel != null && channel.signal != null) {
					double real = parse("" + channel.signal, value);
					if(Math.abs(real - value) >= 1D) this.value = MathHelper.clamp_double(real, min, max);
				}
			}
		}

		private void send() {
			String text = getValueText();
			if(rtty.isEmpty() || text.equals(lastSent)) return;
			this.lastSent = text;
			RTTYSystem.broadcast(worldObj, rtty, command.isEmpty() ? text : command.replace("$", text));
		}

		public String getValueText() {
			String text = String.format(Locale.US, "%.1f", value);
			return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
		}

		public void updateClient() {
			this.lastAngle = this.angle;
			this.angle += MathHelper.clamp_float(direction * 45F - angle, -15F, 15F);
		}
	}

	private static double parse(String text, double fallback) {
		try {
			double value = Double.parseDouble(text.trim().replace(',', '.'));
			return Double.isNaN(value) || Double.isInfinite(value) ? fallback : value;
		} catch(NumberFormatException ex) {
			return fallback;
		}
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		for(KnobUnit unit : units) {
			buf.writeBoolean(unit.active);
			buf.writeByte(unit.direction);
			buf.writeDouble(unit.value);
			buf.writeDouble(unit.min);
			buf.writeDouble(unit.max);
			buf.writeDouble(unit.speed);
			BufferUtil.writeString(buf, unit.label);
			BufferUtil.writeString(buf, unit.rtty);
			BufferUtil.writeString(buf, unit.command);
			BufferUtil.writeString(buf, unit.feedback);
		}
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		for(KnobUnit unit : units) {
			unit.active = buf.readBoolean();
			unit.direction = buf.readByte();
			unit.value = buf.readDouble();
			unit.min = buf.readDouble();
			unit.max = buf.readDouble();
			unit.speed = buf.readDouble();
			unit.label = BufferUtil.readString(buf);
			unit.rtty = BufferUtil.readString(buf);
			unit.command = BufferUtil.readString(buf);
			unit.feedback = BufferUtil.readString(buf);
		}
	}

	@Override public int getUnitCount() { return UNITS; }
	@Override public String[] getTextFields() { return new String[] {"label", "rtty", "command", "feedback", "min", "max", "speed"}; }
	@Override public String[] getToggles() { return new String[] {"active"}; }

	@Override
	public void writeSettings(NBTTagCompound nbt) {
		for(int i = 0; i < UNITS; i++) {
			KnobUnit unit = units[i];
			nbt.setBoolean("active" + i, unit.active);
			nbt.setString("label" + i, unit.label);
			nbt.setString("rtty" + i, unit.rtty);
			nbt.setString("command" + i, unit.command);
			nbt.setString("feedback" + i, unit.feedback);
			nbt.setString("min" + i, "" + unit.min);
			nbt.setString("max" + i, "" + unit.max);
			nbt.setString("speed" + i, "" + unit.speed);
		}
	}

	private void readSettings(NBTTagCompound nbt) {
		for(int i = 0; i < UNITS; i++) {
			KnobUnit unit = units[i];
			unit.active = nbt.getBoolean("active" + i);
			unit.label = nbt.getString("label" + i);
			unit.rtty = nbt.getString("rtty" + i);
			unit.command = nbt.getString("command" + i);
			unit.feedback = nbt.getString("feedback" + i);
			double min = parse(nbt.getString("min" + i), unit.min), max = parse(nbt.getString("max" + i), unit.max);
			unit.min = Math.min(min, max);
			unit.max = Math.max(min, max);
			unit.speed = Math.abs(parse(nbt.getString("speed" + i), unit.speed));
			unit.value = MathHelper.clamp_double(unit.value, unit.min, unit.max);
			unit.lastSent = "";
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
		for(int i = 0; i < UNITS; i++) units[i].value = nbt.getDouble("value" + i);
		this.readSettings(nbt);
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		this.writeSettings(nbt);
		for(int i = 0; i < UNITS; i++) nbt.setDouble("value" + i, units[i].value);
	}

	@Override public Container provideContainer(int ID, EntityPlayer player, World world, int x, int y, int z) { return null; }
	@Override @SideOnly(Side.CLIENT) public Object provideGUI(int ID, EntityPlayer player, World world, int x, int y, int z) { return new GUIScreenPanelUnits(this, this); }
}
