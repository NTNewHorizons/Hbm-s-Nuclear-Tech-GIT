package com.hbm.mixin.late.ae2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.QualityRecipe;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.world.World;

/**
 * Electronics rework: the crafting and pattern terminals ask the recipe itself for the result, which skips the
 * CraftingManager mixin. The recipes they get follow the chip quality rule, so the item made is the one shown.
 */
@Pseudo
@Mixin(targets = "appeng.util.Platform", remap = false)
public abstract class MixinAE2Platform {

	@Inject(method = "findMatchingRecipe(Lnet/minecraft/inventory/InventoryCrafting;Lnet/minecraft/world/World;)Lnet/minecraft/item/crafting/IRecipe;", at = @At("RETURN"), cancellable = true, require = 0)
	private static void ntnh$qualityRecipe(InventoryCrafting inv, World world, CallbackInfoReturnable<IRecipe> cir) {
		IRecipe recipe = cir.getReturnValue();
		IRecipe wrapped = QualityRecipe.wrap(recipe, inv);
		if(wrapped != recipe) cir.setReturnValue(wrapped);
	}
}
