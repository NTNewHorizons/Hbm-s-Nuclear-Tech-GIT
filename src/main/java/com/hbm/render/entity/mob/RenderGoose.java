package com.hbm.render.entity.mob;

import com.hbm.entity.mob.EntityDuck;
import com.hbm.items.special.ItemDuckOutfit.DuckOutfit;
import com.hbm.lib.RefStrings;
import com.hbm.render.model.ModelGoose;

import net.minecraft.client.model.ModelBase;
import net.minecraft.util.ResourceLocation;

public class RenderGoose extends RenderDuck {

	public static final ResourceLocation goose = new ResourceLocation(RefStrings.MODID, "textures/entity/goose.png");

	public RenderGoose(ModelBase model, float shadow) {
		super(model, shadow);
	}

	@Override
	protected void setLegsVisible(boolean visible) {
		if(this.mainModel instanceof ModelGoose) ((ModelGoose) this.mainModel).setLegsVisible(visible);
	}

	@Override
	protected double getLegLength() {
		return 6.5D / 16D;
	}

	@Override
	protected ResourceLocation getEntityTexture(EntityDuck entity) {
		return entity.getOutfit() == DuckOutfit.HAZMAT ? DuckOutfitRenderer.getTexture(entity) : goose;
	}
}
