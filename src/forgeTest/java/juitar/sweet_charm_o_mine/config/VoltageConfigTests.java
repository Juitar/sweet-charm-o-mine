package juitar.sweet_charm_o_mine.config;

import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class VoltageConfigTests {
    @GameTest(template = "range")
    public static void legacyPulseInterval(GameTestHelper test) {
        for (int delay : new int[]{20, 60, 11}) {
            String section = "[portable_high_voltage]\r\n\tarcInterval = " + delay + " # old\r\n";
            String other = "[other]\r\narcInterval = 20\r\n";
            String migrated = CombatConfig.migrateArcInterval(section + other);
            String expected = section.replace("arcInterval = " + delay, "arcPulseInterval = " + (delay == 11 ? 11 : 8));
            test.assertTrue(migrated.equals(expected + other), "Unexpected voltage config migration");
            test.assertTrue(CombatConfig.migrateArcInterval(migrated).equals(migrated), "Migration ran twice");
        }
        test.succeed();
    }
}
