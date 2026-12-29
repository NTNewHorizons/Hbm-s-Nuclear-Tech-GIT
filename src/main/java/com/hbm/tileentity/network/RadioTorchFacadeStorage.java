package com.hbm.tileentity.network;

import com.hbm.handler.ae2.AE2FacadeHelper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.util.ForgeDirection;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Per-face AE2 facade storage and geometry helper for Redstone-over-Radio torches.
 * Contains no direct AE2 class references so it loads cleanly whether or not AE2 is installed.
 */
public class RadioTorchFacadeStorage {

	public static final double THICKNESS = 2.0D / 16.0D;
	public static final String NBT_KEY = "ae2Facades";

	private final ItemStack[] facades = new ItemStack[6];
	private final Block[] cachedBlocks = new Block[6];
	private final int[] cachedMetas = new int[6];
	private final int[] cachedColors = new int[6];
	private boolean hasAny = false;

	public RadioTorchFacadeStorage() {
		Arrays.fill(this.cachedColors, -1);
	}

	public boolean hasAnyFacade() {
		return this.hasAny;
	}

	public boolean hasFacade(int side) {
		return side >= 0 && side < 6 && this.facades[side] != null;
	}

	public boolean hasFacade(ForgeDirection side) {
		return side != null && side != ForgeDirection.UNKNOWN && hasFacade(side.ordinal());
	}

	public ItemStack getFacadeStack(int side) {
		return (side >= 0 && side < 6) ? this.facades[side] : null;
	}

	public ItemStack getFacadeStackCopy(int side) {
		ItemStack stack = getFacadeStack(side);
		return stack != null ? stack.copy() : null;
	}

	public Block getFacadeBlock(int side) {
		return (side >= 0 && side < 6) ? this.cachedBlocks[side] : null;
	}

	public int getFacadeMeta(int side) {
		return (side >= 0 && side < 6) ? this.cachedMetas[side] : 0;
	}

	public boolean isFacadeTransparent(int side) {
		Block block = getFacadeBlock(side);
		return block == null || !block.isOpaqueCube();
	}

	@SideOnly(Side.CLIENT)
	public int getFacadeColor(int side) {
		if(side < 0 || side >= 6 || this.facades[side] == null) return 0xFFFFFF;
		int color = this.cachedColors[side];
		if(color == -1) {
			color = AE2FacadeHelper.getFacadeColor(this.facades[side]);
			this.cachedColors[side] = color;
		}
		return color;
	}

	public boolean setFacade(int side, ItemStack stack) {
		if(side < 0 || side >= 6 || stack == null || this.facades[side] != null) return false;
		if(!AE2FacadeHelper.isFacadeItem(stack)) return false;

		ItemStack copy = stack.copy();
		copy.stackSize = 1;
		this.facades[side] = copy;
		updateSlotCache(side);
		this.hasAny = true;
		return true;
	}

	public ItemStack removeFacade(int side) {
		if(side < 0 || side >= 6 || this.facades[side] == null) return null;

		ItemStack removed = this.facades[side];
		this.facades[side] = null;
		updateSlotCache(side);
		recomputeHasAny();
		return removed;
	}

	public List<ItemStack> clearAndCollectDrops() {
		List<ItemStack> drops = new ArrayList<ItemStack>();
		if(!this.hasAny) return drops;

		for(int i = 0; i < 6; i++) {
			if(this.facades[i] != null) {
				drops.add(this.facades[i]);
				this.facades[i] = null;
				updateSlotCache(i);
			}
		}
		this.hasAny = false;
		return drops;
	}

	public void clearWithoutDrops() {
		if(!this.hasAny) return;
		for(int i = 0; i < 6; i++) {
			this.facades[i] = null;
			updateSlotCache(i);
		}
		this.hasAny = false;
	}

	public void writeToNBT(NBTTagCompound nbt) {
		if(!this.hasAny) return;

		NBTTagCompound tag = new NBTTagCompound();
		for(int i = 0; i < 6; i++) {
			if(this.facades[i] != null) {
				NBTTagCompound itemTag = new NBTTagCompound();
				this.facades[i].writeToNBT(itemTag);
				tag.setTag(Integer.toString(i), itemTag);
			}
		}
		nbt.setTag(NBT_KEY, tag);
	}

