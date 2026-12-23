package com.hbm.mixin.late.oc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.OCQuality;

import net.minecraft.item.ItemStack;

/** The disassembler gives back parts of the same quality, so it cannot turn damaged chips into good ones. */
@Pseudo
@Mixin(targets = "li.cil.oc.util.ItemUtils$", remap = false)
public abstract class MixinOCItemUtils {

	@Inject(method = "getIngredients(Lnet/minecraft/item/ItemStack;)[Lnet/minecraft/item/ItemStack;", at = @At("RETURN"), require = 0)
	private void ntnh$disassembledQuality(ItemStack stack, CallbackInfoReturnable<ItemStack[]> cir) {
		OCQuality.adjustDisassembled(stack, cir.getReturnValue());
	}
}
