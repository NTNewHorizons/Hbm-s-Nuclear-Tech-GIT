package api.ntm1of90.compat.fluid;

import com.hbm.main.MainRegistry;

import api.hbm.fluidmk2.IFluidUserMK2;
import api.ntm1of90.compat.fluid.registry.ForgeFluidAdapterRegistry;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fluids.IFluidHandler;
import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * A hook into Forge's capability system to provide IFluidHandler capabilities for NTM TileEntities.
 * This is a workaround for Forge 1.7.10 not having a proper capability system.
 */
public class ForgeFluidCapabilityHook {

    private static boolean initialized = false;

    /**
     * Initialize the hook
     */
    public static void initialize() {
        if (initialized) {
            return;
        }

        // Register the event handler
        MinecraftForge.EVENT_BUS.register(new ForgeFluidCapabilityHook());

        // Register the world unload handler
        cpw.mods.fml.common.FMLCommonHandler.instance().bus().register(new ForgeFluidCapabilityHook());

        initialized = true;
        MainRegistry.logger.info("ForgeFluidCapabilityHook initialized");
    }

    /**
     * Event handler for player interaction
     * This is used to intercept fluid-related interactions with NTM tile entities
     */
    @SubscribeEvent
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        TileEntity tileEntity = event.world.getTileEntity(event.x, event.y, event.z);
        if (tileEntity == null) {
            return;
        }

        if (tileEntity instanceof IFluidHandler) {
            if (!event.world.isRemote && wouldLoseOrDupeFluid(event, (IFluidHandler) tileEntity)) {
                // DENY instead of cancelling: a cancelled client click falls through to onItemRightClick
                event.useBlock = Result.DENY;
                event.useItem = Result.DENY;
            }
            return;
        }

