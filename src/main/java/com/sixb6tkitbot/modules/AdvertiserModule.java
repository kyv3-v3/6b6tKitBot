package com.sixb6tkitbot.modules;

import com.sixb6tkitbot.SixB6tKitBotAddon;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class AdvertiserModule extends Module {
    private static final int CHAT_MAX_LENGTH = 256;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<List<String>> messages = sgGeneral.add(new StringListSetting.Builder()
        .name("messages")
        .description("User messages to rotate. KitBot credits are appended automatically.")
        .defaultValue(List.of("FREE kits >KitBot"))
        .build()
    );

    private final Setting<String> creditsSuffix = sgGeneral.add(new StringSetting.Builder()
        .name("credits-suffix")
        .description("Credits suffix appended to each advertiser message.")
        .defaultValue("| KitBot by gqrl")
        .build()
    );

    private final Setting<Integer> baseDelayTicks = sgGeneral.add(new IntSetting.Builder()
        .name("base-delay-ticks")
        .description("Base delay between messages. High value helps avoid anti-spam kicks.")
        .defaultValue(1600)
        .min(100)
        .sliderRange(200, 4000)
        .build()
    );

    private final Setting<Integer> jitterTicks = sgGeneral.add(new IntSetting.Builder()
        .name("jitter-ticks")
        .description("Random extra ticks added to each delay.")
        .defaultValue(220)
        .min(0)
        .sliderRange(0, 1200)
        .build()
    );

    private final Setting<Boolean> randomOrder = sgGeneral.add(new BoolSetting.Builder()
        .name("random-order")
        .description("Pick a random message each cycle.")
        .defaultValue(true)
        .build()
    );

    private final Setting<String> serverFilter = sgGeneral.add(new StringSetting.Builder()
        .name("server-filter")
        .description("Only sends when current server address contains this text. Empty = all servers.")
        .defaultValue("6b6t.org")
        .build()
    );

    private final Setting<Boolean> disableOnLeave = sgGeneral.add(new BoolSetting.Builder()
        .name("disable-on-leave")
        .description("Disable module when leaving the server.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> appendCounter = sgGeneral.add(new BoolSetting.Builder()
        .name("append-counter")
        .description("Append a small counter suffix to vary repeated messages.")
        .defaultValue(false)
        .build()
    );

    private final Setting<String> antiSpamRegex = sgGeneral.add(new StringSetting.Builder()
        .name("anti-spam-regex")
        .description("If a chat message matches this regex, advertiser increases delay temporarily.")
        .defaultValue("(?i)(slow down|too fast|wait\\s+before|cannot\\s+send|anti[- ]?spam|message\\s+too\\s+quickly)")
        .build()
    );

    private final Setting<Integer> backoffExtraTicks = sgGeneral.add(new IntSetting.Builder()
        .name("backoff-extra-ticks")
        .description("Extra ticks added per anti-spam trigger level.")
        .defaultValue(320)
        .min(0)
        .sliderRange(0, 2000)
        .build()
    );

    private final Setting<Integer> backoffMaxLevel = sgGeneral.add(new IntSetting.Builder()
        .name("backoff-max-level")
        .description("Maximum anti-spam backoff level.")
        .defaultValue(5)
        .range(1, 20)
        .sliderRange(1, 10)
        .build()
    );

    private final Setting<Boolean> reduceBackoffOnSend = sgGeneral.add(new BoolSetting.Builder()
        .name("reduce-backoff-on-send")
        .description("Decrease backoff level after each successful ad send.")
        .defaultValue(true)
        .build()
    );

    private int timer;
    private int messageIndex;
    private int suffixCounter;
    private int backoffLevel;

    public AdvertiserModule() {
        super(SixB6tKitBotAddon.CATEGORY, "advertiser", "Slow advertiser / spammer for kit promo (by gqrl).");
    }

    @Override
    public void onActivate() {
        timer = nextDelay();
        messageIndex = 0;
        suffixCounter = 1;
        backoffLevel = 0;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (disableOnLeave.get()) toggle();
    }

    @EventHandler
    private void onReceiveMessage(ReceiveMessageEvent event) {
        String message = event.getMessage().getString();
        if (message == null || message.isBlank()) return;
        if (!matchesServerFilter()) return;
        if (!matchesAntiSpamMessage(message)) return;

        backoffLevel = Math.min(backoffMaxLevel.get(), backoffLevel + 1);
        timer = Math.max(timer, nextDelay());
        ChatUtils.warningPrefix("Advertiser", "Anti-spam detected, increasing delay (level " + backoffLevel + ").");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!Utils.canUpdate()) return;
        if (messages.get().isEmpty()) return;
        if (!matchesServerFilter()) return;

        if (timer > 0) {
            timer--;
            return;
        }

        String message = nextMessage();
        if (message == null || message.isBlank()) {
            timer = nextDelay();
            return;
        }

        String out = message.trim();
        if (appendCounter.get()) out = out + " #" + suffixCounter++;
        out = appendCredits(out);
        out = clampMessageLength(out, CHAT_MAX_LENGTH);
        if (out.isBlank()) {
            timer = nextDelay();
            return;
        }

        ChatUtils.sendPlayerMsg(out);
        if (reduceBackoffOnSend.get() && backoffLevel > 0) backoffLevel--;
        timer = nextDelay();
    }

    private boolean matchesServerFilter() {
        String filter = serverFilter.get().trim().toLowerCase(Locale.ROOT);
        if (filter.isEmpty()) return true;

        String worldName = Utils.getWorldName();
        if (worldName == null) return false;
        return worldName.toLowerCase(Locale.ROOT).contains(filter);
    }

    private String nextMessage() {
        List<String> list = messages.get();
        if (list.isEmpty()) return null;

        if (randomOrder.get()) {
            return list.get(ThreadLocalRandom.current().nextInt(list.size()));
        }

        if (messageIndex >= list.size()) messageIndex = 0;
        return list.get(messageIndex++);
    }

    private int nextDelay() {
        int extra = jitterTicks.get() > 0 ? ThreadLocalRandom.current().nextInt(jitterTicks.get() + 1) : 0;
        int backoff = backoffLevel * backoffExtraTicks.get();
        return Math.max(20, baseDelayTicks.get() + extra + backoff);
    }

    private boolean matchesAntiSpamMessage(String message) {
        String regex = antiSpamRegex.get().trim();
        if (regex.isEmpty()) return false;

        try {
            return Pattern.compile(regex).matcher(message).find();
        } catch (PatternSyntaxException e) {
            ChatUtils.warningPrefix("Advertiser", "Invalid anti-spam regex, using default.");
            antiSpamRegex.set("(?i)(slow down|too fast|wait\\s+before|cannot\\s+send|anti[- ]?spam|message\\s+too\\s+quickly)");
            return Pattern.compile(antiSpamRegex.get()).matcher(message).find();
        }
    }

    private String appendCredits(String message) {
        String out = message == null ? "" : message.trim();
        String suffix = creditsSuffix.get().trim();

        if (out.isEmpty()) return out;
        if (suffix.isEmpty()) return out;

        String lowerOut = out.toLowerCase(Locale.ROOT);
        String lowerSuffix = suffix.toLowerCase(Locale.ROOT);
        if (lowerOut.contains(lowerSuffix)) return out;

        return out + " " + suffix;
    }

    private String clampMessageLength(String message, int maxLength) {
        if (message == null) return "";
        if (message.length() <= maxLength) return message;

        String suffix = creditsSuffix.get().trim();
        if (suffix.isEmpty()) return message.substring(0, maxLength);

        String joinedSuffix = " " + suffix;
        if (!message.endsWith(joinedSuffix) || joinedSuffix.length() >= maxLength) {
            return message.substring(0, maxLength);
        }

        int baseLen = maxLength - joinedSuffix.length();
        if (baseLen <= 0) return joinedSuffix.substring(0, maxLength);

        String base = message.substring(0, message.length() - joinedSuffix.length()).trim();
        if (base.length() > baseLen) base = base.substring(0, baseLen);
        return base + joinedSuffix;
    }
}
