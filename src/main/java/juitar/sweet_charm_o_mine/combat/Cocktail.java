package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.config.CombatConfig;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.item.GunItem;
import lykrast.gunswithoutroses.item.IBullet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;

public final class Cocktail {
    public static final String CONVERTED_TAG = "scomCocktailConverted";
    public static final String SCALE_TAG = "scomCocktailScale";

    private Cocktail() {}

    public static float sizeScale(BulletEntity bullet) {
        CompoundTag data = bullet.getPersistentData();
        if (!data.contains(SCALE_TAG)) return 1.0F;
        return Math.max(0.25F, data.getFloat(SCALE_TAG));
    }

    public static List<Item> eligibleBullets() {
        List<Item> pool = new ArrayList<>();
        for (Item item : ForgeRegistries.ITEMS.getValues()) {
            if (!(item instanceof IBullet bullet) || CombatConfig.isCocktailBlocked(item)) continue;
            ItemStack probe = new ItemStack(item);
            if (!bullet.hasAmmo(probe) || bullet.hasDelegate(probe, null)) continue;
            pool.add(item);
        }
        return pool;
    }

    @Nullable
    public static BulletEntity convert(ServerLevel level, Player owner, BulletEntity original,
                                       @Nullable GunItem gun, ItemStack gunStack) {
        List<Item> pool = eligibleBullets();
        if (pool.isEmpty()) return null;
        Item chosen = pool.get(owner.getRandom().nextInt(pool.size()));
        if (!(chosen instanceof IBullet bulletItem)) return null;

        ItemStack randomStack = new ItemStack(chosen);
        BulletEntity replacement = bulletItem.createProjectile(level, randomStack, owner);
        if (replacement == null) return null;

        replacement.setOwner(owner);
        replacement.setPos(original.position());
        replacement.setYRot(original.getYRot());
        replacement.setXRot(original.getXRot());

        if (gun != null && !gunStack.isEmpty()) {
            double dmg = Math.max(1.0D,
                    (replacement.getDamage() + gun.getBonusDamage(gunStack, owner)) * gun.getDamageMultiplier(gunStack, owner));
            replacement.setDamage(dmg);
        } else {
            replacement.setDamage(Math.max(1.0D, original.getDamage()));
        }

        replacement.setHeadshotMultiplier(original.getHeadshotMultiplier());
        replacement.setKnockbackStrength(Math.max(original.getKnockbackStrength(), replacement.getKnockbackStrength()));
        if (original.getRemainingFireTicks() > 0) {
            replacement.setRemainingFireTicks(original.getRemainingFireTicks());
        }

        // Preserve external tags (e.g. Destiny Seven's jackpot tracking UUID) without copying internal scom flags.
        CompoundTag srcData = original.getPersistentData();
        CompoundTag dstData = replacement.getPersistentData();
        for (String key : srcData.getAllKeys()) {
            if (key.startsWith("scom")) continue;
            var tag = srcData.get(key);
            if (tag != null) dstData.put(key, tag.copy());
        }

        double speedA = cocktailSpeedMin.fraction();
        double speedB = cocktailSpeedMax.fraction();
        double sMin = Math.min(speedA, speedB);
        double sMax = Math.max(speedA, speedB);
        double speedMult = sMin + owner.getRandom().nextDouble() * (sMax - sMin);
        replacement.setDeltaMovement(original.getDeltaMovement().scale(speedMult));

        double sizeA = cocktailSizeMin.fraction();
        double sizeB = cocktailSizeMax.fraction();
        double zMin = Math.min(sizeA, sizeB);
        double zMax = Math.max(sizeA, sizeB);
        float sizeScale = (float) Math.max(0.25D, zMin + owner.getRandom().nextDouble() * (zMax - zMin));

        dstData.putBoolean(CONVERTED_TAG, true);
        dstData.putFloat(SCALE_TAG, sizeScale);
        if (replacement instanceof BulletScale scaled) {
            scaled.sweetCharm$setVisualScale(sizeScale);
        }
        return replacement;
    }
}
