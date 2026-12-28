package com.hbm.entity.mob.ai;

import com.hbm.entity.mob.EntityDuck;

import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** Walks after the owner and catches up like a wolf does when it's too far behind */
public class EntityAIDuckFollow extends EntityAIBase {

	private static final double START = 4D * 4D;
	private static final double STOP = 2.5D * 2.5D;
	private static final double TELEPORT = 12D * 12D;

	private final EntityDuck duck;
	private final double speed;
	private EntityPlayer owner;
	private int timer;

	public EntityAIDuckFollow(EntityDuck duck, double speed) {
		this.duck = duck;
		this.speed = speed;
		this.setMutexBits(3);
	}

	@Override
	public boolean shouldExecute() {
		if(!duck.isFollowing() || duck.ownerName.isEmpty()) return false;
		owner = duck.worldObj.getPlayerEntityByName(duck.ownerName);
		return owner != null && duck.getDistanceSqToEntity(owner) > START;
	}

	@Override
	public boolean continueExecuting() {
		return duck.isFollowing() && owner.isEntityAlive() && owner.worldObj == duck.worldObj && duck.getDistanceSqToEntity(owner) > STOP;
	}

	@Override
	public void startExecuting() {
		timer = 0;
	}

	@Override
	public void resetTask() {
		owner = null;
		duck.getNavigator().clearPathEntity();
	}

	@Override
	public void updateTask() {
		duck.getLookHelper().setLookPositionWithEntity(owner, 10F, duck.getVerticalFaceSpeed());

		if(--timer > 0) return;
		timer = 10;

		double dist = duck.getDistanceSqToEntity(owner);
		if(dist < TELEPORT) {
			duck.getNavigator().tryMoveToEntityLiving(owner, speed);
			return;
		}

		if(duck.getLeashed()) return;

		World world = duck.worldObj;
		int x = MathHelper.floor_double(owner.posX) - 2;
		int y = MathHelper.floor_double(owner.boundingBox.minY);
		int z = MathHelper.floor_double(owner.posZ) - 2;

		for(int i = 0; i <= 4; i++) {
			for(int j = 0; j <= 4; j++) {
				if(i >= 1 && i <= 3 && j >= 1 && j <= 3) continue;
				if(!World.doesBlockHaveSolidTopSurface(world, x + i, y - 1, z + j)) continue;
				if(world.getBlock(x + i, y, z + j).isNormalCube() || world.getBlock(x + i, y + 1, z + j).isNormalCube()) continue;

				duck.setLocationAndAngles(x + i + 0.5D, y, z + j + 0.5D, duck.rotationYaw, duck.rotationPitch);
				duck.getNavigator().clearPathEntity();
				return;
			}
		}
	}
}
