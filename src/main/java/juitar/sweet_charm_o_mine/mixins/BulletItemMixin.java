package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.BulletPaperAccess;
import lykrast.gunswithoutroses.item.BulletItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = BulletItem.class, remap = false)
public abstract class BulletItemMixin implements BulletPaperAccess {
    @Shadow protected int damage;

    @Override
    public int sweetCharm$paperDamage() {
        return damage;
    }
}