        if (tileEntity instanceof IFluidUserMK2) {
            IFluidHandler fluidHandler = ForgeFluidAdapterRegistry.getFluidHandler(tileEntity);
            if (fluidHandler != null) {
                net.minecraft.item.ItemStack heldItem = event.entityPlayer.getHeldItem();
                if (heldItem != null && net.minecraftforge.fluids.FluidContainerRegistry.isContainer(heldItem)) {
                    // Handle fluid container interaction manually
                    boolean handled = handleFluidContainerInteraction(heldItem, fluidHandler, event.entityPlayer);
                    if (handled) {
                        event.useBlock = Result.ALLOW;
                        event.useItem = Result.DENY;
                    }
                }
            }
        }
    }

    /**
     * Foreign tanks (e.g. the AE2FC Certus Quartz Tank) move fluid between themselves and a held IFluidContainerItem
     * without checking what the item actually accepted or gave up. NTM containers are all-or-nothing (canisters,
     * tanks, barrels), refuse some fluids (pipettes) or never take fluid (infinite sources), so a partial transfer
     * either duplicates or voids fluid. Refuse the click when the item side can't match what the block side would move.
     */
    private static boolean wouldLoseOrDupeFluid(PlayerInteractEvent event, IFluidHandler handler) {
        net.minecraft.item.ItemStack held = event.entityPlayer == null ? null : event.entityPlayer.getHeldItem();
        if (held == null || !(held.getItem() instanceof net.minecraftforge.fluids.IFluidContainerItem)) return false;

        String itemClass = held.getItem().getClass().getName();
        if (!itemClass.startsWith("com.hbm.") && !itemClass.startsWith("api.ntm1of90.")) return false;

        // NTM's own blocks handle NTM items themselves
        Object blockName = net.minecraft.block.Block.blockRegistry.getNameForObject(event.world.getBlock(event.x, event.y, event.z));
        if (blockName != null && blockName.toString().startsWith("hbm:")) return false;

        net.minecraftforge.fluids.IFluidContainerItem container = (net.minecraftforge.fluids.IFluidContainerItem) held.getItem();
        net.minecraft.item.ItemStack single = held.copy();
        single.stackSize = 1;
        net.minecraftforge.common.util.ForgeDirection side = net.minecraftforge.common.util.ForgeDirection.UNKNOWN;

        try {
            net.minecraftforge.fluids.FluidStack content = container.getFluid(single);

            if (content != null && content.amount > 0) {
                // infinite sources are meant to give fluid away
                if (held.getItem() instanceof com.hbm.items.machine.ItemInfiniteFluid) return false;
                int accepted = handler.fill(side, content.copy(), false);
                if (accepted <= 0) return false;
                net.minecraftforge.fluids.FluidStack given = container.drain(single.copy(), accepted, false);
                return given == null || given.amount < accepted;
            }

            int capacity = container.getCapacity(single);
            if (capacity <= 0) return false;

            net.minecraftforge.fluids.FluidStack available = handler.drain(side, capacity, false);
            if (available == null || available.amount <= 0) return false;
            return container.fill(single.copy(), available.copy(), false) < available.amount;

        } catch (Exception ex) {
            return false;
        }
    }

    /**
     * Event handler for world unload
     * This is used to clear the adapter registry when a world is unloaded
     */
    @SubscribeEvent
    public void onWorldUnload(net.minecraftforge.event.world.WorldEvent.Unload event) {
        ForgeFluidAdapterRegistry.clearAdapters();
    }


    /**
     * Handle fluid container interaction with a fluid handler
     * This is a replacement for FluidUtil.interactWithFluidHandler which doesn't exist in Forge 1.7.10
     *
     * @param container The fluid container item stack
     * @param fluidHandler The fluid handler to interact with
     * @param player The player performing the interaction
     * @return True if the interaction was successful, false otherwise
     */
    private boolean handleFluidContainerInteraction(net.minecraft.item.ItemStack container, IFluidHandler fluidHandler, net.minecraft.entity.player.EntityPlayer player) {
        if (container == null || fluidHandler == null) {
            return false;
        }

        net.minecraftforge.fluids.FluidStack fluid = net.minecraftforge.fluids.FluidContainerRegistry.getFluidForFilledItem(container);
        if (fluid != null) {
            int filled = fluidHandler.fill(net.minecraftforge.common.util.ForgeDirection.UNKNOWN, fluid, false);
            // all-or-nothing, otherwise the remainder is voided
            if (filled >= fluid.amount) {
                fluidHandler.fill(net.minecraftforge.common.util.ForgeDirection.UNKNOWN, fluid, true);

                if (!player.capabilities.isCreativeMode) {
                    net.minecraft.item.ItemStack emptyContainer = net.minecraftforge.fluids.FluidContainerRegistry.drainFluidContainer(container);
                    if (emptyContainer != null) {
                        if (container.stackSize == 1) {
                            player.inventory.setInventorySlotContents(player.inventory.currentItem, emptyContainer);
                        } else {
                            container.stackSize--;
                            if (!player.inventory.addItemStackToInventory(emptyContainer)) {
                                player.dropPlayerItemWithRandomChoice(emptyContainer, false);
                            }
                        }
                    }
                } else {
                }

                return true;
            }
        } else {
            net.minecraftforge.fluids.FluidTankInfo[] tankInfo = fluidHandler.getTankInfo(net.minecraftforge.common.util.ForgeDirection.UNKNOWN);
            if (tankInfo != null && tankInfo.length > 0) {
                for (net.minecraftforge.fluids.FluidTankInfo info : tankInfo) {
                    if (info.fluid != null && info.fluid.amount > 0) {
                        // Try to fill the container with this fluid
                        net.minecraft.item.ItemStack filledContainer = net.minecraftforge.fluids.FluidContainerRegistry.fillFluidContainer(info.fluid, container);
                        if (filledContainer != null) {
                            net.minecraftforge.fluids.FluidStack fluidToExtract = net.minecraftforge.fluids.FluidContainerRegistry.getFluidForFilledItem(filledContainer);
                            if (fluidToExtract != null) {
                                // require the full amount, otherwise a few mB buy a full container
                                net.minecraftforge.fluids.FluidStack simulated = fluidHandler.drain(net.minecraftforge.common.util.ForgeDirection.UNKNOWN, fluidToExtract, false);
                                if (simulated == null || !simulated.isFluidEqual(fluidToExtract) || simulated.amount < fluidToExtract.amount) {
                                    continue;
                                }
                                net.minecraftforge.fluids.FluidStack drained = fluidHandler.drain(net.minecraftforge.common.util.ForgeDirection.UNKNOWN, fluidToExtract, true);
                                if (drained != null && drained.amount >= fluidToExtract.amount) {
                                    if (!player.capabilities.isCreativeMode) {
                                        if (container.stackSize == 1) {
                                            player.inventory.setInventorySlotContents(player.inventory.currentItem, filledContainer);
                                        } else {
                                            container.stackSize--;
                                            if (!player.inventory.addItemStackToInventory(filledContainer)) {
                                                player.dropPlayerItemWithRandomChoice(filledContainer, false);
                                            }
                                        }
                                    } else {
                                    }

                                    return true;
                                }
                            }
                        }
                    }
                }
            }
        }

        return false;
    }
}
