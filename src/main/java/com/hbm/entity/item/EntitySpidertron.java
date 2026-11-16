package com.hbm.entity.item;

import java.util.concurrent.atomic.AtomicReference;

import com.hbm.packet.PacketDispatcher;
import com.hbm.packet.toclient.EntityBufPacket;
import com.hbm.tileentity.IBufPacketReceiver;
import com.hbm.util.BufferUtil;
import com.hbm.util.Vec3NT;

import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

public class EntitySpidertron extends Entity implements IBufPacketReceiver, IEntityAdditionalSpawnData {

	private static final double ACCELERATION = 0.1D;
	private static final double JUMP = 1.0D;
	private static final int    MIN_JUMP_SUPPORT_LEGS = 4;
	private static final double GRAVITY = 0.08D;
	private static final double MAX_SPEED = 0.75D;
	private static final double LEG_REST_HEIGHT = 3.0D;
	private static final double KNEE_HEIGHT = 3.0D;
	private static final double KNEE_REST_FRACTION = 0.35D;
	private static final double FOOT_REST_OFFSET_MULTIPLIER = 4.0D;
	private static final double STEP_THRESHOLD = 2.0D;
	private static final double STEP_SIZE = 1.5D;
	private static final double FOOT_VERTICAL_THRESHOLD = 2.0D;
	private static final double FOOT_RETURN_SPEED = 0.25D;
	private static final double RAYCAST_MARGIN = 5.0D;

	public final Leg[] legs = new Leg[] {
			new Leg(new Vec3NT( 0.75D, 0.0D,  1.0D)),
			new Leg(new Vec3NT( 1.3D , 0.0D,  0.4D)),
			new Leg(new Vec3NT( 1.3D , 0.0D, -0.4D)),
			new Leg(new Vec3NT( 0.75D, 0.0D, -1.0D)),
			new Leg(new Vec3NT(-0.75D, 0.0D,  1.0D)),
			new Leg(new Vec3NT(-1.3D , 0.0D,  0.4D)),
			new Leg(new Vec3NT(-1.3D , 0.0D, -0.4D)),
			new Leg(new Vec3NT(-0.75D, 0.0D, -1.0D)),
	};

	// Update packets publish a complete snapshot; the client tick applies it.
	private final AtomicReference<PoseSnapshot> pendingPose = new AtomicReference<>();
	private boolean jumpHeld;
	private boolean airborne;
	private int supportingLegCount;

	public EntitySpidertron(World world) {
		super(world);
		this.preventEntitySpawning = true;
		this.setSize(1, 1);
		this.stepHeight = 1;
	}

	@Override
	protected void entityInit() {
	}

	@Override
	protected boolean canTriggerWalking() {
		return false;
	}

	@Override
	public AxisAlignedBB getBoundingBox() {
		return this.boundingBox;
	}

	@Override
	public AxisAlignedBB getCollisionBox(Entity entity) {
		return entity == this.riddenByEntity ? null : entity.boundingBox;
	}

	@Override
	public boolean canBeCollidedWith() {
		return !this.isDead;
	}

	@Override
	public double getMountedYOffset() {
		return 0.0D;
	}

	@Override
	public boolean interactFirst(EntityPlayer player) {
		if (!this.worldObj.isRemote && (this.riddenByEntity == null || this.riddenByEntity == player)) {
			player.mountEntity(this);
		}
		return true;
	}

	@Override
	public void updateRiderPosition() {
		if (this.riddenByEntity != null) {
			this.riddenByEntity.setPosition(this.posX,
					this.posY + this.getMountedYOffset() + this.riddenByEntity.getYOffset(), this.posZ);
		}
	}

	@Override
	public void onUpdate() {
		super.onUpdate();

		if (this.worldObj.isRemote) {
			for (Leg leg : this.legs) {
				leg.savePreviousPose();
			}
			applyPendingPose();
			return;
		}

		updateMovement();
		solveLegs();
		sendPose();
	}

