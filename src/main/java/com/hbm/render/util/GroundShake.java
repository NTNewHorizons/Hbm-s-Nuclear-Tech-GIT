package com.hbm.render.util;

import com.hbm.config.ClientConfig;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent.ClientTickEvent;
import cpw.mods.fml.common.gameevent.TickEvent.Phase;
import cpw.mods.fml.common.gameevent.TickEvent.RenderTickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

/** Shakes the camera of a player who stands on trembling ground. Only moves the view while a frame is being drawn, the player's real position and rotation stay as they are */
@SideOnly(Side.CLIENT)
public class GroundShake {

	private static double target;
	private static double strength;
	private static double lastStrength;

	private EntityPlayer shaken;
	private float pitch;
	private float yaw;
	private float height;

	/** Has to be called every tick for as long as the ground shakes, the strongest source counts */
	public static void shake(double amount) {
		target = Math.max(target, amount);
	}

	@SubscribeEvent
	public void onClientTick(ClientTickEvent event) {
		if(event.phase != Phase.END || Minecraft.getMinecraft().isGamePaused()) return;
		lastStrength = strength;
		strength += (target - strength) * 0.25D;
		if(strength < 0.001D) strength = 0D;
		target = 0D;
	}

	@SubscribeEvent
	public void onRenderTick(RenderTickEvent event) {
		if(event.phase == Phase.END) {
			if(shaken == null) return;
			this.move(-1F);
			this.shaken = null;
			return;
		}

		Minecraft mc = Minecraft.getMinecraft();
		double shake = (lastStrength + (strength - lastStrength) * event.renderTickTime) * ClientConfig.TURBINE_SHAKE_STRENGTH.get();
		if(shake <= 0D || mc.thePlayer == null || mc.isGamePaused()) return;

		double time = (System.currentTimeMillis() % 100_000) / 1000D;
		this.pitch = (float) ((Math.sin(time * 83D) + Math.sin(time * 57D) * 0.6D) * 0.55D * shake);
		this.yaw = (float) ((Math.sin(time * 71D) + Math.sin(time * 43D) * 0.6D) * 0.35D * shake);
		this.height = (float) ((Math.sin(time * 97D) + Math.sin(time * 61D) * 0.5D) * 0.045D * shake);
		this.shaken = mc.thePlayer;
		this.move(1F);
	}

	private void move(float direction) {
		shaken.rotationPitch += pitch * direction;
		shaken.prevRotationPitch += pitch * direction;
		shaken.rotationYaw += yaw * direction;
		shaken.prevRotationYaw += yaw * direction;
		shaken.yOffset += height * direction;
	}
}