	/**
	 * Reads facades from NBT and returns true if any slot changed.
	 */
	public boolean readFromNBT(NBTTagCompound nbt) {
		boolean changed = false;
		boolean any = false;
		NBTTagCompound tag = nbt.hasKey(NBT_KEY) ? nbt.getCompoundTag(NBT_KEY) : null;

		for(int i = 0; i < 6; i++) {
			ItemStack next = null;
			if(tag != null && tag.hasKey(Integer.toString(i))) {
				ItemStack loaded = ItemStack.loadItemStackFromNBT(tag.getCompoundTag(Integer.toString(i)));
				if(loaded != null) {
					loaded.stackSize = 1;
					next = loaded;
				}
			}

			if(!ItemStack.areItemStacksEqual(this.facades[i], next)) {
				this.facades[i] = next;
				updateSlotCache(i);
				changed = true;
			}
			if(this.facades[i] != null) {
				any = true;
			}
		}

		this.hasAny = any;
		return changed;
	}

	private void updateSlotCache(int side) {
		ItemStack stack = this.facades[side];
		if(stack == null) {
			this.cachedBlocks[side] = null;
			this.cachedMetas[side] = 0;
		} else {
			this.cachedBlocks[side] = AE2FacadeHelper.getFacadeBlock(stack);
			this.cachedMetas[side] = AE2FacadeHelper.getFacadeMeta(stack);
		}
		this.cachedColors[side] = -1;
	}

	private void recomputeHasAny() {
		for(int i = 0; i < 6; i++) {
			if(this.facades[i] != null) {
				this.hasAny = true;
				return;
			}
		}
		this.hasAny = false;
	}

	/**
	 * Returns the mitered block-local [0..1]^3 AABB for the facade plate on {@code side}.
	 * Adjacent plates are trimmed in AE2's priority order (Y full, Z trimmed by Y, X trimmed by Y and Z)
	 * so plates are completely disjoint with no overlapping geometry or Z-fighting.
	 */
	public AxisAlignedBB getFacadeBox(int side) {
		double minX = 0.0D, minY = 0.0D, minZ = 0.0D;
		double maxX = 1.0D, maxY = 1.0D, maxZ = 1.0D;

		switch(side) {
			case 0: // DOWN
				maxY = THICKNESS;
				break;
			case 1: // UP
				minY = 1.0D - THICKNESS;
				break;
			case 2: // NORTH
				maxZ = THICKNESS;
				if(hasFacade(0)) minY = THICKNESS;
				if(hasFacade(1)) maxY = 1.0D - THICKNESS;
				break;
			case 3: // SOUTH
				minZ = 1.0D - THICKNESS;
				if(hasFacade(0)) minY = THICKNESS;
				if(hasFacade(1)) maxY = 1.0D - THICKNESS;
				break;
			case 4: // WEST
				maxX = THICKNESS;
				if(hasFacade(0)) minY = THICKNESS;
				if(hasFacade(1)) maxY = 1.0D - THICKNESS;
				if(hasFacade(2)) minZ = THICKNESS;
				if(hasFacade(3)) maxZ = 1.0D - THICKNESS;
				break;
			case 5: // EAST
				minX = 1.0D - THICKNESS;
				if(hasFacade(0)) minY = THICKNESS;
				if(hasFacade(1)) maxY = 1.0D - THICKNESS;
				if(hasFacade(2)) minZ = THICKNESS;
				if(hasFacade(3)) maxZ = 1.0D - THICKNESS;
				break;
			default:
				return null;
		}

		return AxisAlignedBB.getBoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
	}

	/**
	 * Determines which facade plate (0..5) was clicked from block-local hit coordinates, or -1 if none.
	 */
	public int selectFacade(int sideHit, float hitX, float hitY, float hitZ) {
		if(!this.hasAny) return -1;

		Vec3 hitVec = Vec3.createVectorHelper(hitX, hitY, hitZ);
		double eps = 0.005D;

		if(sideHit >= 0 && sideHit < 6 && hasFacade(sideHit)) {
			AxisAlignedBB box = getFacadeBox(sideHit);
			if(box != null && box.expand(eps, eps, eps).isVecInside(hitVec)) {
				return sideHit;
			}
		}

		for(int i = 0; i < 6; i++) {
			if(i == sideHit || !hasFacade(i)) continue;
			AxisAlignedBB box = getFacadeBox(i);
			if(box != null && box.expand(eps, eps, eps).isVecInside(hitVec)) {
				return i;
			}
		}

		return -1;
	}
}
