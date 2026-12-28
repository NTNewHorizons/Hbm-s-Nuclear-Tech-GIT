package com.hbm.render.entity.mob;

import org.lwjgl.opengl.GL11;

import com.hbm.entity.mob.EntityDuck;
import com.hbm.items.special.ItemDuckOutfit.DuckOutfit;
import com.hbm.lib.RefStrings;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelChicken;
import net.minecraft.client.renderer.entity.RenderChicken;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;

public class RenderDuck extends RenderChicken {

	public static final ResourceLocation ducc = new ResourceLocation(RefStrings.MODID, "textures/entity/duck.png");

	/** The player model is 32 pixels tall, 8 of which are the head, and scaled down by a bit */
	private static final double PLAYER_PIXEL = 0.9375D / 16D;
	private static final double NECK_HEIGHT = 24D * PLAYER_PIXEL;
	private static final double HEAD_HEIGHT = 8D * PLAYER_PIXEL - 0.025D;
	private static final double SNEAK_OFFSET = 0.125D + PLAYER_PIXEL;

	public RenderDuck(ModelBase p_i1252_1_, float p_i1252_2_) {
		super(p_i1252_1_, p_i1252_2_);
	}

	@Override
	protected int shouldRenderPass(EntityLivingBase entity, int pass, float interp) {
		if(pass != 0) return -1;
		ModelBase outfit = DuckOutfitRenderer.getModel((EntityDuck) entity);
		if(outfit == null) return -1;
		this.setRenderPassModel(outfit);
		this.bindTexture(DuckOutfitRenderer.getTexture((EntityDuck) entity));
		return 1;
	}

	/** Sits down when carried on someone's head, instead of standing on it */
	@Override
	public void doRender(Entity entity, double x, double y, double z, float yaw, float interp) {
		if(!(entity.ridingEntity instanceof EntityPlayer)) {
			// told to stay, so it sits down
			boolean sitting = ((EntityDuck) entity).getPetState() == EntityDuck.PET_STAY;
			double legs = this.getLegLength() * (((EntityDuck) entity).isChild() ? 0.5D : 1D);
			this.setLegsVisible(!sitting);
			super.doRender(entity, x, sitting ? y - legs : y, z, yaw, interp);
			this.setLegsVisible(true);
			return;
		}

		EntityPlayer player = (EntityPlayer) entity.ridingEntity;
		Minecraft mc = Minecraft.getMinecraft();
		// there's no head to be seen in first person, and the underside of a duck would just block the view
		if(player == mc.renderViewEntity && mc.gameSettings.thirdPersonView == 0) return;

		// attached to the top of the head, which turns around the neck
		float headYaw = player.prevRotationYawHead + MathHelper.wrapAngleTo180_float(player.rotationYawHead - player.prevRotationYawHead) * interp;
		float headPitch = player.prevRotationPitch + (player.rotationPitch - player.prevRotationPitch) * interp;
		double neck = y - EntityDuck.HEAD_OFFSET + NECK_HEIGHT - (player.isSneaking() ? SNEAK_OFFSET : 0D);

		this.setLegsVisible(false);
		GL11.glPushMatrix();
		GL11.glTranslated(x, neck, z);
		GL11.glRotatef(-headYaw, 0F, 1F, 0F);
		GL11.glRotatef(headPitch, 1F, 0F, 0F);
		GL11.glTranslated(0D, HEAD_HEIGHT - this.getLegLength(), 0D);
		GL11.glRotatef(headYaw, 0F, 1F, 0F);
		super.doRender(entity, 0D, 0D, 0D, yaw, interp);
		GL11.glPopMatrix();
		this.setLegsVisible(true);
	}

	protected void setLegsVisible(boolean visible) {
		if(!(this.mainModel instanceof ModelChicken)) return;
		((ModelChicken) this.mainModel).rightLeg.showModel = visible;
		((ModelChicken) this.mainModel).leftLeg.showModel = visible;
	}

	protected double getLegLength() {
		return 5D / 16D;
	}

	protected ResourceLocation getEntityTexture(Entity entity) {
		return this.getEntityTexture((EntityDuck) entity);
	}

	protected ResourceLocation getEntityTexture(EntityDuck entity) {
		if(entity.getOutfit() == DuckOutfit.HAZMAT) return DuckOutfitRenderer.getTexture(entity);
		return ducc;
	}
}
