package com.hbm.entity.projectile;

import java.util.ArrayList;
import java.util.List;

import com.hbm.blocks.ModBlocks;
import com.hbm.blocks.machine.rbmk.RBMKShield;
import com.hbm.lib.ModDamageSource;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/**
 * The upper biological shield of a melted down RBMK. Tumbles through the air, smashes through whatever
 * it has enough energy for and turns into blocks in the position in which it got stuck.
 */
public class EntityRBMKShield extends Entity {

	private static final int[][] NEIGHBORS = { {1, 0}, {-1, 0}, {0, 1}, {0, -1} };

	public float tilt;
	public float lastTilt;

	public EntityRBMKShield(World world) {
		super(world);
		this.setSize(1F, 1F);
		this.noClip = true;
		this.ignoreFrustumCheck = true;
	}

	/** The mask has the ColumnType ordinal of every column in the reactor's bounding box or -1, the position is the center of that box */
	public EntityRBMKShield(World world, double x, double y, double z, int[][] mask) {
		this(world);
		this.setPosition(x, y, z);
		this.setMask(mask);

		float angle = rand.nextFloat() * (float) Math.PI * 2F;
		double speed = 0.15D + rand.nextDouble() * 0.3D;
		this.motionX = MathHelper.cos(angle) * speed;
		this.motionZ = MathHelper.sin(angle) * speed;
		this.motionY = 1.4D + rand.nextDouble() * 0.6D;
		this.setAxis(rand.nextFloat() * (float) Math.PI * 2F);
		this.setSpin((1F + rand.nextFloat() * 5F) * (rand.nextBoolean() ? 1F : -1F));
	}

	@Override
	protected void entityInit() {
		this.dataWatcher.addObject(20, "");
		this.dataWatcher.addObject(21, 0F);
		this.dataWatcher.addObject(22, 0F);
		this.dataWatcher.addObject(23, 0F);
	}

	private String cachedShape = "";
	private int[][] mask = new int[0][0];

	/** Columns the shield used to cover, [x][z], -1 for none */
	public int[][] getMask() {
		String shape = this.dataWatcher.getWatchableObjectString(20);
		if(!shape.equals(cachedShape)) {
			String[] rows = shape.split(",");
			int[][] parsed = new int[rows.length][rows[0].length()];
			for(int i = 0; i < rows.length; i++) for(int k = 0; k < rows[0].length(); k++) parsed[i][k] = rows[i].charAt(k) - 'a' - 1;
			this.mask = parsed;
			this.cachedShape = shape;
		}
		return mask;
	}

	private void setMask(int[][] mask) {
		StringBuilder shape = new StringBuilder();
		for(int[] row : mask) {
			if(shape.length() > 0) shape.append(',');
			for(int column : row) shape.append((char) ('a' + 1 + column));
		}
		this.dataWatcher.updateObject(20, shape.toString());
	}

	public static boolean isInMask(int[][] mask, int x, int z) {
		return x >= 0 && x < mask.length && z >= 0 && z < mask[x].length && mask[x][z] >= 0;
	}

	private static boolean isRim(int[][] mask, int x, int z) {
		return !isInMask(mask, x - 1, z) || !isInMask(mask, x + 1, z) || !isInMask(mask, x, z - 1) || !isInMask(mask, x, z + 1);
	}

	/** Distance from the center to the furthest possible corner */
	private int getReach() {
		int[][] mask = getMask();
		double width = mask.length, length = mask.length > 0 ? mask[0].length : 0;
		return MathHelper.ceiling_double_int(Math.sqrt(width * width + length * length) / 2D);
	}

	/** Direction of the horizontal axis the shield tumbles around, in radians */
	public float getAxis() { return this.dataWatcher.getWatchableObjectFloat(21); }
	public void setAxis(float axis) { this.dataWatcher.updateObject(21, axis); }
	/** Degrees per tick */
	public float getSpin() { return this.dataWatcher.getWatchableObjectFloat(22); }
	public void setSpin(float spin) { this.dataWatcher.updateObject(22, spin); }

	@Override
	public void onUpdate() {
		this.prevPosX = this.posX;
		this.prevPosY = this.posY;
		this.prevPosZ = this.posZ;
		this.lastTilt = this.tilt;

		if(worldObj.isRemote) {
			this.tilt = this.dataWatcher.getWatchableObjectFloat(23);
			return;
		}

		int reach = getReach();
		int x = MathHelper.floor_double(posX);
		int z = MathHelper.floor_double(posZ);
		if(reach <= 0 || posY < 0 || ticksExisted > 1200 || !worldObj.checkChunksExist(x - reach - 2, 64, z - reach - 2, x + reach + 2, 64, z + reach + 2)) {
			this.setDead();
			return;
		}

		this.motionY -= 0.04D;
		this.tilt += getSpin();
		this.dataWatcher.updateObject(23, tilt);

		int steps = Math.max(1, MathHelper.ceiling_double_int(getSpeed() / 0.5D));
		for(int i = 0; i < steps; i++) {
			double nextX = posX + motionX / steps;
			double nextY = posY + motionY / steps;
			double nextZ = posZ + motionZ / steps;

			if(!smash(nextX, nextY, nextZ)) {
				if(motionY > 0) {
					// stopped by a ceiling
					this.motionY = 0;
				} else if(motionX * motionX + motionZ * motionZ > 0.0001D) {
					// stopped by a wall or the ground, only the next failure is the real end
					this.motionX = this.motionZ = 0;
				} else {
					settle();
				}
				return;
			}

			this.setPosition(nextX, nextY, nextZ);
		}
	}

