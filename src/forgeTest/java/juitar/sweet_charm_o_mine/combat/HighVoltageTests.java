package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class HighVoltageTests {
    @GameTest(template = "range")
    public static void pulseRateAndResonance(GameTestHelper test) {
        for (int linked = 1; linked <= 16; linked++) {
            int expected = Math.max(4, 9 - linked);
            test.assertTrue(HighVoltage.pulseInterval(8, linked, 0) == expected, "Incorrect density scaling");
            test.assertTrue(HighVoltage.pulseInterval(8, linked, .2) == Math.round(expected * .8),
                    "Resonance should shorten the density-adjusted interval");
        }
        test.assertTrue(HighVoltage.pulseInterval(1, 16, .5) == 1, "Sub-tick pulse interval");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void nearestVisiblePairs(GameTestHelper test) {
        var level = test.getLevel();
        var owner = test.spawn(EntityType.COW, 2, 2, 2);
        for (int z = 2; z <= 8; z++) test.setBlock(new BlockPos(5, 3, z), Blocks.STONE);
        var bullets = new ArrayList<BulletEntity>();
        for (int i = 0; i < 44; i++) {
            var b = new BulletEntity(level, owner);
            // A dense block of coincident rounds on either side of a wall fills the first batch
            // with blocked edges. The remaining grid exercises ties and the two-link degree cap.
            double x = i < 24 ? (i % 2 == 0 ? 4.99 : 6.01) : 1.25 + (i % 4) * 1.2;
            double z = i < 24 ? 4 : 2.2 + (i - 24) / 4 * 1.2;
            b.setPos(test.absoluteVec(new Vec3(x, 3.4, z)));
            bullets.add(b);
        }
        var candidates = new ArrayList<HighVoltage.Edge>();
        for (var a : bullets) for (var b : bullets) {
            double d = a.position().distanceToSqr(b.position());
            if (a.getId() < b.getId() && d > .0001 && d <= 36) candidates.add(new HighVoltage.Edge(a, b, d));
        }
        candidates.sort(Comparator.comparingLong((HighVoltage.Edge e) -> Math.round(e.distSqr() * 1000))
                .thenComparingInt(e -> e.a().getId()).thenComparingInt(e -> e.b().getId()));
        var degree = new IdentityHashMap<BulletEntity, Integer>();
        var expected = new ArrayList<HighVoltage.Edge>();
        for (var e : candidates) {
            if (degree.getOrDefault(e.a(), 0) >= 2 || degree.getOrDefault(e.b(), 0) >= 2) continue;
            if (level.clip(new ClipContext(e.a().position(), e.b().position(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, e.a())).getType() != HitResult.Type.MISS) continue;
            expected.add(e);
            degree.merge(e.a(), 1, Integer::sum);
            degree.merge(e.b(), 1, Integer::sum);
            if (expected.size() == 24) break;
        }
        Collections.reverse(bullets);
        test.assertTrue(!expected.isEmpty() && expected.equals(HighVoltage.buildChains(level, bullets, 36, 24)),
                "Optimized chain output differs from exhaustive ordering");
        test.succeed();
    }
}
