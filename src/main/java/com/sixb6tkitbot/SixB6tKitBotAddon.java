package com.sixb6tkitbot;

import com.sixb6tkitbot.commands.KitBotCommand;
import com.sixb6tkitbot.modules.AdvertiserModule;
import com.sixb6tkitbot.modules.KitBotModule;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.commands.Commands;
import meteordevelopment.meteorclient.systems.hud.HudGroup;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class SixB6tKitBotAddon extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("6b6tkitbot");
    public static final HudGroup HUD_GROUP = new HudGroup("6b6tkitbot");

    @Override
    public void onInitialize() {
        LOG.info("Initializing 6b6tkitbot addon by gqrl");

        KitBotModule module = new KitBotModule();
        Modules.get().add(module);
        Modules.get().add(new AdvertiserModule());
        module.enable();
        Commands.add(new KitBotCommand());
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "com.sixb6tkitbot";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("gqrl", "6b6tkitbot");
    }
}
