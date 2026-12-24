package com.hbm.handler.mebridge;

import com.hbm.config.ElectronicsConfig;
import com.hbm.tileentity.machine.TileEntityMEBridge;

import appeng.api.AEApi;
import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;
import cpw.mods.fml.common.Optional;
import net.minecraft.item.ItemStack;

/** The AE2 view of a bridge. All decisions are made by {@link BridgeStorage}, this only converts stacks. */
@Optional.Interface(iface = "appeng.api.storage.IMEInventoryHandler", modid = "appliedenergistics2")
public class BridgeMEInventory implements IMEInventoryHandler<IAEItemStack> {

	private final TileEntityMEBridge bridge;

	public BridgeMEInventory(TileEntityMEBridge bridge) {
		this.bridge = bridge;
	}

	private static String label(ItemStack stack) {
		try { return stack.getDisplayName(); } catch(Throwable t) { return MatterBlocks.typeId(stack); }
	}

	@Override
	public IAEItemStack injectItems(IAEItemStack input, Actionable mode, BaseActionSource src) {
		if(input == null || bridge.getWorldObj() == null || !ElectronicsConfig.meDataBridge) return input;
		ItemStack stack = input.getItemStack();
		BridgeStorage storage = bridge.getStorage();
		long voidedBefore = storage.voided;
		boolean simulate = mode == Actionable.SIMULATE;
		long accepted = storage.insert(stack, input.getStackSize(), simulate, simulate ? "" : label(stack));
		if(!simulate) {
			long voided = storage.voided - voidedBefore;
			if(voided > 0) bridge.queueCorrection(stack, -voided); // the network counted voided items as stored
			if(accepted > 0) bridge.markDirty();
		}
		long left = input.getStackSize() - accepted;
		if(left <= 0) return null;
		IAEItemStack leftover = input.copy();
		leftover.setStackSize(left);
		return leftover;
	}

	@Override
	public IAEItemStack extractItems(IAEItemStack request, Actionable mode, BaseActionSource src) {
		if(request == null || bridge.getWorldObj() == null) return null;
		ItemStack requested = request.getItemStack();
		String id = MatterBlocks.typeId(requested);
		BridgeStorage.TypeEntry type = bridge.getStorage().getType(id);
		if(type == null) return null;
		ItemStack proto = type.proto;
		long got = bridge.getStorage().extract(id, requested, request.getStackSize(), mode == Actionable.SIMULATE);
		if(got <= 0) return null;
		if(mode == Actionable.MODULATE) bridge.markDirty();
		IAEItemStack out = AEApi.instance().storage().createItemStack(proto); // exactly what was stored
		if(out == null) return null;
		out.setStackSize(got);
		return out;
	}

	@Override
	public IItemList<IAEItemStack> getAvailableItems(IItemList<IAEItemStack> out) {
		for(BridgeStorage.TypeEntry t : bridge.getStorage().snapshotTypes()) {
			if(t.count <= 0) continue;
			IAEItemStack stack = AEApi.instance().storage().createItemStack(t.proto);
			if(stack == null) continue;
			stack.setStackSize(t.count);
			out.add(stack);
		}
		return out;
	}

	/** AE2 asks for single types often (level emitters, storage monitors), its default builds the whole list each time */
	@Override
	public IAEItemStack getAvailableItem(IAEItemStack request, int iteration) {
		ItemStack stack = request.getItemStack();
		BridgeStorage.TypeEntry type = bridge.getStorage().getType(MatterBlocks.typeId(stack));
		if(type == null || type.count <= 0 || !BridgeStorage.sameType(type.proto, stack)) return null;
		IAEItemStack out = request.copy();
		out.setStackSize(type.count);
		return out;
	}

	@Override public StorageChannel getChannel() { return StorageChannel.ITEMS; }
	@Override public AccessRestriction getAccess() { return AccessRestriction.READ_WRITE; }
	@Override public boolean isPrioritized(IAEItemStack input) { return input != null && bridge.getStorage().getType(MatterBlocks.typeId(input.getItemStack())) != null; }
	@Override public boolean canAccept(IAEItemStack input) { return ElectronicsConfig.meDataBridge && input != null && bridge.getWorldObj() != null && bridge.getStorage().canAccept(input.getItemStack()); }
	@Override public int getPriority() { return bridge.getBridgePriority(); }
	@Override public int getSlot() { return 0; }
	@Override public boolean validForPass(int pass) { return true; }
}