	private void updateMovement() {
		boolean jumpPressed = false;
		double jumpX = 0.0D;
		double jumpZ = 0.0D;
		if (this.riddenByEntity instanceof EntityLivingBase) {
			EntityLivingBase rider = (EntityLivingBase) this.riddenByEntity;
			this.rotationYaw = rider.rotationYaw;
			double heading = Math.toRadians(this.rotationYaw);
			double forward = rider.moveForward;
			double strafe = rider.moveStrafing;
			double inputLength = Math.sqrt(forward * forward + strafe * strafe);
			if (inputLength > 1.0D) {
				forward /= inputLength;
				strafe /= inputLength;
			}
			double acceleration = ACCELERATION * this.supportingLegCount / this.legs.length;
			this.motionX += (strafe * Math.cos(heading) - forward * Math.sin(heading)) * acceleration;
			this.motionZ += (forward * Math.cos(heading) + strafe * Math.sin(heading)) * acceleration;
			jumpPressed = rider.isJumping && !this.jumpHeld;
			this.jumpHeld = rider.isJumping;
			if (inputLength > 0.0D) {
				// Normalize again so partial movement input still gives a 45 degree impulse.
				double directionLength = Math.sqrt(forward * forward + strafe * strafe);
				jumpX = (strafe * Math.cos(heading) - forward * Math.sin(heading)) / directionLength;
				jumpZ = (forward * Math.cos(heading) + strafe * Math.sin(heading)) / directionLength;
			}
		} else {
			this.jumpHeld = false;
		}

		double speed = Math.sqrt(this.motionX * this.motionX + this.motionZ * this.motionZ);
		if (!this.airborne && speed > MAX_SPEED) {
			this.motionX *= MAX_SPEED / speed;
			this.motionZ *= MAX_SPEED / speed;
		}

		this.motionY = this.airborne ? this.motionY - GRAVITY : 0.0D;
		if (jumpPressed && !this.airborne && this.supportingLegCount >= MIN_JUMP_SUPPORT_LEGS) {
			double impulse = jumpX != 0.0D || jumpZ != 0.0D ? JUMP / Math.sqrt(2.0D) : JUMP;
			this.motionX += jumpX * impulse;
			this.motionY += impulse;
			this.motionZ += jumpZ * impulse;
			this.airborne = true;
		}
		this.fallDistance = 0.0F;
		this.moveEntity(this.motionX, this.motionY, this.motionZ);
		this.motionY *= 0.98D;
		this.motionX *= 0.98D;
		this.motionZ *= 0.98D;
		this.setRotation(this.rotationYaw, 0.0F);
	}

	private void solveLegs() {
		Vec3NT position = new Vec3NT(this.posX, this.posY, this.posZ);
		double supportedHeight = 0.0D;
		int supportingLegs = 0;
		for (Leg leg : this.legs) {
			leg.solve(this.worldObj, position, this.rotationYaw);
			if (leg.grounded) {
				supportedHeight += leg.foot.yCoord - leg.footRestOffset.yCoord;
				supportingLegs++;
			}
		}
		this.supportingLegCount = supportingLegs;
		if (this.onGround) {
			this.airborne = false;
			this.motionY = 0.0D;
		}
		if (supportingLegs > 0 && (!this.airborne
				|| (this.motionY <= 0.0D && this.posY <= supportedHeight / supportingLegs))) {
			// Follow the planted feet, stopping at floors and ceilings along the way.
			this.moveEntity(0.0D, supportedHeight / supportingLegs - this.posY, 0.0D);
			position.yCoord = this.posY;
			this.airborne = false;
			this.motionY = 0.0D;
		} else if (supportingLegs == 0) {
			this.airborne = true;
		}
		for (Leg leg : this.legs) {
			leg.updateBodyPose(position, this.rotationYaw);
		}
	}

	@Override
	public boolean attackEntityFrom(DamageSource source, float amount) {
		if (this.isEntityInvulnerable() || amount <= 0.0F)
			return false;
		if (!this.worldObj.isRemote) {
			if (this.riddenByEntity != null)
				this.riddenByEntity.mountEntity(null);
			this.setDead();
		}
		return true;
	}

	@Override
	public void setPositionAndRotation2(double x, double y, double z, float yaw, float pitch, int ticks) {}

	@Override
	public void serialize(ByteBuf buf) {
		capturePose().writeToBuf(buf);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		this.pendingPose.set(PoseSnapshot.readFromBuf(buf, this.legs.length));
	}

	private PoseSnapshot capturePose() {
		LegSnapshot[] poseLegs = new LegSnapshot[this.legs.length];
		for (int i = 0; i < this.legs.length; i++) {
			Leg leg = this.legs[i];
			poseLegs[i] = new LegSnapshot(new Vec3NT(leg.hip), new Vec3NT(leg.knee), new Vec3NT(leg.foot));
		}
		return new PoseSnapshot(new Vec3NT(this.posX, this.posY, this.posZ), this.rotationYaw, this.rotationPitch, poseLegs);
	}