	private double getSpeed() {
		return Math.sqrt(motionX * motionX + motionY * motionY + motionZ * motionZ);
	}

	/** All block positions the shield occupies with its center at the given position, followed by the position in the mask */
	private List<int[]> getShape(double cX, double cY, double cZ) {
		int[][] mask = getMask();
		int reach = getReach();
		cY += 0.5D;

		double rad = Math.toRadians(tilt);
		double sin = Math.sin(rad), cos = Math.cos(rad);
		double aX = Math.cos(getAxis()), aZ = Math.sin(getAxis());

		// the reactor's x and z direction and the upwards direction after tumbling
		double[] dirX = { cos + aX * aX * (1 - cos), aZ * sin, aX * aZ * (1 - cos) };
		double[] dirZ = { aX * aZ * (1 - cos), -aX * sin, cos + aZ * aZ * (1 - cos) };
		double[] normal = { -aZ * sin, cos, aX * sin };

		// walks along the two flattest axes, so that every line of blocks is hit exactly once and there are no holes
		int main = 1;
		if(Math.abs(normal[0]) > Math.abs(normal[main])) main = 0;
		if(Math.abs(normal[2]) > Math.abs(normal[main])) main = 2;
		int u = (main + 1) % 3, v = (main + 2) % 3;

		double[] center = { cX, cY, cZ };
		double[] point = new double[3];
		List<int[]> shape = new ArrayList<>();

		for(int i = MathHelper.floor_double(center[u]) - reach; i <= MathHelper.floor_double(center[u]) + reach; i++) {
			for(int j = MathHelper.floor_double(center[v]) - reach; j <= MathHelper.floor_double(center[v]) + reach; j++) {
				point[u] = i + 0.5D - center[u];
				point[v] = j + 0.5D - center[v];
				point[main] = -(normal[u] * point[u] + normal[v] * point[v]) / normal[main];

				int x = MathHelper.floor_double(point[0] * dirX[0] + point[1] * dirX[1] + point[2] * dirX[2] + mask.length / 2D);
				int z = MathHelper.floor_double(point[0] * dirZ[0] + point[1] * dirZ[1] + point[2] * dirZ[2] + mask[0].length / 2D);
				if(!isInMask(mask, x, z)) continue;

				shape.add(new int[] {
						MathHelper.floor_double(center[0] + point[0]),
						MathHelper.floor_double(center[1] + point[1]),
						MathHelper.floor_double(center[2] + point[2]),
						x, z });
			}
		}
		return shape;
	}

	/** Breaks everything in the way, or as much as there is energy for. Returns false if the shield got stopped. */
	private boolean smash(double cX, double cY, double cZ) {

		List<int[]> shape = getShape(cX, cY, cZ);
		List<int[]> hit = new ArrayList<>();
		for(int[] pos : shape) if(isSolid(pos[0], pos[1], pos[2])) hit.add(pos);

		if(hit.isEmpty()) return true;

		double speed = getSpeed();
		double energy = 0.5D * speed * speed * shape.size();
		double total = 0;
		double[] costs = new double[hit.size()];
		for(int i = 0; i < costs.length; i++) total += costs[i] = getCost(hit.get(i));

		boolean passed = total < energy;
		double budget = energy;
		for(int i = 0; i < costs.length; i++) {
			if(!passed && costs[i] > budget) continue;
			budget -= costs[i];
			int[] pos = hit.get(i);
			if(rand.nextInt(4) == 0) worldObj.playAuxSFX(2001, pos[0], pos[1], pos[2], Block.getIdFromBlock(worldObj.getBlock(pos[0], pos[1], pos[2])));
			worldObj.setBlockToAir(pos[0], pos[1], pos[2]);
		}

		crush();
		worldObj.playSoundEffect(cX, cY, cZ, "hbm:block.debris", 5F, 0.5F + rand.nextFloat() * 0.25F);

		if(passed) {
			double mult = Math.sqrt(1D - total / energy);
			this.motionX = motionX * mult + rand.nextGaussian() * 0.02D;
			this.motionY *= mult;
			this.motionZ = motionZ * mult + rand.nextGaussian() * 0.02D;
		}

		this.setSpin(MathHelper.clamp_float(getSpin() * 0.8F + (float) rand.nextGaussian() * 1.5F, -10F, 10F));
		return passed;
	}

