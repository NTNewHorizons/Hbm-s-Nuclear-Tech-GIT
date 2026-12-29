package com.hbm.tileentity.network;

/**
 * Implemented by all Redstone-over-Radio torch tile entities that can hold per-face AE2 facades.
 */
public interface IRadioTorchFacadeHost {

	RadioTorchFacadeStorage getFacades();
}
