package com.hbm.sound;

import net.minecraft.entity.Entity;

public class AudioWrapper {

	public void setKeepAlive(int keepAlive) { }
	public void keepAlive() { }

	public void updatePosition(float x, float y, float z) { }
	public void attachTo(Entity e) { }

	public void updateVolume(float volume) { }
	public void updateRange(float range) { }
	
	/** How much the sound of a big machine is spread over both ears, 0 is a single point */
	public AudioWrapper setSpread(float spread) { return this; }

	public void updatePitch(float pitch) { }

	public float getVolume() { return 0F; }
	public float getRange() { return 0F; }
	
	public float getPitch() { return 0F; }
	
	public void setDoesRepeat(boolean repeats) { }
	
	public void startSound() { }
	
	public void stopSound() { }
	
	public boolean isPlaying() { return false; }
}
