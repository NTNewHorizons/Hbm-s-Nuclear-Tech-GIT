package com.hbm.handler.mebridge;

import com.hbm.tileentity.machine.TileEntityMEBridge;

import appeng.api.AEApi;
import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.PlayerSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;
import net.minecraft.item.ItemStack;

/** The AE2 view of a bridge. All decisions are made by {@link BridgeStorage}, this only converts stacks. */
public class BridgeMEInventory implements IMEInventoryHandler<IAEItemStack> {

	private final TileEntityMEBridge bridge;

	public BridgeMEInventory(TileEntityMEBridge bridge) {
		this.bridge = bridge;
	}

	private static String actor(BaseActionSource src) {
		if(src instanceof PlayerSource && ((PlayerSource) src).player != null) return ((PlayerSource) src).player.getCommandSenderName();
		if(src != null && src.isMachine()) return "machine";
		return "network";
	}

	private static String player(BaseActionSource src) {
		if(src instanceof PlayerSource && ((PlayerSource) src).player != null) return ((PlayerSource) src).player.getCommandSenderName();
		return null;
	}

	@Override
	public IAEItemStack injectItems(IAEItemStack input, Actionable mode, BaseActionSource src) {
		if(input == null || bridge.getWorldObj() == null) return input;
		ItemStack stack = input.getItemStack();
		long voidedBefore = bridge.getStorage().voided;
		long accepted = bridge.getStorage().insert(bridge.getWorldObj(), stack, input.getStackSize(), mode == Actionable.SIMULATE, actor(src));
		if(mode == Actionable.MODULATE) {
			long voided = bridge.getStorage().voided - voidedBefore;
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
		BridgeStorage.TypeEntry type = bridge.getStorage().getType(MatterPatterns.typeId(requested));
		ItemStack proto = type != null ? type.proto.copy() : null;
		long got = bridge.getStorage().extract(bridge.getWorldObj(), requested, request.getStackSize(), mode == Actionable.SIMULATE, actor(src), player(src));
		if(got <= 0 || proto == null) return null;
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

	@Override public StorageChannel getChannel() { return StorageChannel.ITEMS; }
	@Override public AccessRestriction getAccess() { return AccessRestriction.READ_WRITE; }
	@Override public boolean isPrioritized(IAEItemStack input) { return input != null && bridge.getStorage().getType(MatterPatterns.typeId(input.getItemStack())) != null; }
	@Override public boolean canAccept(IAEItemStack input) { return input != null && bridge.getWorldObj() != null && bridge.getStorage().canAcceptNew(input.getItemStack()); }
	@Override public int getPriority() { return bridge.priority; }
	@Override public int getSlot() { return 0; }
	@Override public boolean validForPass(int pass) { return true; }
}
