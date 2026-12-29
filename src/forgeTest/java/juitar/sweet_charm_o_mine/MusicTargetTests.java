package juitar.sweet_charm_o_mine;

import juitar.sweet_charm_o_mine.combat.Looper;
import juitar.sweet_charm_o_mine.combat.Solo;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.mehvahdjukaar.dummmmmmy.common.TargetDummyEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import static juitar.sweet_charm_o_mine.CombatTests.shooter;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class MusicTargetTests {
    private static void aim(Player p, LivingEntity e) {
        Vec3 d = e.getBoundingBox().getCenter().subtract(p.getEyePosition());
        p.setYRot((float) -Math.toDegrees(Math.atan2(d.x, d.z)));
        p.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    @GameTest(template = "range", batch = "music_targets")
    public static void notesFollowAimAndProtectAllies(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), DUNLOP_PICK.get());
        var cow = test.spawn(EntityType.COW, 5, 2, 7);
        var enemy = test.spawn(EntityType.ZOMBIE, 7, 2, 5);
        var pet = test.spawn(EntityType.WOLF, 4, 2, 4);
        var ally = test.spawn(EntityType.SHEEP, 6, 2, 4);
        pet.tame(p);
        var board = p.getScoreboard();
        var team = board.addPlayerTeam("music-targets");
        board.addPlayerToTeam(p.getScoreboardName(), team);
        board.addPlayerToTeam(ally.getScoreboardName(), team);
        boolean original = CombatConfig.musicHitFriendly.get();
        try {
            float hp = cow.getHealth(), enemyHp = enemy.getHealth(), petHp = pet.getHealth(), allyHp = ally.getHealth();
            CombatConfig.musicHitFriendly.set(true);
            aim(p, cow);
            Solo.notes(p, 1, 1, true, false);
            test.assertTrue(cow.getHealth() < hp && enemy.getHealth() == enemyHp, "Crosshair lost the passive target");
            hp = cow.getHealth();
            CombatConfig.musicHitFriendly.set(false);
            Solo.notes(p, 1, 1, true, false);
            Solo.unleashPowerChord(p.serverLevel(), p, cow.position(), .1, 1, false);
            test.assertTrue(cow.getHealth() == hp && enemy.getHealth() < enemyHp, "Hostile-only option ignored");
            CombatConfig.musicHitFriendly.set(true);
            Solo.notes(p, 3, 1, false, false);
            Solo.chord(p.serverLevel(), p, cow.position(), .1, 4, true, false);
            test.assertTrue(cow.getHealth() < hp && pet.getHealth() == petHp && ally.getHealth() == allyHp,
                    "Sweep or field damaged an ally or overlooked a passive target");
        } finally {
            CombatConfig.musicHitFriendly.set(original);
            board.removePlayerTeam(team);
            cow.discard();
            enemy.discard();
            pet.discard();
            ally.discard();
        }
        test.succeed();
    }

    @GameTest(template = "range", batch = "music_dummy")
    public static void realTrainingDummyReceivesNotes(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), LOOPER_PEDAL.get());
        var dummy = new TargetDummyEntity(test.getLevel());
        dummy.setPos(test.absoluteVec(new Vec3(5.5, 2, 6.5)));
        test.getLevel().addFreshEntity(dummy);
        aim(p, dummy);
        Solo.notes(p, 1, 3, true, false);
        test.assertTrue(dummy.getLastEntry() != null && dummy.getLastEntry().source().is(Solo.RESONANCE),
                "The training dummy did not register the note");
        dummy.discard();
        test.succeed();
    }

    @GameTest(template = "range", batch = "music_echo", timeoutTicks = 150)
    public static void looperReplaysAgainstPassiveTarget(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), LOOPER_PEDAL.get());
        Looper.recordMusic(p, Looper.EffectType.NOTE, 4, 0);
        int duration = Looper.state(p).ticks();
        test.runAfterDelay(duration, () -> {
            var target = test.spawn(EntityType.COW, 5, 2, 6);
            aim(p, target);
            float hp = target.getHealth();
            Looper.update(p);
            test.assertTrue(target.getHealth() < hp && Looper.recordedCount(p) == 0,
                    "Actual Looper playback ignored a passive target or recorded its own echo");
            target.discard();
            test.succeed();
        });
    }
}
