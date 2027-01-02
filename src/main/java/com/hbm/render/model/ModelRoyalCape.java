package com.hbm.render.model;

import com.hbm.entity.mob.EntityDuck;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MathHelper;

import org.lwjgl.opengl.GL11;

/** A padded yoke that goes all the way around the neck, with a pleated cape flowing out from underneath. The pleats are separate strips, each one a bit behind its neighbor. */
public class ModelRoyalCape extends ModelBase {

	private static final int SEGMENTS = 4;

	private final boolean goose;
	private final ModelRenderer yoke;
	private final ModelRenderer padRight;
	private final ModelRenderer padLeft;
	private final ModelRenderer[][] pleats;
	private float partialTicks;

	public ModelRoyalCape(boolean goose) {
		this.goose = goose;
		this.textureWidth = 64;
		this.textureHeight = 64;

		yoke = new ModelRenderer(this);
		padRight = new ModelRenderer(this);
		padLeft = new ModelRenderer(this);

		if(goose) {
			box(yoke, 0, 0, -6F, 9F, -7.2F, 12, 2, 14, 0.1F);
			box(yoke, 0, 28, -3F, 7.4F, -7.6F, 6, 2, 5, 0.1F);
			pads(5.5F, 10F, 0F);
			pad(0F, 0, 16, 4, 2, 10, 0F);
			pad(3.7F, 28, 16, 3, 2, 7, -0.2F);
			pad(6F, 48, 16, 2, 1, 5, 0F);
			pleats = new ModelRenderer[7][SEGMENTS];
			for(int i = 0; i < pleats.length; i++) pleat(i, 52, 0, 10.6F, 6.3F, 3);
		} else {
			box(yoke, 0, 0, -4F, 12F, -4.6F, 8, 2, 9, -0.2F);
			// has to stay below the bill in the front
			box(yoke, 0, 22, -2.5F, 13.1F, -6.5F, 5, 1, 4, 0F);
			box(yoke, 24, 22, -2.5F, 11.3F, -3.2F, 5, 1, 2, -0.1F);
			pads(3.6F, 13F, 0.2F);
			pad(0F, 0, 12, 3, 2, 7, -0.2F);
			pad(2.5F, 24, 12, 2, 2, 5, -0.4F);
			pad(4F, 42, 12, 1, 1, 3, 0F);
			pleats = new ModelRenderer[5][SEGMENTS];
			for(int i = 0; i < pleats.length; i++) pleat(i, 40, 0, 13.2F, 4.4F, 3);
		}
	}

	private void pads(float x, float y, float z) {
		padRight.setRotationPoint(-x, y, z);
		padLeft.setRotationPoint(x, y, z);
	}

	/** One segment of the shoulder pads, x is the distance from the yoke */
	private void pad(float x, int u, int v, int width, int height, int depth, float inflate) {
		box(padRight, u, v, -x - width, -height / 2F, -depth / 2F, width, height, depth, inflate);
		box(padLeft, u, v, x, -height / 2F, -depth / 2F, width, height, depth, inflate);
	}

	private void pleat(int index, int u, int v, float y, float z, int height) {
		boolean edge = index == 0 || index == pleats.length - 1;

		for(int i = 0; i < SEGMENTS; i++) {
			ModelRenderer part = new ModelRenderer(this);
			boolean last = i == SEGMENTS - 1;
			// shorter on the outside, for round corners
			box(part, u, v + (last ? 8 : index % 2 * 4), -1F, 0F, -0.5F, 2, last && edge ? height - 1 : height, 1, 0F);
			part.setRotationPoint(i == 0 ? index * 2F - pleats.length + 1F : 0F, i == 0 ? y : height - 0.4F, i == 0 ? z : 0F);
			if(i > 0) pleats[index][i - 1].addChild(part);
			pleats[index][i] = part;
		}
	}

	private void box(ModelRenderer part, int u, int v, float x, float y, float z, int width, int height, int depth, float inflate) {
		part.setTextureOffset(u, v).addBox(x, y, z, width, height, depth, inflate);
	}

	/** Keeps the cape from stuttering */
	@Override
	public void setLivingAnimations(EntityLivingBase entity, float limbSwing, float limbSwingAmount, float interp) {
		this.partialTicks = interp;
	}

	@Override
	public void render(Entity entity, float limbSwing, float limbSwingAmount, float wing, float yaw, float pitch, float scale) {
		boolean sitting = ((EntityDuck) entity).getPetState() == EntityDuck.PET_STAY && entity.ridingEntity == null;
		float speed = Math.min(limbSwingAmount, 1F);
		float time = (entity.ticksExisted + partialTicks) * 0.22F;

		// there's always wind when wearing something like this, and it's at its best when just standing there
		float still = 1F - speed;
		float gust = 0.5F + 0.5F * MathHelper.sin(time * 0.25F);
		float lift = (sitting ? 1F : 0.7F + speed * 0.15F) + gust * 0.35F * still;
		float curl = 0.06F + (gust * 0.08F + 0.02F) * still + speed * 0.1F;
		float sway = (0.12F + gust * 0.16F + MathHelper.sin(time * 0.5F) * 0.06F) * still;

		for(int i = 0; i < pleats.length; i++) {
			for(int j = 0; j < SEGMENTS; j++) {
				// a wave that travels down the cape and across the pleats, never stops
				float wave = MathHelper.sin(time - j * 1.1F + i * 0.2F) * (0.1F + j * 0.055F) * (0.6F + still * (0.4F + gust * 0.3F));
				pleats[i][j].rotateAngleX = (j == 0 ? lift : curl) + wave;
			}
			pleats[i][0].rotateAngleZ = -sway;
		}

		// makes room for the wings
		padRight.rotateAngleZ = wing * 0.3F;
		padLeft.rotateAngleZ = -padRight.rotateAngleZ;

		GL11.glPushMatrix();
		if(this.isChild && !goose) {
			GL11.glScalef(0.5F, 0.5F, 0.5F);
			GL11.glTranslatef(0F, 24F * scale, 0F);
		}
		yoke.render(scale);
		padRight.render(scale);
		padLeft.render(scale);
		for(ModelRenderer[] pleat : pleats) pleat[0].render(scale);
		GL11.glPopMatrix();
	}
}