	private void applyPendingPose() {
		PoseSnapshot pose = this.pendingPose.getAndSet(null);
		if (pose != null) applyPose(pose);
	}

	private void applyPose(PoseSnapshot pose) {
		this.setPosition(pose.position.xCoord, pose.position.yCoord, pose.position.zCoord);
		this.setRotation((float) pose.yaw, (float) pose.pitch);
		this.prevRotationYaw = this.rotationYaw
				- MathHelper.wrapAngleTo180_float(this.rotationYaw - this.prevRotationYaw);
		for (int i = 0; i < this.legs.length; i++) {
			this.legs[i].hip = pose.legs[i].hip;
			this.legs[i].knee = pose.legs[i].knee;
			this.legs[i].foot = pose.legs[i].foot;
		}
	}

	@Override
	public void writeSpawnData(ByteBuf buf) {
		serialize(buf);
	}

	@Override
	public void readSpawnData(ByteBuf buf) {
		applyPose(PoseSnapshot.readFromBuf(buf, this.legs.length));
		for (Leg leg : this.legs) {
			leg.savePreviousPose();
		}
		this.lastTickPosX = this.prevPosX = this.posX;
		this.lastTickPosY = this.prevPosY = this.posY;
		this.lastTickPosZ = this.prevPosZ = this.posZ;
		this.prevRotationYaw = this.rotationYaw;
		this.prevRotationPitch = this.rotationPitch;
	}

	private void sendPose() {
		for (EntityPlayer player : ((WorldServer) this.worldObj).getEntityTracker().getTrackingPlayers(this)) {
			PacketDispatcher.wrapper.sendTo(new EntityBufPacket(this.getEntityId(), this), (EntityPlayerMP) player);
		}
	}

	@Override
	protected void writeEntityToNBT(NBTTagCompound nbt) {
	}

	@Override
	protected void readEntityFromNBT(NBTTagCompound nbt) {
	}

	public static class Leg {
		public final Vec3NT hipOffset;
		public final Vec3NT kneeRestOffset;
		public final Vec3NT footRestOffset;
		public Vec3NT hip;
		public Vec3NT knee;
		public Vec3NT foot;
		public Vec3NT prevHip;
		public Vec3NT prevKnee;
		public Vec3NT prevFoot;
		private boolean initialized;
		private boolean grounded;

		public Leg(Vec3NT hipOffset) {
			this.hipOffset = hipOffset;
			this.hip = new Vec3NT(this.hipOffset);

			this.footRestOffset = new Vec3NT(this.hipOffset).multiply(FOOT_REST_OFFSET_MULTIPLIER);
			this.footRestOffset.yCoord = -LEG_REST_HEIGHT;
			this.foot = new Vec3NT(this.footRestOffset);

			this.kneeRestOffset = new Vec3NT(this.footRestOffset).multiply(KNEE_REST_FRACTION);
			this.kneeRestOffset.yCoord = KNEE_HEIGHT;
			this.knee = new Vec3NT(this.kneeRestOffset);
			savePreviousPose();
		}

		private void savePreviousPose() {
			this.prevHip = new Vec3NT(this.hip);
			this.prevKnee = new Vec3NT(this.knee);
			this.prevFoot = new Vec3NT(this.foot);
		}

