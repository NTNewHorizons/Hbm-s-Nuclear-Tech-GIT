package com.hbm.handler.tinkers;

import com.hbm.lib.RefStrings;
import com.hbm.render.icon.RGBMutatorInterpolatedComponentRemap;
import com.hbm.render.icon.TextureAtlasSpriteMutatable;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraftforge.client.event.TextureStitchEvent;

/** Generates the still and flowing textures of every molten NTM metal from one grayscale template */
@SideOnly(Side.CLIENT)
public class TinkersClient {

	@SubscribeEvent
	public void onTextureStitch(TextureStitchEvent.Pre event) {
		if(event.map.getTextureType() != 0) return;

		for(NTMMoltenFluid fluid : TinkersBridge.ownFluids) {
			int color = fluid.mat.moltenColor;
			int light = mix(color, 0xFFFFFF, 0.35F);
			int dark = mix(color, 0x000000, 0.55F);

			TextureAtlasSpriteMutatable still = sprite("tic_molten_still-" + fluid.getName(), light, dark);
			TextureAtlasSpriteMutatable flow = sprite("tic_molten_flow-" + fluid.getName(), light, dark);
			event.map.setTextureEntry(still.getIconName(), still);
			event.map.setTextureEntry(flow.getIconName(), flow);
			fluid.setIcons(still, flow);
		}
	}

	private static TextureAtlasSpriteMutatable sprite(String name, int light, int dark) {
		return new TextureAtlasSpriteMutatable(RefStrings.MODID + ":" + name, new RGBMutatorInterpolatedComponentRemap(0xFFFFFF, 0x505050, light, dark)).setBlockAtlas();
	}

	private static int mix(int color, int target, float amount) {
		int r = (int) (((color >> 16) & 0xFF) * (1 - amount) + ((target >> 16) & 0xFF) * amount);
		int g = (int) (((color >> 8) & 0xFF) * (1 - amount) + ((target >> 8) & 0xFF) * amount);
		int b = (int) ((color & 0xFF) * (1 - amount) + (target & 0xFF) * amount);
		return (r << 16) | (g << 8) | b;
	}
}
