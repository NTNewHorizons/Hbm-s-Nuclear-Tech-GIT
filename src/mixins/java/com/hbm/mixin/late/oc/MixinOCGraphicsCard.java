package com.hbm.mixin.late.oc;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.hbm.handler.oc.IComputeAware;

import li.cil.oc.api.machine.Arguments;
import li.cil.oc.api.machine.Callback;
import li.cil.oc.api.machine.Context;

/**
 * Graphics cards become compute devices: batch hashing for archivers (deduplication). Throughput scales with the tier
 * and the chip quality of the card. The data card hashes one string per call, the graphics card hashes whole batches.
 */
@Pseudo
@Mixin(targets = "li.cil.oc.server.component.GraphicsCard", remap = false)
public abstract class MixinOCGraphicsCard implements IComputeAware {

	@Unique private double ntnh$quality = 1D;

	@Shadow public abstract int tier();

	@Override public void ntnh$setQuality(double factor) { this.ntnh$quality = factor; }
	@Override public double ntnh$getQuality() { return this.ntnh$quality; }

	@Unique
	private double ntnh$throughput() {
		return (tier() + 1) * ntnh$quality;
	}

	/** Drawing limits: the call budget cost of set/fill/copy scales down with the card's chip quality */
	@ModifyVariable(method = "li$cil$oc$server$component$GraphicsCard$$resolveInvokeCosts(ILli/cil/oc/api/machine/Context;DID)Z", at = @At("HEAD"), ordinal = 0, argsOnly = true, require = 0)
	private double ntnh$drawCost(double budgetCost) {
		return ntnh$quality > 0D ? budgetCost / ntnh$quality : budgetCost;
	}

	@Callback(direct = true, doc = "function():number -- compute throughput of this card (tier and chip quality)")
	public Object[] computeBudget(Context context, Arguments args) {
		return new Object[] {ntnh$throughput()};
	}

	@Unique
	private static List<byte[]> ntnh$readBatch(Arguments args, int index) throws Exception {
		List<byte[]> inputs = new ArrayList<>();
		if(args.isTable(index)) {
			Map table = args.checkTable(index);
			for(int i = 1; table.containsKey(i) || table.containsKey((double) i); i++) {
				Object o = table.containsKey(i) ? table.get(i) : table.get((double) i);
				if(o instanceof byte[]) inputs.add((byte[]) o);
				else if(o instanceof String) inputs.add(((String) o).getBytes("ISO-8859-1"));
				else inputs.add(new byte[0]);
			}
		} else {
			inputs.add(args.checkByteArray(index));
		}
		return inputs;
	}

	@Unique
	private void ntnh$charge(Context context, List<byte[]> inputs) {
		long bytes = 0;
		for(byte[] b : inputs) bytes += b.length;
		context.consumeCallBudget((0.02D + 0.01D * Math.ceil(bytes / 4096D)) / ntnh$throughput());
	}

	@Callback(direct = true, doc = "function(blocks:table):table -- for every block, the index of the first identical block (itself if it is the first)")
	public Object[] findDuplicates(Context context, Arguments args) throws Exception {
		List<byte[]> inputs = ntnh$readBatch(args, 0);
		ntnh$charge(context, inputs);
		Map<String, Integer> first = new java.util.HashMap<>();
		MessageDigest md = MessageDigest.getInstance("SHA-256");
		Object[] out = new Object[inputs.size()];
		for(int i = 0; i < out.length; i++) {
			md.reset();
			String key = java.util.Base64.getEncoder().encodeToString(md.digest(inputs.get(i)));
			Integer seen = first.get(key);
			if(seen == null) { first.put(key, i + 1); out[i] = i + 1; } else out[i] = seen;
		}
		return new Object[] {out};
	}

	@Callback(direct = true, doc = "function(a:string or table, b:string or table):boolean or table -- byte-wise equality, pairwise for batches")
	public Object[] compare(Context context, Arguments args) throws Exception {
		List<byte[]> a = ntnh$readBatch(args, 0);
		List<byte[]> b = ntnh$readBatch(args, 1);
		ntnh$charge(context, a);
		if(!args.isTable(0)) return new Object[] {java.util.Arrays.equals(a.get(0), b.get(0))};
		Object[] out = new Object[a.size()];
		for(int i = 0; i < out.length; i++) out[i] = i < b.size() && java.util.Arrays.equals(a.get(i), b.get(i));
		return new Object[] {out};
	}

	@Callback(direct = true, doc = "function(data:string or table of strings):string or table -- SHA-256 of one string or of a whole batch")
	public Object[] hash(Context context, Arguments args) throws Exception {
		boolean batch = args.isTable(0);
		List<byte[]> inputs = ntnh$readBatch(args, 0);
		ntnh$charge(context, inputs);
		MessageDigest md = MessageDigest.getInstance("SHA-256");
		if(!batch) return new Object[] {md.digest(inputs.get(0))};
		Object[] out = new Object[inputs.size()];
		for(int i = 0; i < out.length; i++) {
			md.reset();
			out[i] = md.digest(inputs.get(i));
		}
		return new Object[] {out};
	}

}
