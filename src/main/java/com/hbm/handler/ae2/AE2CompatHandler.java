package com.hbm.handler.ae2;

import appeng.api.AEApi;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Optional;
import net.minecraft.inventory.IInventory;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;

public class AE2CompatHandler {
    public static void init() {
        if (Loader.isModLoaded("appliedenergistics2")) {
            registerHandler();
        }
    }

    @Optional.Method(modid = "appliedenergistics2")
    private static void registerHandler() {
        AEApi.instance().registries().externalStorage().addExternalStorageInterface(new MSUExternalStorageHandler());
		AEApi.instance().registries().externalStorage().addExternalStorageInterface(new AFLExternalStorageHandler());
		MinecraftForge.EVENT_BUS.register(new AE2FacadeHelper.InteractionHandler());
    }

    public static IInventory getPartInventory(TileEntity tile, ForgeDirection side) {
        if (tile == null || !Loader.isModLoaded("appliedenergistics2")) return null;
        return _getPartInventory(tile, side);
    }

    @Optional.Method(modid = "appliedenergistics2")
    private static IInventory _getPartInventory(TileEntity tile, ForgeDirection side) {
        if (tile instanceof IPartHost) {
            IPart part = ((IPartHost) tile).getPart(side);
            if (part instanceof IInventory) {
                return (IInventory) part;
            }
        }
        return null;
    }
}
