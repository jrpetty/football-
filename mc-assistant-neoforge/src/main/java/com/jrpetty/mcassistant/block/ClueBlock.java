package com.jrpetty.mcassistant.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * [detective] A trace a crime left on the ground: muddy boot prints, a spot of blood, a scrap of torn cloth, a dropped
 * note, a few hairs, the splinters of a forced lock, a tool cast aside. Laid by Breadcrumbs, never made or carried: it is
 * a mark on the world, not a thing (no item; it drops nothing). The scene's own marks (scuffed ground, spilt things,
 * broken glass) dress it and say something dry when looked at, but point at nobody. Right-click it to look closer and bag it as evidence;
 * boot prints give a cast of the print and stay till the rain or the case's end takes them.
 */
public class ClueBlock extends Block {

    public enum Trace implements StringRepresentable {
        FOOTPRINT("footprint"), BLOOD("blood"), CLOTH("cloth"), NOTE("note"), HAIR("hair"), SPLINTERS("splinters"), TOOL("tool"), BUNDLE("bundle"),
        /** [crimescene] The scene's own marks, no clue in them: the ground scuffed in a struggle, things knocked over and spilt, broken glass. */
        SCUFF("scuff"), SPILL("spill"), SHARDS("shards");

        private final String name;

        Trace(String name) { this.name = name; }

        @Override
        public String getSerializedName() { return name; }
    }

    public static final EnumProperty<Trace> TRACE = EnumProperty.create("trace", Trace.class);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 1, 15);

    public ClueBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(TRACE, Trace.FOOTPRINT).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TRACE, FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return firm(level, pos.below());
    }

    /**
     * [crimescene] Ground a trace, a marker or the tape can lie on: a sturdy top, or near enough one (a dirt path, farmland:
     * the town's lanes are where most of it happens).
     */
    public static boolean firm(LevelReader level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.isFaceSturdy(level, pos, Direction.UP)) return true;
        VoxelShape shape = s.getCollisionShape(level, pos);
        if (shape.isEmpty()) return false;
        net.minecraft.world.phys.AABB b = shape.bounds();
        return b.maxY >= 0.875 && b.minX <= 0.01 && b.maxX >= 0.99 && b.minZ <= 0.01 && b.maxZ >= 0.99 && s.getFluidState().isEmpty();
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return dir == Direction.DOWN && !canSurvive(state, level, pos) ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
            : super.updateShape(state, dir, other, level, pos, otherPos);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp && level instanceof ServerLevel sl) {
            com.jrpetty.mcassistant.Guard.run("a clue looked at", () -> com.jrpetty.mcassistant.entity.Breadcrumbs.examine(sl, sp, pos, state));
        }
        return InteractionResult.CONSUME;
    }
}
