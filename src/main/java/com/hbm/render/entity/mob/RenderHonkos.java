package com.hbm.render.entity.mob;

import net.minecraft.client.model.ModelBase;
import net.minecraft.entity.passive.EntityChicken;
import net.minecraft.util.ResourceLocation;

/**
 * HONK
 */
public class RenderHonkos extends RenderQuacc {

	/**
	 * HONK
	 */
	public RenderHonkos(ModelBase model, float shadow) {
		super(model, shadow);
	}

	/**
	 * HONK
	 */
	@Override
	protected ResourceLocation getEntityTexture(EntityChicken HONK) {
		return RenderGoose.goose;
	}
}