		/**
		 * Solve the IK for the leg
		 */
		public void solve(World world,Vec3NT position, double yaw) {
			this.updateBodyPose(position, yaw);

			Vec3NT footTarget = new Vec3NT(position).add(new Vec3NT(this.footRestOffset).rotateAroundYDeg(-yaw));
			
			Vec3NT footHorizontal = new Vec3NT(footTarget.xCoord, 0, footTarget.zCoord);
			Vec3NT footTargetHorizontal = new Vec3NT(this.foot.xCoord, 0, this.foot.zCoord);
			double footDistance = footHorizontal.distanceTo(footTargetHorizontal);

			if (!this.initialized) {
				this.foot = new Vec3NT(footTarget);
				this.initialized = true;
			}
			Vec3NT plantedFoot = new Vec3NT(this.foot);
			if (footDistance > STEP_THRESHOLD) {
				Vec3NT footDir = new Vec3NT(new Vec3NT(footHorizontal).subtract(footTargetHorizontal)).normalizeSelf();
				plantedFoot = new Vec3NT(footTarget).add(footDir.multiply(-STEP_SIZE));
			}

			// Ground the feet
			Vec3NT rayStart = new Vec3NT(plantedFoot.xCoord, footTarget.yCoord + RAYCAST_MARGIN, plantedFoot.zCoord);
			Vec3NT rayEnd = new Vec3NT(plantedFoot.xCoord, footTarget.yCoord - RAYCAST_MARGIN, plantedFoot.zCoord);
			//                               raycast       start     end     stopOnLiquid  ignoreBlockWithoutBoundingBox  returnLastUncollidableBlock
			MovingObjectPosition hit = world.func_147447_a(rayStart, rayEnd, false       , true                         , false);
			this.grounded = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
					&& Math.abs(hit.hitVec.yCoord - footTarget.yCoord) <= FOOT_VERTICAL_THRESHOLD;
			if (this.grounded) {
				this.foot = plantedFoot;
				this.foot.yCoord = hit.hitVec.yCoord;
			} else {
				// Retract toward the moving rest pose without letting unreachable ground support the body.
				this.foot.add((footTarget.xCoord - this.foot.xCoord) * FOOT_RETURN_SPEED,
						(footTarget.yCoord - this.foot.yCoord) * FOOT_RETURN_SPEED,
						(footTarget.zCoord - this.foot.zCoord) * FOOT_RETURN_SPEED);
			}

			/* Vec3NT footTarget = new Vec3NT(position).add(this.footRestOffset);

			// Solve for knee position
			Vec3NT hipToFoot = new Vec3NT(footTarget).add(new Vec3NT(this.hip).multiply(-1D));
			double hipToFootLength = hipToFoot.distanceTo(0, 0, 0);
			double kneeHeight = KNEE_HEIGHT;
			if (hipToFootLength < 1.0E-4D) {
				this.knee = new Vec3NT(this.hip);
				this.knee.yCoord += kneeHeight;
				this.foot = new Vec3NT(this.hip);
				return;
			}
			Vec3NT hipToFootDir = new Vec3NT(hipToFoot).multiply(1D / hipToFootLength);
			Vec3NT kneeOffset = new Vec3NT(-hipToFootDir.zCoord, 0, hipToFootDir.xCoord).normalizeSelf().multiply(kneeHeight);
			this.knee = new Vec3NT(this.hip).add(new Vec3NT(hipToFoot).multiply(0.5D)).add(kneeOffset);
			this.foot = footTarget; */
		}

		public void updateBodyPose(Vec3NT position, double yaw) {
			this.hip = new Vec3NT(position).add(new Vec3NT(this.hipOffset).rotateAroundYDeg(-yaw));
			this.knee = new Vec3NT(position).add(new Vec3NT(this.kneeRestOffset).rotateAroundYDeg(-yaw));		
		}
	}

	private static class LegSnapshot {
		final Vec3NT hip;
		final Vec3NT knee;
		final Vec3NT foot;

		LegSnapshot(Vec3NT hip, Vec3NT knee, Vec3NT foot) {
			this.hip = hip;
			this.knee = knee;
			this.foot = foot;
		}

		void writeToBuf(ByteBuf buf) {
			BufferUtil.writeVec3(buf, this.hip);
			BufferUtil.writeVec3(buf, this.knee);
			BufferUtil.writeVec3(buf, this.foot);
		}

		static LegSnapshot readFromBuf(ByteBuf buf) {
			return new LegSnapshot(new Vec3NT(BufferUtil.readVec3(buf)),
					new Vec3NT(BufferUtil.readVec3(buf)), new Vec3NT(BufferUtil.readVec3(buf)));
		}
	}

	private static class PoseSnapshot {
		final Vec3 position;
		final double yaw;
		final double pitch;
		final LegSnapshot[] legs;

		PoseSnapshot(Vec3 position, double yaw, double pitch, LegSnapshot[] legs) {
			this.position = position;
			this.yaw = yaw;
			this.pitch = pitch;
			this.legs = legs;
		}

		void writeToBuf(ByteBuf buf) {
			BufferUtil.writeVec3(buf, this.position);
			buf.writeDouble(this.yaw);
			buf.writeDouble(this.pitch);
			for (LegSnapshot leg : this.legs) {
				leg.writeToBuf(buf);
			}
		}

		static PoseSnapshot readFromBuf(ByteBuf buf, int legCount) {
			Vec3 position = BufferUtil.readVec3(buf);
			double yaw = buf.readDouble();
			double pitch = buf.readDouble();
			LegSnapshot[] legs = new LegSnapshot[legCount];
			for (int i = 0; i < legs.length; i++) {
				legs[i] = LegSnapshot.readFromBuf(buf);
			}
			return new PoseSnapshot(position, yaw, pitch, legs);
		}
	}
}
