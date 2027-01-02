package com.hbm.render.entity.mob;

import com.hbm.entity.mob.EntityDuck;
import com.hbm.items.special.ItemDuckOutfit.DuckOutfit;
import com.hbm.lib.RefStrings;
import com.hbm.render.model.ModelDuckOutfit;
import com.hbm.render.model.ModelRoyalCape;

import net.minecraft.client.model.ModelBase;
import net.minecraft.util.ResourceLocation;

/** Models and textures for whatever ducks, geese and their larger relatives are wearing */
public class DuckOutfitRenderer {

	private static final ModelDuckOutfit[][] models = new ModelDuckOutfit[2][DuckOutfit.values().length];
	private static final ModelRoyalCape capeDuck = new ModelRoyalCape(false);
	private static final ModelRoyalCape capeGoose = new ModelRoyalCape(true);
	private static final ResourceLocation[][] textures = new ResourceLocation[2][DuckOutfit.values().length];

	/** Null if there is nothing to put on top of the bird. The hazmat suit covers everything and replaces the texture instead. */
	public static ModelBase getModel(EntityDuck duck) {
		DuckOutfit outfit = duck.getOutfit();
		if(outfit == DuckOutfit.NONE || outfit == DuckOutfit.HAZMAT) return null;

		if(outfit == DuckOutfit.ROYAL_CAPE) {
			ModelRoyalCape cape = duck.isGoose() ? capeGoose : capeDuck;
			cape.isChild = duck.isChild();
			return cape;
		}

		int type = duck.isGoose() ? 1 : 0;
		if(models[type][outfit.ordinal()] == null) models[type][outfit.ordinal()] = new ModelDuckOutfit(outfit, duck.isGoose());
		models[type][outfit.ordinal()].isChild = duck.isChild();
		return models[type][outfit.ordinal()];
	}

	public static ResourceLocation getTexture(EntityDuck duck) {
		int type = duck.isGoose() ? 1 : 0;
		int outfit = duck.getOutfit().ordinal();
		if(textures[type][outfit] == null) textures[type][outfit] = new ResourceLocation(RefStrings.MODID, duck.getOutfit().getTexture(duck.isGoose()));
		return textures[type][outfit];
	}
}
