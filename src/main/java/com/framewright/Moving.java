package com.framewright;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A block with parts that move all the time. Those are drawn by themselves, on the client only; the server never knows how far they are. */
public interface Moving extends Shaped {
    /** What the place of these blocks says: in the hand, the parts that stand still, one of the moving parts, or the middle of them. */
    int HELD = 0;
    int STILL = 1;
    int PART = 2;
    int MIDDLE = 3;
    int WHICH = 3;
    /** More bits for what is around. */
    int ABOVE = 4;
    int BELOW = 8;
    int BACK = 16;

    /** How often the moving part is there, evenly spread around the middle. */
    int copies(BlockState state);

    /** How far the moving parts reach out of the block. */
    double reach(BlockState state);

    /** Degrees per tick around the front, or 0. */
    default double speed(Level level, BlockPos pos, BlockState state) {
        return 0;
    }

    /** Where a point of a piece of cloth is at this time, in blocks. */
    default Vec3 wave(BlockState state, Vec3 point, double time) {
        return point;
    }

    /** How light a fold of cloth is there. */
    default float shade(BlockState state, Vec3 point, double time) {
        return 1;
    }

    @Override
    default boolean hasCloth() {
        return true;
    }

    @Override
    boolean clothWears();

    /** How far around it is, in degrees, for parts that follow something else than their own speed. */
    default double turn(Entity entity, BlockState state, float partial, boolean middle) {
        return Double.NaN;
    }

    /** The height it turns around, in pixels. */
    default double pivot(BlockState state) {
        return 8;
    }

    /** Where the picture of a flag goes: its middle in pixels with the front to the north, and its size. On a sheet along x, or along z. */
    record Spot(double x, double y, double z, double size, boolean alongX) {
    }

    default Spot spot(BlockState state) {
        return null;
    }

    class Entity extends CoverEntity {
        private static final int OFTEN = 20;
        private static final int DAY = 24000;
        private double angle;
        private double speed;
        private double wish;
        private double last = -1;
        private long looked = Long.MIN_VALUE;

        public Entity(BlockPos pos, BlockState state) {
            this(Framewright.MOVING_ENTITY.get(), pos, state);
        }

        protected Entity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) {
            super(type, pos, state);
        }

        public double time(float partial) {
            return level.getGameTime() % DAY + partial;
        }

        /** Starts and stops slowly. */
        public double angle(Moving block, float partial) {
            long tick = level.getGameTime();
            if (looked == Long.MIN_VALUE || tick >= looked + OFTEN || tick < looked) {
                looked = tick;
                wish = block.speed(level, worldPosition, getBlockState());
            }
            double now = time(partial);
            if (last < 0) {
                speed = wish;
                angle = now * wish;
            } else {
                double passed = Math.max(0, Math.min(OFTEN, now - last));
                speed += (wish - speed) * (1 - Math.exp(-passed * 0.05));
                angle = (angle + speed * passed) % 360;
            }
            last = now;
            return angle;
        }

        private long rang = Long.MIN_VALUE;

        /** Ticks since a bell was struck. */
        public double sinceRung(float partial) {
            return rang == Long.MIN_VALUE ? Double.MAX_VALUE : level.getGameTime() - rang + partial;
        }

        @Override
        public boolean triggerEvent(int id, int param) {
            if (id == 1) {
                rang = level.getGameTime();
                return true;
            }
            return super.triggerEvent(id, param);
        }

        /** What was clicked shows at once. */
        @SuppressWarnings("deprecation")
        @Override
        public void setBlockState(BlockState state) {
            super.setBlockState(state);
            looked = Long.MIN_VALUE;
        }

        @Override
        public AABB getRenderBoundingBox() {
            return getBlockState().getBlock() instanceof Moving block ? new AABB(worldPosition).inflate(block.reach(getBlockState())) : super.getRenderBoundingBox();
        }
    }
}
