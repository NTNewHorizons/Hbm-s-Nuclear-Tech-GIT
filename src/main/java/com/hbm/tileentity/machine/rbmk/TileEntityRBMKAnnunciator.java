package com.hbm.tileentity.machine.rbmk;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

import com.hbm.tileentity.TileEntityLoadedBase;
import com.hbm.util.fauxpointtwelve.BlockPos;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

/** Six alarm windows that set themselves up for the linked machine. Acknowledging one panel acknowledges all panels that touch it. */
public class TileEntityRBMKAnnunciator extends TileEntityRBMKLinkedPanel {

	/** NEW flashes with sound, ACKNOWLEDGED is lit, CLEARED flashes slowly because nobody has noticed it yet */
	public static final byte OFF = 0, NEW = 1, ACKNOWLEDGED = 2, CLEARED = 3;

	public byte[] windows = new byte[PlantAlarms.WINDOWS];
	private int horn;

	@Override
	protected void updateServer(TileEntityLoadedBase target) {
		if(target == null) return;
		PanelType type = PanelType.fromTile(target);
		boolean sound = false, critical = false;

		for(int i = 0; i < windows.length; i++) {
			PlantAlarms alarm = PlantAlarms.get(type, i);
			boolean active = alarm != null && alarm.isActive(target, reactor);

			if(active && (windows[i] == OFF || windows[i] == CLEARED)) windows[i] = NEW;
			if(!active && windows[i] == NEW) windows[i] = alarm == null ? OFF : CLEARED;
			if(!active && windows[i] == ACKNOWLEDGED) windows[i] = OFF;

			if(windows[i] == NEW) {
				sound = true;
				critical |= alarm.critical;
			}
		}

		if(horn > 0) horn--;
		if(sound && horn <= 0) {
			worldObj.playSoundEffect(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5, critical ? "hbm:alarm.beepSiren" : "note.pling", critical ? 1F : 0.6F, critical ? 1F : 1.5F);
			this.horn = critical ? 60 : 40;
		}
	}

	private void acknowledge() {
		for(int i = 0; i < windows.length; i++) {
			if(windows[i] == NEW) windows[i] = ACKNOWLEDGED;
			if(windows[i] == CLEARED) windows[i] = OFF;
		}
		this.markDirty();
	}

	public void acknowledgeAll() {
		Set<BlockPos> visited = new HashSet<>();
		ArrayDeque<TileEntityRBMKAnnunciator> queue = new ArrayDeque<>();
		visited.add(new BlockPos(xCoord, yCoord, zCoord));
		queue.add(this);

		while(!queue.isEmpty() && visited.size() < 1_000) {
			TileEntityRBMKAnnunciator panel = queue.poll();
			panel.acknowledge();
			for(ForgeDirection dir : ForgeDirection.VALID_DIRECTIONS) {
				int x = panel.xCoord + dir.offsetX, y = panel.yCoord + dir.offsetY, z = panel.zCoord + dir.offsetZ;
				if(!visited.add(new BlockPos(x, y, z)) || !worldObj.blockExists(x, y, z)) continue;
				TileEntity tile = worldObj.getTileEntity(x, y, z);
				if(tile instanceof TileEntityRBMKAnnunciator) queue.add((TileEntityRBMKAnnunciator) tile);
			}
		}
		worldObj.playSoundEffect(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5, "random.click", 0.5F, 0.8F);
	}

	@Override
	public void setTarget(int x, int y, int z) {
		super.setTarget(x, y, z);
		this.windows = new byte[PlantAlarms.WINDOWS];
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		buf.writeBytes(windows);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		buf.readBytes(windows);
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		byte[] saved = nbt.getByteArray("windows");
		if(saved.length == windows.length) this.windows = saved;
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		nbt.setByteArray("windows", windows.clone());
	}
}
