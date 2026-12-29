package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.music.Backline;
import juitar.sweet_charm_o_mine.network.Arrangement;

import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.network.CombatSettingsPacket;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import me.shedaniel.clothconfig2.impl.builders.SubCategoryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public class ClothConfigScreen {
    public static Screen build(Screen parent) {
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable("options.sweet_charm_o_mine.title"));
        ConfigEntryBuilder entryBuilder = builder.entryBuilder();
        ConfigCategory clientCategory = builder.getOrCreateCategory(
                Component.translatable("options.sweet_charm_o_mine.client"));

        clientCategory.addEntry(entryBuilder.startEnumSelector(
                        Component.translatable("options.sweet_charm_o_mine.sniper_zoom_mode"),
                        ClientData.ZoomMode.class,
                        ClientData.getCurrentZoomMode())
                .setEnumNameProvider(value -> Component.translatable("options.sweet_charm_o_mine.sniper_zoom_mode."
                        + value.name().toLowerCase(Locale.ROOT)))
                .setSaveConsumer(ClientConfig::setZoomMode)
                .setDefaultValue(ClientConfig.DEFAULT_ZOOM_MODE)
                .build());

        clientCategory.addEntry(entryBuilder.startEnumSelector(
                        Component.translatable("options.sweet_charm_o_mine.ammo_overlay_position"),
                        ClientConfig.OverlayPosition.class,
                        ClientConfig.getAmmoOverlayPosition())
                .setEnumNameProvider(value -> Component.translatable(
                        ((ClientConfig.OverlayPosition) value).getTranslationKey()))
                .setSaveConsumer(ClientConfig::setAmmoOverlayPosition)
                .setDefaultValue(ClientConfig.OverlayPosition.RIGHT_LOWER)
                .build());

        clientCategory.addEntry(entryBuilder.startFloatField(
                        Component.translatable("options.sweet_charm_o_mine.ammo_overlay_scale"),
                        ClientConfig.getConfigData().ammoOverlayScale)
                .setTooltip(Component.translatable("options.sweet_charm_o_mine.ammo_overlay_scale.tooltip"))
                .setSaveConsumer(ClientConfig::setAmmoOverlayScale)
                .setMin(ClientConfig.MIN_AMMO_OVERLAY_SCALE)
                .setMax(ClientConfig.MAX_AMMO_OVERLAY_SCALE)
                .setDefaultValue(1.0f)
                .build());

        var client = ClientConfig.getConfigData();
        clientCategory.addEntry(entryBuilder.startBooleanToggle(label("reserveHud"), client.reserveHud)
                .setDefaultValue(true).setSaveConsumer(v -> client.reserveHud = v).build());
        clientCategory.addEntry(entryBuilder.startBooleanToggle(label("watchHud"), client.watchHud)
                .setDefaultValue(true).setSaveConsumer(v -> client.watchHud = v).build());
        clientCategory.addEntry(entryBuilder.startBooleanToggle(label("watchBell"), client.watchBell)
                .setDefaultValue(true).setSaveConsumer(v -> client.watchBell = v).build());
        clientCategory.addEntry(entryBuilder.startBooleanToggle(label("watchTicking"), client.watchTicking)
                .setDefaultValue(true).setSaveConsumer(v -> client.watchTicking = v).build());
        clientCategory.addEntry(entryBuilder.startBooleanToggle(label("looperHud"), client.looperHud)
                .setDefaultValue(true).setSaveConsumer(v -> client.looperHud = v).build());
        clientCategory.addEntry(entryBuilder.startBooleanToggle(label("looperAudio"), client.looperAudio)
                .setDefaultValue(true).setSaveConsumer(v -> client.looperAudio = v).build());

        clientCategory.addEntry(entryBuilder.startEnumSelector(label("beatHudMode"), BeatHudMode.class, client.beatHudMode)
                .setEnumNameProvider(v -> label("beatHudMode." + v.name().toLowerCase(Locale.ROOT)))
                .setDefaultValue(BeatHudMode.BOTH).setSaveConsumer(v -> client.beatHudMode = v).build());
        clientCategory.addEntry(entryBuilder.startBooleanToggle(label("pickHud"), client.pickHud)
                .setDefaultValue(true).setSaveConsumer(v -> client.pickHud = v).build());
        var placement = entryBuilder.startSubCategory(label("bandLayout")).setExpanded(false);
        placement.add(entryBuilder.startIntSlider(label("bandHudScale"), client.bandHudScale, 75, 150)
                .setDefaultValue(100).setSaveConsumer(v -> client.bandHudScale = v).build());
        placement.add(entryBuilder.startIntSlider(label("beatHudLift"), client.beatHudLift, 0, 48)
                .setDefaultValue(0).setSaveConsumer(v -> client.beatHudLift = v).build());
        placement.add(entryBuilder.startIntSlider(label("bandDockInset"), client.bandDockInset, 0, 120)
                .setDefaultValue(0).setSaveConsumer(v -> client.bandDockInset = v).build());
        placement.add(entryBuilder.startIntSlider(label("bandDockLift"), client.bandDockLift, 0, 80)
                .setDefaultValue(0).setSaveConsumer(v -> client.bandDockLift = v).build());
        clientCategory.addEntry(placement.build());
        clientCategory.addEntry(entryBuilder.startEnumSelector(label("song"), Arrangement.Style.class, client.song)
                .setEnumNameProvider(v -> label("song." + v.name().toLowerCase(Locale.ROOT)))
                .setDefaultValue(Arrangement.Style.AUTO).setSaveConsumer(v -> client.song = v).build());
        clientCategory.addEntry(entryBuilder.startEnumSelector(label("chord"), Backline.Chord.class, client.chord)
                .setEnumNameProvider(v -> v == Backline.Chord.AUTO ? label("chord.auto") : Component.literal(v.name()))
                .setDefaultValue(Backline.Chord.AUTO).setSaveConsumer(v -> client.chord = v).build());
        clientCategory.addEntry(entryBuilder.startIntSlider(label("bandVolume"), client.bandVolume, 0, 100)
                .setDefaultValue(75).setSaveConsumer(v -> client.bandVolume = v).build());
        clientCategory.addEntry(entryBuilder.startIntSlider(label("techniqueVolume"), client.techniqueVolume, 0, 100)
                .setDefaultValue(85).setSaveConsumer(v -> client.techniqueVolume = v).build());

        ConfigCategory combat = builder.getOrCreateCategory(label("combat"));
        boolean remote = CombatConfig.isRemote();
        combat.addEntry(entryBuilder.startTextDescription(label(remote ? "remote" : "local")).build());
        String group = "";
        SubCategoryBuilder section = null;
        for (CombatConfig.Setting field : CombatConfig.ALL) {
            if (!group.equals(field.group)) {
                if (section != null) {
                    addBoolEntries(entryBuilder, section, group, remote);
                    addListEntries(entryBuilder, section, group, remote);
                    combat.addEntry(section.build());
                }
                group = field.group;
                section = entryBuilder.startSubCategory(Component.translatable(group.equals("gear")
                                ? "curios.identifier.gear" : "item.sweet_charm_o_mine." + group))
                        .setExpanded(false);
            }
            if (field.integer) {
                var entry = entryBuilder.startIntField(label(field.key), field.count())
                        .setMin((int) field.min).setMax((int) field.max)
                        .setDefaultValue((int) field.initial).setSaveConsumer(field::set)
                        .setTooltip(label(field.key + ".tooltip")).build();
                entry.setEditable(!remote);
                section.add(entry);
            } else {
                var entry = entryBuilder.startDoubleField(label(field.key), field.get())
                        .setMin(field.min).setMax(field.max)
                        .setDefaultValue(field.initial).setSaveConsumer(field::set)
                        .setTooltip(label(field.key + ".tooltip")).build();
                entry.setEditable(!remote);
                section.add(entry);
            }
        }
        if (section != null) {
            addBoolEntries(entryBuilder, section, group, remote);
            addListEntries(entryBuilder, section, group, remote);
            combat.addEntry(section.build());
        }
        builder.setSavingRunnable(() -> {
            ClientConfig.save();
            if (!remote && !CombatConfig.isRemote()) {
                CombatConfig.save();
                CombatSettingsPacket.broadcast();
            }
        });
        return builder.build();
    }

    private static void addBoolEntries(ConfigEntryBuilder entryBuilder, SubCategoryBuilder section,
                                       String group, boolean remote) {
        for (CombatConfig.BoolSetting flag : CombatConfig.ALL_BOOLS) {
            if (!flag.group.equals(group)) continue;
            var entry = entryBuilder.startBooleanToggle(label(flag.key), flag.get())
                    .setDefaultValue(flag.initial)
                    .setSaveConsumer(flag::set)
                    .setTooltip(label(flag.key + ".tooltip"))
                    .build();
            entry.setEditable(!remote);
            section.add(entry);
        }
    }

    private static void addListEntries(ConfigEntryBuilder entryBuilder, SubCategoryBuilder section,
                                       String group, boolean remote) {
        for (CombatConfig.ListSetting list : CombatConfig.ALL_LISTS) {
            if (!list.group.equals(group)) continue;
            var entry = entryBuilder.startStrList(label(list.key), list.get())
                    .setDefaultValue(list.initial)
                    .setSaveConsumer(list::set)
                    .setTooltip(label(list.key + ".tooltip"))
                    .build();
            entry.setEditable(!remote);
            section.add(entry);
        }
    }

    private static Component label(String key) {
        return Component.translatable("options.sweet_charm_o_mine." + key);
    }
}
