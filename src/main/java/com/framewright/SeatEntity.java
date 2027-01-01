package com.framewright;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The invisible thing a player rides while sitting on a chair. Never saved, and gone as soon as nobody sits on it. */
public class SeatEntity extends Entity {
    public SeatEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** Returns false when the chair is taken. */
    static boolean sit(Level level, BlockPos pos, Direction facing, Entity who) {
        for (SeatEntity seat : level.getEntitiesOfClass(SeatEntity.class, new AABB(pos))) {
            if (seat.isVehicle()) {
                return false;
            }
            seat.discard();
        }
        SeatEntity seat = new SeatEntity(Framewright.SEAT.get(), level);
        seat.moveTo(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, facing.toYRot(), 0);
        level.addFreshEntity(seat);
        if (!who.startRiding(seat)) {
            seat.discard();
            return false;
        }
        who.setYRot(facing.toYRot());
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && (!isVehicle() || !(level().getBlockState(blockPosition()).getBlock() instanceof Furniture.Chair))) {
            ejectPassengers();
            discard();
        }
    }

    @Override
    public double getPassengersRidingOffset() {
        return 0;
    }

    /** In front of the chair when there is room, else on top of it. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity who) {
        Vec3 front = position().add(Vec3.directionFromRotation(0, getYRot())).add(0, -0.3, 0);
        AABB room = who.getLocalBoundsForPose(who.getPose()).move(front);
        return level().noCollision(who, room) ? front : position().add(0, 0.4, 0);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