	private boolean isSolid(int x, int y, int z) {
		return worldObj.getBlock(x, y, z).getMaterial().blocksMovement();
	}

	/** Tougher blocks take more energy, and so do blocks with something solid behind them, like the ground or a thick roof */
	private double getCost(int[] pos) {
		Block b = worldObj.getBlock(pos[0], pos[1], pos[2]);
		if(b.getBlockHardness(worldObj, pos[0], pos[1], pos[2]) < 0) return Double.POSITIVE_INFINITY;

		int dir = motionY > 0 ? 1 : -1;
		int backing = 0;
		while(backing < 3 && isSolid(pos[0], pos[1] + dir * (backing + 1), pos[2])) backing++;

		return 0.08D * Math.sqrt(Math.max(b.getExplosionResistance(this), 0.25F)) * (1 + backing * 2);
	}

	private void crush() {
		int reach = getReach();
		List<EntityLivingBase> entities = worldObj.getEntitiesWithinAABB(EntityLivingBase.class, AxisAlignedBB.getBoundingBox(posX - reach, posY - 2, posZ - reach, posX + reach, posY + 2, posZ + reach));
		for(EntityLivingBase e : entities) e.attackEntityFrom(ModDamageSource.rubble, 100F);
	}

	// small bits that broke off would otherwise hang in the air
	private static boolean[][] getLargestPiece(boolean[][] intact) {
		boolean[][] visited = new boolean[intact.length][intact[0].length];
		List<int[]> largest = new ArrayList<>();

		for(int i = 0; i < intact.length; i++) for(int k = 0; k < intact[i].length; k++) {
			if(!intact[i][k] || visited[i][k]) continue;
			List<int[]> piece = new ArrayList<>();
			piece.add(new int[] {i, k});
			visited[i][k] = true;

			for(int n = 0; n < piece.size(); n++) {
				for(int[] dir : NEIGHBORS) {
					int x = piece.get(n)[0] + dir[0], z = piece.get(n)[1] + dir[1];
					if(x < 0 || z < 0 || x >= intact.length || z >= intact[x].length || !intact[x][z] || visited[x][z]) continue;
					visited[x][z] = true;
					piece.add(new int[] {x, z});
				}
			}
			if(piece.size() > largest.size()) largest = piece;
		}

		boolean[][] result = new boolean[intact.length][intact[0].length];
		for(int[] pos : largest) result[pos[0]][pos[1]] = true;
		return result;
	}

	/** Whether a neighboring part of the shield has been torn off */
	private static boolean isTorn(int[][] mask, boolean[][] intact, int x, int z) {
		for(int[] dir : NEIGHBORS) if(isInMask(mask, x + dir[0], z + dir[1]) && !intact[x + dir[0]][z + dir[1]]) return true;
		return false;
	}

	private void settle() {
		int[][] mask = getMask();
		boolean[][] intact = new boolean[mask.length][mask[0].length];
		for(int i = 0; i < mask.length; i++) for(int k = 0; k < mask[i].length; k++) {
			intact[i][k] = mask[i][k] >= 0 && rand.nextInt(isRim(mask, i, k) ? 3 : 15) != 0;
		}
		intact = getLargestPiece(intact);

		for(int[] pos : getShape(posX, posY, posZ)) {
			int x = pos[3], z = pos[4];
			if(!intact[x][z]) continue;
			if(!worldObj.getBlock(pos[0], pos[1], pos[2]).isReplaceable(worldObj, pos[0], pos[1], pos[2])) continue;
			worldObj.setBlock(pos[0], pos[1], pos[2], ModBlocks.rbmk_shield, isTorn(mask, intact, x, z) && rand.nextInt(3) != 0 ? RBMKShield.SCORCHED : mask[x][z], 3);
		}

		crush();
		worldObj.newExplosion(this, posX, posY + 1, posZ, 3F, false, false);
		worldObj.playSoundEffect(posX, posY, posZ, "hbm:block.debris", 10F, 0.5F);
		this.setDead();
	}

	@Override
	public boolean isInRangeToRenderDist(double distance) {
		return distance < 256D * 256D;
	}

	@Override
	protected void readEntityFromNBT(NBTTagCompound nbt) {
		this.dataWatcher.updateObject(20, nbt.getString("shape"));
		this.setAxis(nbt.getFloat("axis"));
		this.setSpin(nbt.getFloat("spin"));
		this.tilt = nbt.getFloat("tilt");
	}

	@Override
	protected void writeEntityToNBT(NBTTagCompound nbt) {
		nbt.setString("shape", this.dataWatcher.getWatchableObjectString(20));
		nbt.setFloat("axis", getAxis());
		nbt.setFloat("spin", getSpin());
		nbt.setFloat("tilt", tilt);
	}
}
