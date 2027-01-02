package com.hbm.sound;

import com.hbm.entity.mob.EntityDuck;

import net.minecraft.client.audio.MovingSound;
import net.minecraft.util.ResourceLocation;

/** Plays once and stays with the duck wherever it goes */
public class MovingSoundRoyalDuck extends MovingSound {

	private final EntityDuck duck;

	public MovingSoundRoyalDuck(EntityDuck duck) {
		super(new ResourceLocation("hbm:entity.royalDuck"));
		this.duck = duck;
		this.repeat = false;
		this.volume = 6F; // can be heard from almost 100 blocks away
		this.update();
	}

	@Override
	public void update() {
		// if the duck is gone then the rest plays wherever it was last seen
		if(duck.isDead) return;
		this.xPosF = (float) duck.posX;
		this.yPosF = (float) duck.posY;
		this.zPosF = (float) duck.posZ;
	}
}
