package com.hbm.render.model;

import com.hbm.items.special.ItemDuckOutfit.DuckOutfit;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.entity.Entity;

/** Things that ducks and geese can wear, rendered on top of the bird itself. Follows the poses of the chicken model and {@link ModelGoose}. */
public class ModelDuckOutfit extends ModelBase {

	private final boolean goose;
	private final ModelRenderer head;
	private final ModelRenderer body;
	private final ModelRenderer neck;
	private final ModelRenderer tail;
	private final ModelRenderer wingRight;
	private final ModelRenderer wingLeft;
	private final ModelRenderer torso;
	private final ModelRenderer cape;

	public ModelDuckOutfit(DuckOutfit outfit, boolean goose) {
		this.goose = goose;
		// parts remember the size of the texture from when they were made, so this has to come first
		this.textureWidth = 64;
		this.textureHeight = 64;

		head = new ModelRenderer(this);
		body = new ModelRenderer(this);
		neck = new ModelRenderer(this);
		tail = new ModelRenderer(this);
		wingRight = new ModelRenderer(this);
		wingLeft = new ModelRenderer(this);
		torso = new ModelRenderer(this);
		cape = new ModelRenderer(this);

		if(goose) {
			head.setRotationPoint(0F, 6.5F, -5.4F);
			body.setRotationPoint(0F, 14.5F, 0F);
			neck.setRotationPoint(0F, 13F, -4.5F);
			tail.setRotationPoint(0F, 12.3F, 5F);
			wingRight.setRotationPoint(-4F, 11.5F, 0.5F);
			wingLeft.setRotationPoint(4F, 11.5F, 0.5F);
			cape.setRotationPoint(0F, 9.8F, 6F);
			neck.rotateAngleX = 0.12F;
			tail.rotateAngleX = 0.45F;
			this.initGoose(outfit);
		} else {
			head.setRotationPoint(0F, 15F, -4F);
			body.setRotationPoint(0F, 16F, 0F);
			wingRight.setRotationPoint(-4F, 13F, 0F);
			wingLeft.setRotationPoint(4F, 13F, 0F);
			cape.setRotationPoint(0F, 12.2F, 4F);
			this.initDuck(outfit);
		}

		body.rotateAngleX = (float) Math.PI / 2F;
	}

	private void initDuck(DuckOutfit outfit) {
		switch(outfit) {
			case STEEL:
			case DESH:
			case SCHRABIDIUM:
				box(head, 0, 14, -2F, -6F, -2F, 4, 6, 3, 0.35F);
				box(head, 14, 14, -0.5F, -7.6F, -1.6F, 1, 2, 3, -0.15F);
				box(body, 0, 0, -3F, -4F, -3F, 6, 8, 6, 0.35F);
				box(wingRight, 24, 0, 0F, 0F, -3F, 1, 4, 6, 0.45F);
				box(wingLeft, 38, 0, -1F, 0F, -3F, 1, 4, 6, 0.45F);
				break;
			case CROWN:
				box(head, 0, 0, -2F, -7.6F, -2F, 4, 2, 3, 0.2F);
				box(head, 0, 16, -2F, -6.6F, -2F, 4, 1, 3, 0.22F); // the rim, so it can be seen from above
				break;
			case CAPE:
				box(torso, 0, 0, -4.5F, 11.8F, -2.6F, 9, 1, 7, -0.2F);
				box(cape, 32, 0, -4.5F, 0F, -0.2F, 9, 7, 1, -0.2F);
				break;
			case TOP_HAT:
				box(head, 14, 0, -3F, -6.75F, -3F, 6, 1, 5, -0.25F);
				box(head, 0, 0, -2F, -10.4F, -2F, 4, 4, 3, -0.1F);
				box(torso, 36, 0, -2.3F, 15.2F, -5.2F, 2, 2, 1, -0.15F);
				box(torso, 42, 0, 0.3F, 15.2F, -5.2F, 2, 2, 1, -0.15F);
				box(torso, 48, 0, -0.5F, 15.7F, -5.4F, 1, 1, 1, 0F);
				break;
			default:
				break;
		}
	}

	private void initGoose(DuckOutfit outfit) {
		switch(outfit) {
			case STEEL:
			case DESH:
			case SCHRABIDIUM:
				box(head, 32, 19, -2F, -4F, -3F, 4, 4, 5, 0.35F);
				box(head, 50, 19, -0.5F, -5.6F, -1.8F, 1, 2, 4, -0.15F);
				box(neck, 20, 19, -1.5F, -8F, -1.5F, 3, 9, 3, 0.25F);
				box(body, 0, 0, -4F, -6F, -3F, 8, 12, 7, 0.35F);
				box(tail, 0, 33, -2F, -1F, 0F, 4, 2, 4, 0.25F);
				box(wingRight, 30, 0, -1F, 0F, -4F, 1, 5, 9, 0.3F);
				box(wingLeft, 0, 19, 0F, 0F, -4F, 1, 5, 9, 0.3F);
				break;
			case CROWN:
				box(head, 0, 0, -2F, -5.65F, -2.4F, 4, 2, 4, 0.12F);
				box(head, 0, 16, -2F, -4.65F, -2.4F, 4, 1, 4, 0.14F);
				break;
			case CAPE:
				box(torso, 0, 0, -5.5F, 9.4F, -3.6F, 11, 1, 10, -0.2F);
				box(cape, 0, 11, -5.5F, 0F, -0.2F, 11, 7, 1, -0.2F);
				break;
			case TOP_HAT:
				box(head, 14, 0, -3F, -4.75F, -3.2F, 6, 1, 5, -0.2F);
				box(head, 0, 0, -2F, -8.4F, -2.2F, 4, 4, 3, -0.1F);
				box(torso, 36, 0, -2.3F, 8.6F, -7.2F, 2, 2, 1, -0.15F);
				box(torso, 42, 0, 0.3F, 8.6F, -7.2F, 2, 2, 1, -0.15F);
				box(torso, 48, 0, -0.5F, 9.1F, -7.4F, 1, 1, 1, 0F);
				break;
			default:
				break;
		}
	}

	private void box(ModelRenderer part, int u, int v, float x, float y, float z, int width, int height, int depth, float inflate) {
		part.setTextureOffset(u, v).addBox(x, y, z, width, height, depth, inflate);
	}

	@Override
	public void render(Entity entity, float limbSwing, float limbSwingAmount, float wing, float yaw, float pitch, float scale) {
		head.rotateAngleX = pitch / (180F / (float) Math.PI);
		head.rotateAngleY = yaw / (180F / (float) Math.PI);
		wingRight.rotateAngleZ = wing;
		wingLeft.rotateAngleZ = -wing;
		cape.rotateAngleX = 0.12F + Math.min(limbSwingAmount, 1F) * 0.7F;

		// ducklings are all head
		if(this.isChild && !goose) {
			GL11.glPushMatrix();
			GL11.glTranslatef(0F, 5F * scale, 2F * scale);
			head.render(scale);
			GL11.glPopMatrix();
			GL11.glPushMatrix();
			GL11.glScalef(0.5F, 0.5F, 0.5F);
			GL11.glTranslatef(0F, 24F * scale, 0F);
			this.renderBody(scale);
			GL11.glPopMatrix();
		} else {
			head.render(scale);
			this.renderBody(scale);
		}
	}

	private void renderBody(float scale) {
		body.render(scale);
		neck.render(scale);
		tail.render(scale);
		wingRight.render(scale);
		wingLeft.render(scale);
		torso.render(scale);
		cape.render(scale);
	}
}
