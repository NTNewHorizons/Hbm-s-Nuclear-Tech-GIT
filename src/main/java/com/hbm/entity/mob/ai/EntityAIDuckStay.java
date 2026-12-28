package com.hbm.entity.mob.ai;

import com.hbm.entity.mob.EntityDuck;

import net.minecraft.entity.ai.EntityAIBase;

public class EntityAIDuckStay extends EntityAIBase {

	private final EntityDuck duck;

	public EntityAIDuckStay(EntityDuck duck) {
		this.duck = duck;
		this.setMutexBits(1);
	}

	@Override
	public boolean shouldExecute() {
		return duck.isStaying();
	}

	@Override
	public void startExecuting() {
		duck.getNavigator().clearPathEntity();
	}
}
