package com.hbm.render.model;

import com.hbm.entity.mob.EntityDuck;
import com.hbm.items.special.ItemDuckOutfit.DuckOutfit;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.util.MathHelper;

/** Laid out like the chicken, just longer in every direction that matters */
public class ModelGoose extends ModelBase {

	private final ModelRenderer body;
	private final ModelRenderer neck;
	private final ModelRenderer head;
	private final ModelRenderer bill;
	private final ModelRenderer tail;
	private final ModelRenderer wingRight;
	private final ModelRenderer wingLeft;
	private final ModelRenderer legRight;
	private final ModelRenderer legLeft;

	public ModelGoose() {
		this.textureWidth = 64;
		this.textureHeight = 32;

		body = part(0, 13, -4F, -6F, -3F, 8, 12, 7, 0F, 14.5F, 0F);
		neck = part(18, 0, -1.5F, -8F, -1.5F, 3, 9, 3, 0F, 13F, -4.5F);
		head = part(0, 0, -2F, -4F, -3F, 4, 4, 5, 0F, 6.5F, -5.4F);
		bill = part(30, 0, -1.5F, -2F, -6F, 3, 2, 3, 0F, 6.5F, -5.4F);
		tail = part(30, 5, -2F, -1F, 0F, 4, 2, 4, 0F, 12.3F, 5F);
		wingRight = part(30, 13, -1F, 0F, -4F, 1, 5, 9, -4F, 11.5F, 0.5F);
		wingLeft = part(30, 13, 0F, 0F, -4F, 1, 5, 9, 4F, 11.5F, 0.5F);
		legRight = leg(-2F);
		legLeft = leg(2F);

		body.rotateAngleX = (float) Math.PI / 2F;
		neck.rotateAngleX = 0.12F;
		tail.rotateAngleX = 0.45F;
	}

	private ModelRenderer part(int u, int v, float x, float y, float z, int width, int height, int depth, float pointX, float pointY, float pointZ) {
		ModelRenderer part = new ModelRenderer(this, u, v);
		part.addBox(x, y, z, width, height, depth);
		part.setRotationPoint(pointX, pointY, pointZ);
		return part;
	}

	private ModelRenderer leg(float x) {
		ModelRenderer leg = part(46, 0, -0.5F, 0F, -0.5F, 1, 6, 1, x, 17F, 1F);
		leg.setTextureOffset(50, 0).addBox(-1.5F, 6F, -2.5F, 3, 1, 3);
		return leg;
	}

	public void setLegsVisible(boolean visible) {
		legRight.showModel = visible;
		legLeft.showModel = visible;
	}

	@Override
	public void render(Entity entity, float limbSwing, float limbSwingAmount, float wing, float yaw, float pitch, float scale) {
		this.setRotationAngles(limbSwing, limbSwingAmount, wing, yaw, pitch, scale, entity);
		body.render(scale);
		neck.render(scale);
		head.render(scale);
		bill.render(scale);
		tail.showModel = !(entity instanceof EntityDuck) || ((EntityDuck) entity).getOutfit() != DuckOutfit.ROYAL_CAPE;
		// stays under the cape
		if(!(entity instanceof EntityDuck) || ((EntityDuck) entity).getOutfit() != DuckOutfit.CAPE) tail.render(scale);
		wingRight.render(scale);
		wingLeft.render(scale);
		legRight.render(scale);
		legLeft.render(scale);
	}

	@Override
	public void setRotationAngles(float limbSwing, float limbSwingAmount, float wing, float yaw, float pitch, float scale, Entity entity) {
		head.rotateAngleX = bill.rotateAngleX = pitch / (180F / (float) Math.PI);
		head.rotateAngleY = bill.rotateAngleY = yaw / (180F / (float) Math.PI);
		legRight.rotateAngleX = MathHelper.cos(limbSwing * 0.6662F) * 1.4F * limbSwingAmount;
		legLeft.rotateAngleX = MathHelper.cos(limbSwing * 0.6662F + (float) Math.PI) * 1.4F * limbSwingAmount;
		wingRight.rotateAngleZ = wing;
		wingLeft.rotateAngleZ = -wing;
	}
}
