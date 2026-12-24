package com.hbm.mixin.late.ae2;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.OCQuality;

import appeng.api.AEApi;
import appeng.api.storage.data.IAEItemStack;
import appeng.util.Platform;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/**
 * Electronics rework: AE2 crafting patterns (molecular assembler) follow the same chip quality rule as the crafting
 * table. AE2 asks the recipe itself for the result, which skips the CraftingManager mixin, so the pattern's output gets
 * the quality of its worst ingredient here, a pattern with a damaged chip in a tier 3 part is invalid, and an assembler
 * refuses a substitution that would change the quality of what the pattern promised.
 */
@Pseudo
@Mixin(targets = "appeng.helpers.PatternHelper", remap = false)
public abstract class MixinAE2PatternHelper {

	@Shadow @Final private InventoryCrafting crafting;
	@Shadow @Final private InventoryCrafting testFrame;
	@Shadow @Final @Mutable private ItemStack correctOutput;
	@Shadow @Final private IAEItemStack[] outputs;
	@Shadow @Final private IAEItemStack[] condensedOutputs;
	@Shadow @Final private boolean isCrafting;

	@Inject(method = "<init>(Lnet/minecraft/item/ItemStack;Lnet/minecraft/world/World;)V", at = @At("RETURN"), require = 0)
	private void ntnh$qualityOutput(ItemStack is, World w, CallbackInfo ci) {
		if(!isCrafting || correctOutput == null) return;
		ItemStack adjusted = OCQuality.adjustCraftingResult(correctOutput, crafting);
		if(adjusted == correctOutput) return;
		if(adjusted == null) throw new IllegalStateException("No pattern here!"); // AE2 treats this as an invalid pattern
		this.correctOutput = adjusted;
		ntnh$replace(outputs, adjusted);
		ntnh$replace(condensedOutputs, adjusted);
	}

	@Unique
	private static void ntnh$replace(IAEItemStack[] stacks, ItemStack adjusted) {
		if(stacks == null || stacks.length == 0 || stacks[0] == null) return;
		IAEItemStack replacement = AEApi.instance().storage().createItemStack(adjusted);
		if(replacement == null) return;
		replacement.setStackSize(stacks[0].getStackSize());
		stacks[0] = replacement;
	}

	/**
	 * AE2 tests every slot on its own against the pattern's other ingredients: with one imprecise chip left a perfect one
	 * changes nothing, so it would take perfect chips for all of them
	 */
	@Inject(method = "isValidItemForSlot(ILnet/minecraft/item/ItemStack;Lnet/minecraft/world/World;)Z", at = @At("HEAD"), cancellable = true, require = 0)
	private void ntnh$sameQuality(int slot, ItemStack stack, World w, CallbackInfoReturnable<Boolean> cir) {
		if(isCrafting && stack != null && !OCQuality.sameQuality(crafting.getStackInSlot(slot), stack)) cir.setReturnValue(false);
	}

	/** The slot test compares with correctOutput, so its result needs the same adjustment */
	@Redirect(method = "isValidItemForSlot(ILnet/minecraft/item/ItemStack;Lnet/minecraft/world/World;)Z", at = @At(value = "INVOKE", target = "Lappeng/util/Platform;isItemStackIdentical(Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;)Z"), require = 0)
	private boolean ntnh$compareAdjusted(ItemStack correct, ItemStack test) {
		return Platform.isItemStackIdentical(correct, OCQuality.adjustCraftingResult(test, testFrame));
	}

	@Inject(method = "getOutput(Lnet/minecraft/inventory/InventoryCrafting;Lnet/minecraft/world/World;)Lnet/minecraft/item/ItemStack;", at = @At("RETURN"), cancellable = true, require = 0)
	private void ntnh$checkSubstitution(InventoryCrafting inv, World w, CallbackInfoReturnable<ItemStack> cir) {
		ItemStack promised = cir.getReturnValue();
		if(promised == null) return;
		// what the items really in the assembler make: no quality change through substitution, no damaged parts where they do not fit
		ItemStack real = OCQuality.adjustCraftingResult(promised, inv);
		if(real == null || !ItemStack.areItemStackTagsEqual(real, promised)) cir.setReturnValue(null);
	}
}
