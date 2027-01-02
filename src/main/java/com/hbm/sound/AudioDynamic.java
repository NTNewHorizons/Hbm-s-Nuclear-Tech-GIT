package com.hbm.sound;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

@SideOnly(Side.CLIENT)
public class AudioDynamic extends MovingSound {

	public float maxVolume = 1;
	public float range;
	public int keepAlive;
	public int timeSinceKA;
	public boolean shouldExpire = false;
	/** 0 is a single point, which can only be heard in one ear if it is right next to the player. Higher values spread big machines over both ears */
	public float spread;
	// shitty addition that should make looped sounds on tools and guns work right
	// position updates happen automatically and if the parent is the client player, volume is always on max
	public Entity parentEntity = null;

	protected AudioDynamic(ResourceLocation loc) {
		super(loc);
		this.repeat = true;
		// the volume is calculated in here, ModEventHandlerClient turns the additional falloff of this type off.
		// Sounds without attenuation count as interface sounds for other mods (Hodgepodge), which then ignore their position
		this.field_147666_i = ISound.AttenuationType.LINEAR;
		this.range = 10;
	}

	public void setPosition(float x, float y, float z) {
		this.xPosF = x;
		this.yPosF = y;
		this.zPosF = z;
	}

	// a sound from above is the same for both ears, the real distance is already part of the volume
	@Override
	public float getYPosF() {
		EntityClientPlayerMP player = Minecraft.getMinecraft().thePlayer;
		if(spread <= 0 || player == null) return yPosF;
		return yPosF + (float) Math.sqrt(Math.pow(xPosF - player.posX, 2) + Math.pow(zPosF - player.posZ, 2)) * spread;
	}

	public void setSpread(float spread) {
		this.spread = spread;
	}

	public void attachTo(Entity e) {
		this.parentEntity = e;
	}

	@Override
	public void update() {

		this.updateLoudness();

		if(this.shouldExpire) {

			if(this.timeSinceKA > this.keepAlive) {
				this.stop();
			}

			this.timeSinceKA++;
		}
	}

	private void updateLoudness() {

		EntityClientPlayerMP player = Minecraft.getMinecraft().thePlayer;
		float f = 0;

		if(parentEntity != null && player != parentEntity) {
			this.setPosition((float) parentEntity.posX, (float) parentEntity.posY, (float) parentEntity.posZ);
		}

		// only adjust volume over distance if the sound isn't attached to this entity
		if(player != null && player != parentEntity) {
			f = (float)Math.sqrt(Math.pow(getXPosF() - player.posX, 2) + Math.pow((spread > 0 ? yPosF : getYPosF()) - player.posY, 2) + Math.pow(getZPosF() - player.posZ, 2));
			volume = func(f);
		} else {
			// shitty hack that prevents stereo weirdness when using 0 0 0
			if(player == parentEntity) this.setPosition((float) parentEntity.posX, (float) parentEntity.posY + 10, (float) parentEntity.posZ);
			volume = maxVolume;
		}
	}

	public void start() {
		// otherwise the first tick is played at full volume, no matter how far away it is. Silent sounds would not be started at all
		if(Minecraft.getMinecraft().thePlayer != null) {
			this.updateLoudness();
			this.volume = Math.max(volume, 0.001F);
		}
		Minecraft.getMinecraft().getSoundHandler().playSound(this);
	}

	public void stop() {
		Minecraft.getMinecraft().getSoundHandler().stopSound(this);
	}

	public void setVolume(float volume) {
		this.maxVolume = volume;
	}

	public void setRange(float range) {
		this.range = range;
	}

	public void setKeepAlive(int keepAlive) {
		this.keepAlive = keepAlive;
		this.shouldExpire = true;
	}

	public void keepAlive() {
		this.timeSinceKA = 0;
	}

	public void setPitch(float pitch) {
		this.field_147663_c = pitch;
	}

	public float func(float dist) {
		return (dist / range) * -maxVolume + maxVolume;
	}

	public boolean isPlaying() {
		return Minecraft.getMinecraft().getSoundHandler().isSoundPlaying(this);
	}

	public void setRepeat(boolean repeat) {
		this.repeat = repeat;
	}
}
