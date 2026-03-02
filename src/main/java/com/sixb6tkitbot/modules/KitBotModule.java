package com.sixb6tkitbot.modules;

import com.sixb6tkitbot.SixB6tKitBotAddon;
import com.sixb6tkitbot.discord.DiscordBridgeServer;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.pathing.PathManagers;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import meteordevelopment.meteorclient.systems.modules.player.AutoEat;
import meteordevelopment.meteorclient.systems.modules.player.AutoRespawn;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.player.SlotUtils;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class KitBotModule extends Module {
    private static final String METEOR_KITBOT_PREFIX = "[Meteor] [KitBot]";
    private static final String MAIN_SERVER_WELCOME_PREFIX = "welcome to 6b6t.org,";
    private static final String AUTOEAT_CONFIG_B64 = "H4sIAAAAAAAA/02QXU7EMAyEXcRP2xdAQkjLHfYCvCOOUYXUaa3N2lHsLOztSSWWzes3nhmNR4AebtkdEXpXTPbobIRe0Yx40QHulywl6QgAXQePit5I+OMnOZ5x7i7mh09kzC4OV+9muRng7uRiwR62otcjMfrsgr0vEmfkyaUUseV+lVx0CrmQwduVJyEVliolMWcCL41WQsAcSFd4bpPIH5Db8CxmtTRErKdNgCaaMU94Rtg1tFTuaetUw+/L1OErOn+IpAbd37r/NzwpuuzXPfEJ2SSf62z4Bfw3ej1kAQAA";
    private static final String DEFAULT_FEEDBACK_MESSAGE_REGEX = "(?i)(/tpa|\\btpa\\b|teleport|cooldown|request\\s+expired|timed\\s*out|please\\s+wait|before\\s+you\\s+can\\s+use|spawn|pvp|/home|home\\s+command)";

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgControl = settings.createGroup("Control");
    private final SettingGroup sgDelays = settings.createGroup("Delays and Retry");
    private final SettingGroup sgRecovery = settings.createGroup("Reconnect Recovery");
    private final SettingGroup sgAutomation = settings.createGroup("6b6t Automation");
    private final SettingGroup sgSafety = settings.createGroup("Safety Failsafe");

    private final Setting<Integer> radius = sgGeneral.add(new IntSetting.Builder()
        .name("radius")
        .description("Container scan radius.")
        .defaultValue(12)
        .range(2, 32)
        .sliderRange(6, 20)
        .build()
    );

    private final Setting<Double> dropRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("drop-range")
        .description("Required range from target before dropping kit.")
        .defaultValue(4)
        .range(1, 10)
        .sliderRange(2, 6)
        .build()
    );

    private final Setting<Double> teleportDistanceThreshold = sgGeneral.add(new DoubleSetting.Builder()
        .name("teleport-distance-threshold")
        .description("Position jump threshold used as teleport confirmation fallback.")
        .defaultValue(14)
        .range(3, 64)
        .sliderRange(6, 24)
        .build()
    );

    private final Setting<String> markerFallback = sgGeneral.add(new StringSetting.Builder()
        .name("marker-fallback")
        .description("Fallback marker checked in stack names / shulker preview contents.")
        .defaultValue("")
        .build()
    );

    private final Setting<KitNameMatchMode> kitNameMatchMode = sgGeneral.add(new EnumSetting.Builder<KitNameMatchMode>()
        .name("kit-name-match-mode")
        .description("How kit names are matched against item display names.")
        .defaultValue(KitNameMatchMode.EXACT)
        .build()
    );

    private final Setting<String> tpTemplate = sgGeneral.add(new StringSetting.Builder()
        .name("tp-template")
        .description("Teleport command template. Use {player} placeholder.")
        .defaultValue("/tpa {player}")
        .build()
    );

    private final Setting<String> homeCommand = sgGeneral.add(new StringSetting.Builder()
        .name("home-command")
        .description("Command used when return strategy is set to /home.")
        .defaultValue("/home stash")
        .build()
    );

    private final Setting<ReturnStrategy> returnStrategy = sgGeneral.add(new EnumSetting.Builder<ReturnStrategy>()
        .name("return-strategy")
        .description("How KitBot returns after drop cycle.")
        .defaultValue(ReturnStrategy.KILL)
        .build()
    );

    private final Setting<String> confirmRegex = sgGeneral.add(new StringSetting.Builder()
        .name("confirm-regex")
        .description("Regex used to match tp/home confirmation in chat.")
        .defaultValue("(?i)(teleport|teleported|accepted|warp|home)")
        .build()
    );

    private final Setting<Boolean> debug = sgGeneral.add(new BoolSetting.Builder()
        .name("debug")
        .description("Verbose debug logging.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> stopIfTargetNotInRange = sgGeneral.add(new BoolSetting.Builder()
        .name("stop-if-target-missing")
        .description("Stop the bot if target is never in drop range. If disabled returns home and continues.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> stopAfterSuccess = sgGeneral.add(new BoolSetting.Builder()
        .name("stop-after-success")
        .description("Stop KitBot after one successful delivery cycle.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> enableAutoEatOnStart = sgGeneral.add(new BoolSetting.Builder()
        .name("enable-autoeat-on-start")
        .description("Enable Meteor Auto Eat when KitBot starts.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> applyAutoEatPresetOnStart = sgGeneral.add(new BoolSetting.Builder()
        .name("apply-autoeat-preset-on-start")
        .description("Apply the provided Auto Eat preset every time KitBot starts.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> enforce6b6tOnly = sgAutomation.add(new BoolSetting.Builder()
        .name("enforce-6b6t-only")
        .description("Block starts if current server does not match the configured 6b6t server filter.")
        .defaultValue(true)
        .build()
    );

    private final Setting<String> requiredServerSubstring = sgAutomation.add(new StringSetting.Builder()
        .name("required-server-substring")
        .description("Server text required for starts when 6b6t enforcement is enabled.")
        .defaultValue("6b6t.org")
        .build()
    );

    private final Setting<Boolean> autoModeEnabled = sgAutomation.add(new BoolSetting.Builder()
        .name("auto-mode")
        .description("Run KitBot in automatic mode with startup profile and retry logic.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoStartOnJoin = sgAutomation.add(new BoolSetting.Builder()
        .name("auto-start-on-join")
        .description("Automatically starts KitBot on join/rejoin if auto profile is configured.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> autoStartDelayTicks = sgAutomation.add(new IntSetting.Builder()
        .name("auto-start-delay-ticks")
        .description("Delay before automatic startup on module activate or server join.")
        .defaultValue(50)
        .min(0)
        .sliderRange(0, 200)
        .build()
    );

    private final Setting<Boolean> autoWaitForServerMatch = sgAutomation.add(new BoolSetting.Builder()
        .name("auto-wait-for-server-match")
        .description("If server does not match filter, keep auto-start pending until server matches instead of clearing schedule.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> autoServerMismatchNoticeIntervalSeconds = sgAutomation.add(new IntSetting.Builder()
        .name("auto-server-mismatch-notice-interval-seconds")
        .description("Minimum seconds between repeated auto-start waiting notices on server mismatch.")
        .defaultValue(30)
        .range(2, 600)
        .sliderRange(5, 120)
        .build()
    );

    private final Setting<String> autoTargetPlayer = sgAutomation.add(new StringSetting.Builder()
        .name("auto-target-player")
        .description("Target player used by automatic starts.")
        .defaultValue("")
        .build()
    );

    private final Setting<String> autoKitName = sgAutomation.add(new StringSetting.Builder()
        .name("auto-kit-name")
        .description("Kit pattern used by automatic starts (supports separators: | , ;).")
        .defaultValue("crystal|totem")
        .build()
    );

    private final Setting<Boolean> autoRetryAfterError = sgAutomation.add(new BoolSetting.Builder()
        .name("auto-retry-after-error")
        .description("After ERROR_STOPPED, schedule an automatic restart.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> autoRetryDelayTicks = sgAutomation.add(new IntSetting.Builder()
        .name("auto-retry-delay-ticks")
        .description("Delay before automatic retry after ERROR_STOPPED.")
        .defaultValue(100)
        .min(0)
        .sliderRange(0, 400)
        .build()
    );

    private final Setting<Boolean> adaptiveAutoRetryBackoff = sgAutomation.add(new BoolSetting.Builder()
        .name("adaptive-auto-retry-backoff")
        .description("Increase auto-retry delay exponentially after consecutive errors.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> autoRetryMaxDelayTicks = sgAutomation.add(new IntSetting.Builder()
        .name("auto-retry-max-delay-ticks")
        .description("Maximum delay used by adaptive auto-retry backoff.")
        .defaultValue(2400)
        .min(20)
        .sliderRange(100, 7200)
        .build()
    );

    private final Setting<Integer> autoRetryCircuitBreakerThreshold = sgAutomation.add(new IntSetting.Builder()
        .name("auto-retry-circuit-breaker-threshold")
        .description("Consecutive errors before activating auto-retry circuit breaker (0 = disabled).")
        .defaultValue(6)
        .min(0)
        .sliderRange(0, 20)
        .build()
    );

    private final Setting<Integer> autoRetryCircuitBreakerCooldownTicks = sgAutomation.add(new IntSetting.Builder()
        .name("auto-retry-circuit-breaker-cooldown-ticks")
        .description("Cooldown ticks applied when circuit breaker triggers.")
        .defaultValue(2400)
        .min(20)
        .sliderRange(200, 12000)
        .build()
    );

    private final Setting<Integer> customTpaCooldownSeconds = sgAutomation.add(new IntSetting.Builder()
        .name("custom-tpa-cooldown-seconds")
        .description("Fallback /tpa cooldown used when parsing from chat is unavailable.")
        .defaultValue(90)
        .range(1, 3600)
        .sliderRange(10, 300)
        .build()
    );

    private final Setting<Integer> customHomeCooldownSeconds = sgAutomation.add(new IntSetting.Builder()
        .name("custom-home-cooldown-seconds")
        .description("Fallback /home cooldown used when parsing from chat is unavailable.")
        .defaultValue(120)
        .range(1, 3600)
        .sliderRange(10, 420)
        .build()
    );

    private final Setting<Integer> tpaRequestExpirySeconds = sgAutomation.add(new IntSetting.Builder()
        .name("tpa-request-expiry-seconds")
        .description("Expected expiry of a TPA request on 6b6t.")
        .defaultValue(120)
        .range(10, 600)
        .sliderRange(30, 180)
        .build()
    );

    private final Setting<Boolean> parse6b6tCooldownMessages = sgAutomation.add(new BoolSetting.Builder()
        .name("parse-6b6t-cooldowns")
        .description("Detect command cooldowns and TPA restrictions directly from 6b6t chat feedback.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignorePlayerChatForFeedbackParser = sgAutomation.add(new BoolSetting.Builder()
        .name("ignore-player-chat-for-feedback-parser")
        .description("Ignore messages that look like normal player chat when parsing 6b6t command feedback.")
        .defaultValue(true)
        .build()
    );

    private final Setting<String> feedbackMessageRegex = sgAutomation.add(new StringSetting.Builder()
        .name("feedback-message-regex")
        .description("Regex filter for messages considered by the 6b6t feedback parser. Empty disables filter.")
        .defaultValue(DEFAULT_FEEDBACK_MESSAGE_REGEX)
        .build()
    );

    private final Setting<Boolean> fallbackHomeWhenTpBlocked = sgAutomation.add(new BoolSetting.Builder()
        .name("fallback-home-when-tp-blocked")
        .description("If /tpa is blocked (spawn/PvP/etc.), go home and retry instead of stopping immediately.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> requireTargetOnlineBeforeTp = sgAutomation.add(new BoolSetting.Builder()
        .name("require-target-online-before-tpa")
        .description("Before sending /tpa, wait until target appears online in tablist to avoid wasted requests.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> targetOfflineRecheckTicks = sgAutomation.add(new IntSetting.Builder()
        .name("target-offline-recheck-ticks")
        .description("Recheck interval (ticks) while waiting for target to come online before /tpa.")
        .defaultValue(60)
        .min(5)
        .sliderRange(20, 200)
        .build()
    );

    private final Setting<Integer> targetOfflineNoticeIntervalSeconds = sgAutomation.add(new IntSetting.Builder()
        .name("target-offline-notice-interval-seconds")
        .description("Min seconds between repeated offline wait notices.")
        .defaultValue(20)
        .range(2, 300)
        .sliderRange(5, 90)
        .build()
    );

    private final Setting<Boolean> returnHomeWhenTargetOfflineAfterTp = sgAutomation.add(new BoolSetting.Builder()
        .name("return-home-when-target-offline-after-tp")
        .description("If target logs off after tp confirmation, return immediately instead of waiting target timeout.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> enableDangerFailsafe = sgSafety.add(new BoolSetting.Builder()
        .name("enable-danger-failsafe")
        .description("Automatically triggers emergency action on low health or nearby non-target players.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> lowHealthThreshold = sgSafety.add(new DoubleSetting.Builder()
        .name("low-health-threshold")
        .description("Emergency trigger threshold for current health + absorption.")
        .defaultValue(10.0)
        .range(1.0, 20.0)
        .sliderRange(4.0, 16.0)
        .build()
    );

    private final Setting<Integer> dangerPlayerRange = sgSafety.add(new IntSetting.Builder()
        .name("danger-player-range")
        .description("Range used to detect nearby non-target players as danger.")
        .defaultValue(8)
        .range(2, 48)
        .sliderRange(4, 20)
        .build()
    );

    private final Setting<Integer> dangerCheckIntervalTicks = sgSafety.add(new IntSetting.Builder()
        .name("danger-check-interval-ticks")
        .description("Ticks between danger checks while running.")
        .defaultValue(8)
        .min(1)
        .sliderRange(1, 40)
        .build()
    );

    private final Setting<Integer> dangerActionCooldownSeconds = sgSafety.add(new IntSetting.Builder()
        .name("danger-action-cooldown-seconds")
        .description("Minimum cooldown between automatic danger actions.")
        .defaultValue(20)
        .range(1, 300)
        .sliderRange(5, 90)
        .build()
    );

    private final Setting<Boolean> dangerUseKillCommand = sgSafety.add(new BoolSetting.Builder()
        .name("danger-use-kill-command")
        .description("Force /kill during emergency return even if return strategy is /home.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> notifyRequesterOnDanger = sgSafety.add(new BoolSetting.Builder()
        .name("notify-requester-on-danger")
        .description("Send a private message to the active requester when danger failsafe triggers.")
        .defaultValue(true)
        .build()
    );

    private final Setting<DangerResponse> dangerResponse = sgSafety.add(new EnumSetting.Builder<DangerResponse>()
        .name("danger-response")
        .description("Emergency action on danger trigger.")
        .defaultValue(DangerResponse.RETURN)
        .build()
    );

    private final Setting<Boolean> enableMeteorAutoReconnect = sgRecovery.add(new BoolSetting.Builder()
        .name("enable-meteor-auto-reconnect")
        .description("Automatically enables Meteor Auto Reconnect when KitBot activates.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> enableMeteorAutoRespawn = sgRecovery.add(new BoolSetting.Builder()
        .name("enable-meteor-auto-respawn")
        .description("Automatically enables Meteor Auto Respawn when KitBot activates.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> enableLobbyRecovery = sgRecovery.add(new BoolSetting.Builder()
        .name("enable-lobby-recovery")
        .description("When reconnect lands in proxy lobby, path to the nether portal and resume.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> enable6b6tExclusiveRecovery = sgRecovery.add(new BoolSetting.Builder()
        .name("enable-6b6t-exclusive-recovery")
        .description("Enable 6b6t-specific recovery logic (welcome chat + lobby portal pathing). Disable for other servers.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> lobbyDetectTicks = sgRecovery.add(new IntSetting.Builder()
        .name("lobby-detect-ticks")
        .description("Ticks to wait for main-server welcome before assuming lobby.")
        .defaultValue(80)
        .min(20)
        .sliderRange(20, 240)
        .build()
    );

    private final Setting<Integer> lobbyPortalSearchRadius = sgRecovery.add(new IntSetting.Builder()
        .name("lobby-portal-search-radius")
        .description("Search radius for nether portal blocks in lobby.")
        .defaultValue(20)
        .range(4, 48)
        .sliderRange(8, 24)
        .build()
    );

    private final Setting<Integer> lobbyMaxWalkDistance = sgRecovery.add(new IntSetting.Builder()
        .name("lobby-max-walk-distance")
        .description("If movement in lobby exceeds this distance, path is treated as wrong.")
        .defaultValue(22)
        .range(6, 32)
        .sliderRange(10, 20)
        .build()
    );

    private final Setting<Integer> lobbyPathRetryTicks = sgRecovery.add(new IntSetting.Builder()
        .name("lobby-path-retry-ticks")
        .description("Ticks between portal path retries while in lobby.")
        .defaultValue(30)
        .min(5)
        .sliderRange(5, 100)
        .build()
    );

    private final Setting<Integer> reconnectRecoveryTimeoutTicks = sgRecovery.add(new IntSetting.Builder()
        .name("reconnect-recovery-timeout-ticks")
        .description("Max ticks allowed for one reconnect recovery attempt.")
        .defaultValue(1200)
        .min(100)
        .sliderRange(300, 2400)
        .build()
    );

    private final Setting<Integer> reconnectRecoveryMaxAttempts = sgRecovery.add(new IntSetting.Builder()
        .name("reconnect-recovery-max-attempts")
        .description("Max reconnect recovery attempts before ERROR_STOPPED.")
        .defaultValue(6)
        .min(1)
        .sliderRange(2, 20)
        .build()
    );

    private final Setting<Integer> reconnectRecoveryBackoffTicks = sgRecovery.add(new IntSetting.Builder()
        .name("reconnect-recovery-backoff-ticks")
        .description("Backoff ticks between reconnect recovery attempts.")
        .defaultValue(40)
        .min(0)
        .sliderRange(0, 200)
        .build()
    );

    private final Setting<Integer> reconnectStallTicks = sgRecovery.add(new IntSetting.Builder()
        .name("reconnect-stall-ticks")
        .description("If movement stalls this many ticks in lobby recovery, attempt is restarted.")
        .defaultValue(120)
        .min(20)
        .sliderRange(40, 400)
        .build()
    );

    private final Setting<Boolean> enableMsgControl = sgControl.add(new BoolSetting.Builder()
        .name("msg-control")
        .description("Accept kitbot controls from private messages.")
        .defaultValue(true)
        .build()
    );

    private final Setting<List<String>> msgWhitelist = sgControl.add(new StringListSetting.Builder()
        .name("msg-whitelist")
        .description("Players allowed to control kitbot via private messages.")
        .build()
    );

    private final Setting<Boolean> autoKitRequestEnabled = sgControl.add(new BoolSetting.Builder()
        .name("auto-kit-request")
        .description("Automatically starts a delivery when a whitelisted player sends 'kit [name]' in private message.")
        .defaultValue(true)
        .build()
    );

    private final Setting<String> autoKitRequestDefaultKit = sgControl.add(new StringSetting.Builder()
        .name("auto-kit-request-default-kit")
        .description("Default kit used when a player sends only 'kit'. Empty = fallback to auto-kit-name.")
        .defaultValue("")
        .build()
    );

    private final Setting<Integer> autoKitRequestCooldownSeconds = sgControl.add(new IntSetting.Builder()
        .name("auto-kit-request-cooldown-seconds")
        .description("Per-player cooldown for automatic private-message kit requests.")
        .defaultValue(30)
        .range(0, 600)
        .sliderRange(0, 180)
        .build()
    );

    private final Setting<Integer> autoKitRequestBusyReplySeconds = sgControl.add(new IntSetting.Builder()
        .name("auto-kit-request-busy-reply-seconds")
        .description("Minimum delay between repeated 'KitBot busy' replies to the same requester.")
        .defaultValue(20)
        .range(1, 300)
        .sliderRange(5, 90)
        .build()
    );

    private final Setting<Boolean> enableDiscordControl = sgControl.add(new BoolSetting.Builder()
        .name("discord-control")
        .description("Accept kitbot controls from the local Discord bridge endpoint.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> discordBridgePort = sgControl.add(new IntSetting.Builder()
        .name("discord-bridge-port")
        .description("Local HTTP port used by the Discord bridge bot.")
        .defaultValue(17865)
        .range(1025, 65535)
        .sliderRange(4000, 30000)
        .build()
    );

    private final Setting<String> discordControlToken = sgControl.add(new StringSetting.Builder()
        .name("discord-control-token")
        .description("Shared secret required by Discord bridge requests.")
        .defaultValue("")
        .build()
    );

    private final Setting<List<String>> discordWhitelist = sgControl.add(new StringListSetting.Builder()
        .name("discord-whitelist")
        .description("Allowed Discord sender IDs/usernames. Empty = any sender with valid token.")
        .build()
    );

    private final Setting<Boolean> autoStartDiscordBot = sgControl.add(new BoolSetting.Builder()
        .name("auto-start-discord-bot")
        .description("Automatically starts the local discord-bot process when KitBot activates.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> stopDiscordBotOnDeactivate = sgControl.add(new BoolSetting.Builder()
        .name("stop-discord-bot-on-deactivate")
        .description("Stops the discord-bot process when KitBot deactivates.")
        .defaultValue(true)
        .build()
    );

    private final Setting<String> discordBotDirectory = sgControl.add(new StringSetting.Builder()
        .name("discord-bot-directory")
        .description("Directory containing package.json for discord-bot (absolute or relative to game working dir).")
        .defaultValue("discord-bot")
        .build()
    );

    private final Setting<String> discordBotStartCommand = sgControl.add(new StringSetting.Builder()
        .name("discord-bot-start-command")
        .description("Shell command used to start the discord bot.")
        .defaultValue("npm start")
        .build()
    );

    private final Setting<Boolean> autoSyncDiscordBotEnv = sgControl.add(new BoolSetting.Builder()
        .name("auto-sync-discord-bot-env")
        .description("Automatically writes discord-bot/.env from addon settings before bot start/restart.")
        .defaultValue(true)
        .build()
    );

    private final Setting<String> discordBotToken = sgControl.add(new StringSetting.Builder()
        .name("discord-bot-token")
        .description("Discord bot token written to discord-bot/.env (DISCORD_TOKEN).")
        .defaultValue("")
        .build()
    );

    private final Setting<String> discordBotClientId = sgControl.add(new StringSetting.Builder()
        .name("discord-bot-client-id")
        .description("Discord application client id written to discord-bot/.env (DISCORD_CLIENT_ID).")
        .defaultValue("")
        .build()
    );

    private final Setting<String> discordBotGuildId = sgControl.add(new StringSetting.Builder()
        .name("discord-bot-guild-id")
        .description("Optional guild id written to discord-bot/.env (DISCORD_GUILD_ID).")
        .defaultValue("")
        .build()
    );

    private final Setting<List<String>> discordBotAllowedUserIds = sgControl.add(new StringListSetting.Builder()
        .name("discord-bot-allowed-user-ids")
        .description("Optional allowed Discord user IDs written to discord-bot/.env (ALLOWED_USER_IDS).")
        .build()
    );

    private final Setting<List<String>> discordBotAllowedRoleIds = sgControl.add(new StringListSetting.Builder()
        .name("discord-bot-allowed-role-ids")
        .description("Optional allowed Discord role IDs written to discord-bot/.env (ALLOWED_ROLE_IDS).")
        .build()
    );

    private final Setting<Boolean> enableDiscordBotWatchdog = sgControl.add(new BoolSetting.Builder()
        .name("discord-bot-watchdog")
        .description("Restart discord-bot automatically if process dies while automation is active.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> discordBotWatchdogIntervalTicks = sgControl.add(new IntSetting.Builder()
        .name("discord-bot-watchdog-interval-ticks")
        .description("Ticks between watchdog process-health checks.")
        .defaultValue(120)
        .min(10)
        .sliderRange(20, 400)
        .build()
    );

    private final Setting<Integer> discordBotRestartBackoffTicks = sgControl.add(new IntSetting.Builder()
        .name("discord-bot-restart-backoff-ticks")
        .description("Minimum delay ticks between watchdog restart attempts.")
        .defaultValue(200)
        .min(20)
        .sliderRange(40, 1000)
        .build()
    );

    private final Setting<Integer> discordBotMaxRestartsPerHour = sgControl.add(new IntSetting.Builder()
        .name("discord-bot-max-restarts-per-hour")
        .description("Watchdog restart limit per hour (0 disables limit).")
        .defaultValue(8)
        .min(0)
        .sliderRange(0, 30)
        .build()
    );

    private final Setting<Integer> discordCommandQueueMaxSize = sgControl.add(new IntSetting.Builder()
        .name("discord-command-queue-max-size")
        .description("Max queued Discord bridge commands before rejecting new requests (0 disables limit).")
        .defaultValue(120)
        .min(0)
        .sliderRange(0, 500)
        .build()
    );

    private final Setting<Integer> eventLogSize = sgControl.add(new IntSetting.Builder()
        .name("event-log-size")
        .description("How many recent KitBot events are kept for events command.")
        .defaultValue(80)
        .range(10, 500)
        .sliderRange(20, 160)
        .build()
    );

    private final Setting<Boolean> eventLogIncludeDebug = sgControl.add(new BoolSetting.Builder()
        .name("event-log-include-debug")
        .description("Include debug-level messages in event log history.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> remoteRateLimitWindowSeconds = sgControl.add(new IntSetting.Builder()
        .name("remote-rate-limit-window-seconds")
        .description("Rolling window used for remote control anti-spam (0 disables rate-limit).")
        .defaultValue(20)
        .min(0)
        .sliderRange(0, 180)
        .build()
    );

    private final Setting<Integer> remoteRateLimitMaxCommands = sgControl.add(new IntSetting.Builder()
        .name("remote-rate-limit-max-commands")
        .description("Max remote commands allowed per sender in the rolling anti-spam window (0 disables rate-limit).")
        .defaultValue(8)
        .min(0)
        .sliderRange(0, 40)
        .build()
    );

    private final Setting<Integer> remoteDedupWindowMs = sgControl.add(new IntSetting.Builder()
        .name("remote-dedup-window-ms")
        .description("Blocks duplicate remote commands from the same sender for this many milliseconds (0 disables dedup).")
        .defaultValue(1500)
        .min(0)
        .sliderRange(0, 5000)
        .build()
    );

    private final Setting<Integer> clickDelayTicks = sgDelays.add(new IntSetting.Builder()
        .name("click-delay-ticks")
        .description("Delay between inventory actions.")
        .defaultValue(4)
        .min(0)
        .sliderRange(0, 20)
        .build()
    );

    private final Setting<Integer> commandDelayTicks = sgDelays.add(new IntSetting.Builder()
        .name("command-delay-ticks")
        .description("Delay between chat commands.")
        .defaultValue(20)
        .min(0)
        .sliderRange(0, 100)
        .build()
    );

    private final Setting<Integer> retryMax = sgDelays.add(new IntSetting.Builder()
        .name("retry-max")
        .description("Max retries per action phase.")
        .defaultValue(4)
        .min(1)
        .sliderRange(1, 10)
        .build()
    );

    private final Setting<Integer> confirmTimeoutTicks = sgDelays.add(new IntSetting.Builder()
        .name("confirm-timeout-ticks")
        .description("Timeout while waiting for tp/home confirmation.")
        .defaultValue(180)
        .min(20)
        .sliderRange(40, 400)
        .build()
    );

    private final Setting<Integer> targetWaitTicks = sgDelays.add(new IntSetting.Builder()
        .name("target-wait-ticks")
        .description("Ticks to wait for target to enter drop range.")
        .defaultValue(100)
        .min(20)
        .sliderRange(20, 300)
        .build()
    );

    private final Setting<Integer> loopCooldownTicks = sgDelays.add(new IntSetting.Builder()
        .name("loop-cooldown-ticks")
        .description("Cooldown ticks between loops.")
        .defaultValue(30)
        .min(0)
        .sliderRange(0, 200)
        .build()
    );

    private final Setting<Boolean> enableStateWatchdog = sgDelays.add(new BoolSetting.Builder()
        .name("enable-state-watchdog")
        .description("Detects stuck states and attempts automatic recovery before stopping.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> stateWatchdogTicks = sgDelays.add(new IntSetting.Builder()
        .name("state-watchdog-ticks")
        .description("Max ticks a state can run before watchdog recovery.")
        .defaultValue(600)
        .min(100)
        .sliderRange(200, 1800)
        .build()
    );

    private final Setting<Integer> watchdogRecoveryMax = sgDelays.add(new IntSetting.Builder()
        .name("watchdog-recovery-max")
        .description("Max watchdog recoveries before forcing ERROR_STOPPED.")
        .defaultValue(5)
        .min(1)
        .sliderRange(1, 20)
        .build()
    );

    private static final Pattern[] PRIVATE_MESSAGE_PATTERNS = new Pattern[] {
        Pattern.compile("(?i)^(?:\\[[^\\]]+\\]\\s*)?([A-Za-z0-9_]{1,16})\\s+whispers\\s*(?:to\\s+you)?\\s*:\\s*(.+)$"),
        Pattern.compile("(?i)^([A-Za-z0-9_]{1,16})\\s*->\\s*(?:me|you)\\s*:\\s*(.+)$"),
        Pattern.compile("(?i)^from\\s+([A-Za-z0-9_]{1,16})\\s*:\\s*(.+)$"),
        Pattern.compile("(?i)^\\[pm from\\s+([A-Za-z0-9_]{1,16})\\]\\s*(.+)$")
    };
    private static final Pattern[] PLAYER_CHAT_PATTERNS = new Pattern[] {
        Pattern.compile("(?i)^<[^>]{1,32}>\\s+.+$"),
        Pattern.compile("(?i)^(?:\\[[^\\]]+\\]\\s*)?[A-Za-z0-9_]{1,16}\\s*[:»]\\s+.+$"),
        Pattern.compile("(?i)^(?:\\[[^\\]]+\\]\\s*)?[A-Za-z0-9_]{1,16}\\s+»\\s+.+$")
    };
    private static final Pattern AUTO_KIT_REQUEST_PATTERN = Pattern.compile("(?i)^kit(?:\\s+(.+))?$");

    private static final Pattern DURATION_HMS_PATTERN = Pattern.compile("(?i)(\\d+)\\s*h(?:ours?)?\\s*(\\d+)\\s*m(?:in(?:ute)?s?)?\\s*(\\d+)\\s*s(?:ec(?:ond)?s?)?");
    private static final Pattern DURATION_MS_PATTERN = Pattern.compile("(?i)(\\d+)\\s*m(?:in(?:ute)?s?)?\\s*(\\d+)\\s*s(?:ec(?:ond)?s?)?");
    private static final Pattern DURATION_HM_PATTERN = Pattern.compile("(?i)(\\d+)\\s*h(?:ours?)?\\s*(\\d+)\\s*m(?:in(?:ute)?s?)?");
    private static final Pattern DURATION_H_PATTERN = Pattern.compile("(?i)(\\d+)\\s*h(?:ours?)?");
    private static final Pattern DURATION_M_PATTERN = Pattern.compile("(?i)(\\d+)\\s*m(?:in(?:ute)?s?)");
    private static final Pattern DURATION_S_PATTERN = Pattern.compile("(?i)(\\d+)\\s*s(?:ec(?:ond)?s?)?");

    private enum State {
        IDLE,
        FIND_CONTAINER,
        OPEN_CONTAINER,
        LOOT_KIT,
        EQUIP,
        SEND_TP,
        WAIT_TP_CONFIRM,
        WAIT_TARGET_IN_RANGE,
        DROP_KIT,
        SEND_HOME,
        WAIT_HOME_CONFIRM,
        COOLDOWN,
        ERROR_STOPPED
    }

    private enum KitNameMatchMode {
        EXACT,
        CONTAINS
    }

    private enum CooldownCommand {
        TP,
        HOME
    }

    private enum ReturnStrategy {
        KILL,
        HOME_COMMAND
    }

    private enum DangerResponse {
        RETURN,
        STOP
    }

    private State state = State.IDLE;
    private boolean running;
    private String targetPlayer = "";
    private String kitName = "";
    private final List<String> kitNames = new ArrayList<>();

    private BlockPos currentContainerPos;
    private final List<BlockPos> containerQueue = new ArrayList<>();
    private final Set<BlockPos> failedOpenContainers = new HashSet<>();

    private int clickDelayLeft;
    private int commandDelayLeft;
    private int stateTicks;
    private int retries;
    private int dropRetries;
    private int droppedThisTp;
    private int noKitPasses;
    private int containersCheckedInPass;
    private int lootedCountAtPassStart;

    private boolean chatConfirmed;
    private String lastConfirmSource = "";
    private Vec3d confirmReferencePos;

    private String lastLootedDisplayName = "";

    private boolean deactivatingForDisconnect;
    private boolean reconnectResumePending;
    private boolean reconnectRecoveryActive;
    private boolean waitingForMainServerWelcome;
    private State stateBeforeDisconnect = State.FIND_CONTAINER;
    private int reconnectTicks;
    private int lobbyPathRetryLeft;
    private BlockPos lobbyPortalGoal;
    private Vec3d lobbyStartPos;
    private float lobbyStartYaw;
    private int lobbyRecoveryRetries;
    private int reconnectRecoveryAttempts;
    private int reconnectBackoffTicksLeft;
    private Vec3d reconnectLastPos;
    private int reconnectNoMoveTicks;

    private int startsCount;
    private int loopsCompleted;
    private int reconnectEvents;
    private int lootedCount;
    private int tpSentCount;
    private int tpConfirmedCount;
    private int tpTimeoutCount;
    private int tpRetryCount;
    private int dropSuccessCount;
    private int dropFailCount;
    private int homeSentCount;
    private int homeConfirmedCount;
    private int homeTimeoutCount;
    private int targetOfflineWaits;
    private int totalErrors;
    private long statsStartedAtMs = System.currentTimeMillis();
    private final DiscordBridgeServer discordBridgeServer = new DiscordBridgeServer(this);
    private final ConcurrentLinkedQueue<QueuedDiscordCommand> discordCommandQueue = new ConcurrentLinkedQueue<>();
    private Process discordBotProcess;
    private int discordBotWatchdogTicksLeft;
    private int discordBotRestartCooldownTicksLeft;
    private final List<Long> discordBotRestartHistoryMs = new ArrayList<>();
    private final Deque<EventEntry> eventLog = new ArrayDeque<>();
    private final Map<String, Deque<Long>> remoteSenderCommandHistoryMs = new HashMap<>();
    private final Map<String, RemoteLastCommand> remoteSenderLastCommand = new HashMap<>();
    private final Map<String, Long> lastAutoKitRequestAtMs = new HashMap<>();
    private final Map<String, Long> lastAutoKitBusyReplyAtMs = new HashMap<>();
    private int autoStartTicksLeft = -1;
    private String autoStartReason = "";
    private long lastServerMismatchNoticeAtMs;
    private boolean warnedAutoProfileMissing;
    private long nextTpAllowedAtMs;
    private long nextHomeAllowedAtMs;
    private long tpaRequestExpiresAtMs;
    private long lastCooldownWaitTpNoticeAtMs;
    private long lastCooldownWaitHomeNoticeAtMs;
    private long lastTpBlockedNoticeAtMs;
    private long lastRequesterTpCooldownNoticeAtMs;
    private long lastTargetOfflineNoticeAtMs;
    private String activeRequesterPlayer = "";
    private boolean waitingKillConfirmation;
    private boolean killDeathObserved;
    private int watchdogRecoveries;
    private int consecutiveErrorCount;
    private String lastErrorReason = "";
    private long circuitBreakerUntilMs;
    private long lastCircuitBreakerNoticeAtMs;
    private int dangerCheckTicksLeft;
    private long lastDangerActionAtMs;
    private boolean dangerReturnActive;
    private int dangerTriggers;

    public KitBotModule() {
        super(SixB6tKitBotAddon.CATEGORY, "kitbot", "Automates kit pickup, teleport, drop and home loop (by gqrl).");
    }

    @Override
    public void onActivate() {
        ensureAutoReconnectEnabled();
        ensureAutoRespawnEnabled();

        if (running && reconnectResumePending) {
            beginReconnectRecovery();
        }

        if (!running) {
            state = State.IDLE;
            infoLog("state -> IDLE");
        }

        ensureDiscordBotStarted();
        syncDiscordBridgeServer();
        discordBotWatchdogTicksLeft = 0;
        discordBotRestartCooldownTicksLeft = 0;
        scheduleAutoStart("module activate", autoStartDelayTicks.get());
    }

    @Override
    public void onDeactivate() {
        if (deactivatingForDisconnect) {
            deactivatingForDisconnect = false;
            debugLog("stop -> temporary deactivate on disconnect");
            return;
        }

        if (running && !Utils.canUpdate()) {
            reconnectResumePending = true;
            if (!reconnectRecoveryActive) stateBeforeDisconnect = state;
            debugLog("stop -> preserving state across disconnect fallback");
            return;
        }

        stopDiscordBotIfNeeded("module deactivated");
        discordBridgeServer.stop();
        failPendingDiscordCommands("module deactivated");
        clearAutoStartSchedule();
        stopInternal("module deactivated");
    }

    public void start(String player, String kitName) {
        start(player, kitName, null);
    }

    private void start(String player, String kitName, String requester) {
        if (!isActive()) enable();
        if (!isStartAllowedForCurrentServer()) {
            warningLog("start blocked: current server does not match filter '" + requiredServerSubstring.get().trim() + "'");
            return;
        }
        ensureAutoReconnectEnabled();
        ensureAutoRespawnEnabled();
        ensureAutoEatEnabledAndConfigured();

        String target = player == null ? "" : player.trim();
        String kits = kitName == null ? "" : kitName.trim();
        if (target.isEmpty() || kits.isEmpty()) {
            warningLog("start blocked: target player or kit name is empty");
            return;
        }

        this.targetPlayer = target;
        setKitTargets(kits);
        this.running = true;
        this.retries = 0;
        this.dropRetries = 0;
        this.noKitPasses = 0;
        this.containersCheckedInPass = 0;
        this.lootedCountAtPassStart = lootedCount;
        this.tpaRequestExpiresAtMs = 0;
        this.lastRequesterTpCooldownNoticeAtMs = 0;
        this.lastTargetOfflineNoticeAtMs = 0;
        this.activeRequesterPlayer = sanitizeRequesterPlayer(requester);
        this.waitingKillConfirmation = false;
        this.killDeathObserved = false;
        this.watchdogRecoveries = 0;
        this.dangerCheckTicksLeft = 0;
        this.lastDangerActionAtMs = 0;
        this.dangerReturnActive = false;
        this.lastLootedDisplayName = "";
        this.stateBeforeDisconnect = State.FIND_CONTAINER;
        clearReconnectRecovery(false);
        startsCount++;
        containerQueue.clear();
        failedOpenContainers.clear();

        closeCurrentScreen();
        transition(State.FIND_CONTAINER, "start " + target + " " + kitTargetsDisplay());
        String requesterLabel = activeRequesterPlayer.isBlank() ? "-" : activeRequesterPlayer;
        actionLog("started with target=" + target + " kits=" + kitTargetsDisplay() + " requester=" + requesterLabel);
    }

    public void stop(String reason) {
        clearAutoStartSchedule();
        stopInternal(reason);
        transition(State.IDLE, "stop");
    }

    public String statusLine() {
        return "state=" + state + " running=" + running + " target=" + targetPlayer + " kits=" + kitTargetsDisplay() + " retries=" + retries
            + " reconnectRecovery=" + reconnectRecoveryActive + " pendingResume=" + reconnectResumePending
            + " reconnectAttempt=" + (reconnectRecoveryActive ? (reconnectRecoveryAttempts + "/" + reconnectRecoveryMaxAttempts.get()) : "-")
            + " targetOnline=" + isTargetLikelyOnline()
            + " retryErrors=" + consecutiveErrorCount + " breakerLeft=" + circuitBreakerRemainingSeconds() + "s"
            + " events=" + eventLog.size()
            + " dangerActive=" + dangerReturnActive + " dangerTriggers=" + dangerTriggers
            + " auto={" + autoStatusLine() + "}";
    }

    public String statsLine() {
        long uptimeSec = Math.max(0, (System.currentTimeMillis() - statsStartedAtMs) / 1000L);
        return "uptime=" + uptimeSec + "s"
            + " starts=" + startsCount
            + " loops=" + loopsCompleted
            + " reconnects=" + reconnectEvents
            + " looted=" + lootedCount
            + " tp(sent/ok/timeout/retry)=" + tpSentCount + "/" + tpConfirmedCount + "/" + tpTimeoutCount + "/" + tpRetryCount
            + " drop(ok/fail)=" + dropSuccessCount + "/" + dropFailCount
            + " home(sent/ok/timeout)=" + homeSentCount + "/" + homeConfirmedCount + "/" + homeTimeoutCount
            + " targetOfflineWaits=" + targetOfflineWaits
            + " consecutiveErrors=" + consecutiveErrorCount
            + " danger=" + dangerTriggers
            + " errors=" + totalErrors;
    }

    public void resetStats() {
        startsCount = 0;
        loopsCompleted = 0;
        reconnectEvents = 0;
        lootedCount = 0;
        tpSentCount = 0;
        tpConfirmedCount = 0;
        tpTimeoutCount = 0;
        tpRetryCount = 0;
        dropSuccessCount = 0;
        dropFailCount = 0;
        homeSentCount = 0;
        homeConfirmedCount = 0;
        homeTimeoutCount = 0;
        targetOfflineWaits = 0;
        dangerTriggers = 0;
        totalErrors = 0;
        statsStartedAtMs = System.currentTimeMillis();
    }

    public void setRadiusValue(int value) {
        radius.set(value);
    }

    public int getRadiusValue() {
        return radius.get();
    }

    public void setDropRangeValue(double value) {
        dropRange.set(value);
    }

    public double getDropRangeValue() {
        return dropRange.get();
    }

    public void setTpTemplateValue(String value) {
        tpTemplate.set(value);
    }

    public String getTpTemplateValue() {
        return tpTemplate.get();
    }

    public void setHomeCommandValue(String value) {
        homeCommand.set(normalizeHomeCommand(value));
    }

    public String getHomeCommandValue() {
        return homeCommand.get();
    }

    public void setReturnStrategyValue(String value) {
        if (value == null) return;
        String normalized = value.trim().toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
        if (normalized.isEmpty()) return;

        if (normalized.equals("kill") || normalized.equals("k")) {
            returnStrategy.set(ReturnStrategy.KILL);
            return;
        }

        if (normalized.equals("home") || normalized.equals("homecommand") || normalized.equals("h")) {
            returnStrategy.set(ReturnStrategy.HOME_COMMAND);
        }
    }

    public String getReturnStrategyValue() {
        return returnStrategy.get() == ReturnStrategy.KILL ? "kill" : "home";
    }

    public void setConfirmRegexValue(String value) {
        if ("default".equalsIgnoreCase(value)) confirmRegex.set("(?i)(teleport|teleported|accepted|warp|home)");
        else confirmRegex.set(value);
    }

    public String getConfirmRegexValue() {
        return confirmRegex.get();
    }

    public void setDebugValue(boolean value) {
        debug.set(value);
    }

    public boolean getDebugValue() {
        return debug.get();
    }

    public void setStopAfterSuccessValue(boolean value) {
        stopAfterSuccess.set(value);
    }

    public boolean getStopAfterSuccessValue() {
        return stopAfterSuccess.get();
    }

    public void setMsgControlValue(boolean value) {
        enableMsgControl.set(value);
    }

    public boolean getMsgControlValue() {
        return enableMsgControl.get();
    }

    public void setAutoKitRequestValue(boolean value) {
        autoKitRequestEnabled.set(value);
    }

    public boolean getAutoKitRequestValue() {
        return autoKitRequestEnabled.get();
    }

    public void setAutoKitRequestDefaultKitValue(String value) {
        autoKitRequestDefaultKit.set(value == null ? "" : value.trim());
    }

    public String getAutoKitRequestDefaultKitValue() {
        return autoKitRequestDefaultKit.get();
    }

    public void setAutoKitRequestCooldownSecondsValue(int value) {
        autoKitRequestCooldownSeconds.set(Math.max(0, value));
    }

    public int getAutoKitRequestCooldownSecondsValue() {
        return autoKitRequestCooldownSeconds.get();
    }

    public void setFeedbackParserEnabledValue(boolean value) {
        parse6b6tCooldownMessages.set(value);
    }

    public void setIgnorePlayerChatForFeedbackParserValue(boolean value) {
        ignorePlayerChatForFeedbackParser.set(value);
    }

    public void setFeedbackMessageRegexValue(String value) {
        if (value == null) return;
        String trimmed = value.trim();
        if (trimmed.equalsIgnoreCase("default")) {
            feedbackMessageRegex.set(DEFAULT_FEEDBACK_MESSAGE_REGEX);
            return;
        }
        if (trimmed.equalsIgnoreCase("off") || trimmed.equalsIgnoreCase("none")) {
            feedbackMessageRegex.set("");
            return;
        }
        feedbackMessageRegex.set(trimmed);
    }

    public void setDiscordCommandQueueMaxSizeValue(int value) {
        discordCommandQueueMaxSize.set(Math.max(0, value));
    }

    public void setEnforce6b6tOnlyValue(boolean value) {
        enforce6b6tOnly.set(value);
    }

    public void setRequiredServerSubstringValue(String value) {
        requiredServerSubstring.set(value == null ? "" : value.trim());
    }

    public void setRemoteRateLimitValue(int windowSeconds, int maxCommands) {
        remoteRateLimitWindowSeconds.set(Math.max(0, windowSeconds));
        remoteRateLimitMaxCommands.set(Math.max(0, maxCommands));
    }

    public void setRemoteDedupWindowMsValue(int value) {
        remoteDedupWindowMs.set(Math.max(0, value));
    }

    public void setDangerFailsafeEnabledValue(boolean value) {
        enableDangerFailsafe.set(value);
    }

    public void setDiscordBotWatchdogEnabledValue(boolean value) {
        enableDiscordBotWatchdog.set(value);
    }

    public void apply6b6tCompetitivePreset() {
        enforce6b6tOnly.set(true);
        requiredServerSubstring.set("6b6t.org");

        autoModeEnabled.set(true);
        autoStartOnJoin.set(true);
        autoStartDelayTicks.set(40);
        autoWaitForServerMatch.set(true);
        autoServerMismatchNoticeIntervalSeconds.set(30);
        autoRetryAfterError.set(true);
        adaptiveAutoRetryBackoff.set(true);
        autoRetryDelayTicks.set(100);
        autoRetryMaxDelayTicks.set(2400);
        autoRetryCircuitBreakerThreshold.set(6);
        autoRetryCircuitBreakerCooldownTicks.set(2400);
        customTpaCooldownSeconds.set(90);
        customHomeCooldownSeconds.set(120);
        tpaRequestExpirySeconds.set(120);
        parse6b6tCooldownMessages.set(true);
        ignorePlayerChatForFeedbackParser.set(true);
        feedbackMessageRegex.set(DEFAULT_FEEDBACK_MESSAGE_REGEX);
        fallbackHomeWhenTpBlocked.set(true);
        requireTargetOnlineBeforeTp.set(true);
        targetOfflineRecheckTicks.set(60);
        targetOfflineNoticeIntervalSeconds.set(20);
        returnHomeWhenTargetOfflineAfterTp.set(true);

        returnStrategy.set(ReturnStrategy.KILL);
        debug.set(true);
        stopIfTargetNotInRange.set(true);
        stopAfterSuccess.set(true);
        enableAutoEatOnStart.set(true);
        applyAutoEatPresetOnStart.set(true);

        enableMeteorAutoReconnect.set(true);
        enableMeteorAutoRespawn.set(true);
        enableLobbyRecovery.set(true);
        enable6b6tExclusiveRecovery.set(true);
        lobbyDetectTicks.set(80);
        lobbyPortalSearchRadius.set(20);
        lobbyMaxWalkDistance.set(22);
        lobbyPathRetryTicks.set(30);
        reconnectRecoveryTimeoutTicks.set(1200);
        reconnectRecoveryMaxAttempts.set(6);
        reconnectRecoveryBackoffTicks.set(40);
        reconnectStallTicks.set(120);

        enableDangerFailsafe.set(true);
        lowHealthThreshold.set(10.0);
        dangerPlayerRange.set(8);
        dangerCheckIntervalTicks.set(8);
        dangerActionCooldownSeconds.set(20);
        dangerUseKillCommand.set(true);
        notifyRequesterOnDanger.set(true);
        dangerResponse.set(DangerResponse.RETURN);

        enableStateWatchdog.set(true);
        stateWatchdogTicks.set(600);
        watchdogRecoveryMax.set(5);

        autoKitRequestEnabled.set(true);
        autoKitRequestCooldownSeconds.set(30);
        autoKitRequestBusyReplySeconds.set(20);
        remoteRateLimitWindowSeconds.set(20);
        remoteRateLimitMaxCommands.set(8);
        remoteDedupWindowMs.set(1500);
        discordCommandQueueMaxSize.set(120);
        autoSyncDiscordBotEnv.set(true);
        enableDiscordBotWatchdog.set(true);
    }

    public String preset6b6tStatusLine() {
        return "preset6b6t {"
            + " autoMode=" + autoModeEnabled.get()
            + " enforceServer=" + enforce6b6tOnly.get()
            + " serverFilter=" + requiredServerSubstring.get().trim()
            + " return=" + getReturnStrategyValue()
            + " tpaCd=" + customTpaCooldownSeconds.get() + "s"
            + " homeCd=" + customHomeCooldownSeconds.get() + "s"
            + " parseFeedback=" + parse6b6tCooldownMessages.get()
            + " feedbackFilter=" + ignorePlayerChatForFeedbackParser.get()
            + " danger=" + enableDangerFailsafe.get()
            + " remoteRate=" + remoteRateLimitMaxCommands.get() + "/" + remoteRateLimitWindowSeconds.get() + "s"
            + " queueMax=" + (discordCommandQueueMaxSize.get() <= 0 ? "unlimited" : discordCommandQueueMaxSize.get())
            + "}";
    }

    public String serverGuardStatusLine() {
        String filter = requiredServerSubstring.get().trim();
        if (filter.isEmpty()) filter = "-";
        String current = currentServerName();
        if (current.isBlank()) current = "-";

        return "serverGuard enforce=" + enforce6b6tOnly.get()
            + " filter=" + filter
            + " current=" + current
            + " allowed=" + isStartAllowedForCurrentServer();
    }

    public String remoteControlLimitsStatusLine() {
        int queueMax = discordCommandQueueMaxSize.get();
        String queueLimit = queueMax <= 0 ? "unlimited" : String.valueOf(queueMax);

        return "remoteLimits window=" + remoteRateLimitWindowSeconds.get() + "s"
            + " max=" + remoteRateLimitMaxCommands.get()
            + " dedup=" + remoteDedupWindowMs.get() + "ms"
            + " queueMax=" + queueLimit;
    }

    public String safetyStatusLine() {
        return "safety danger=" + enableDangerFailsafe.get()
            + " response=" + dangerResponse.get()
            + " hpThreshold=" + String.format(Locale.ROOT, "%.1f", lowHealthThreshold.get())
            + " range=" + dangerPlayerRange.get()
            + " stateWatchdog=" + enableStateWatchdog.get()
            + " discordWatchdog=" + enableDiscordBotWatchdog.get();
    }

    public void setAutoModeValue(boolean value) {
        autoModeEnabled.set(value);
        warnedAutoProfileMissing = false;
        if (value) scheduleAutoStart("auto mode enabled", autoStartDelayTicks.get());
        else clearAutoStartSchedule();
    }

    public boolean getAutoModeValue() {
        return autoModeEnabled.get();
    }

    public void setAutoTargetPlayerValue(String value) {
        autoTargetPlayer.set(value == null ? "" : value.trim());
        warnedAutoProfileMissing = false;
    }

    public String getAutoTargetPlayerValue() {
        return autoTargetPlayer.get();
    }

    public void setAutoKitNameValue(String value) {
        autoKitName.set(value == null ? "" : value.trim());
        warnedAutoProfileMissing = false;
    }

    public String getAutoKitNameValue() {
        return autoKitName.get();
    }

    public void setCustomCooldownsValue(int tpaSeconds, int homeSeconds) {
        customTpaCooldownSeconds.set(Math.max(1, tpaSeconds));
        customHomeCooldownSeconds.set(Math.max(1, homeSeconds));
    }

    public String autoStatusLine() {
        String server = currentServerName();
        if (server.isBlank()) server = "-";

        return "enabled=" + autoModeEnabled.get()
            + " startOnJoin=" + autoStartOnJoin.get()
            + " target=" + autoTargetPlayer.get().trim()
            + " kits=" + autoKitName.get().trim()
            + " return=" + getReturnStrategyValue()
            + " tpaCd=" + configuredTpCooldownMs() / 1000L + "s"
            + " homeCd=" + configuredHomeCooldownMs() / 1000L + "s"
            + " serverOk=" + isStartAllowedForCurrentServer()
            + " waitingServerMatch=" + isWaitingServerMatchForAutoStart()
            + " server=" + server
            + " pendingStart=" + (autoStartTicksLeft >= 0 ? autoStartTicksLeft : "-");
    }

    public String targetStatusLine() {
        String target = targetPlayer == null ? "" : targetPlayer.trim();
        if (target.isEmpty()) return "target=unset";

        boolean online = isTargetLikelyOnline();
        PlayerEntity loaded = findTargetPlayer();
        if (loaded != null && mc.player != null) {
            double dist = mc.player.distanceTo(loaded);
            return "target=" + target + " online=" + online + " loaded=true distance=" + String.format(Locale.ROOT, "%.2f", dist) + "m";
        }

        return "target=" + target + " online=" + online + " loaded=false";
    }

    public String retryStatusLine() {
        return "retryErrors=" + consecutiveErrorCount
            + " lastError=" + (lastErrorReason.isBlank() ? "-" : abbreviateForLog(lastErrorReason, 60))
            + " backoff=" + adaptiveAutoRetryBackoff.get()
            + " baseDelay=" + autoRetryDelayTicks.get() + "t"
            + " maxDelay=" + autoRetryMaxDelayTicks.get() + "t"
            + " breakerThreshold=" + autoRetryCircuitBreakerThreshold.get()
            + " breakerCooldown=" + autoRetryCircuitBreakerCooldownTicks.get() + "t"
            + " breakerLeft=" + circuitBreakerRemainingSeconds() + "s";
    }

    public String autoKitRequestStatusLine() {
        String defaultKit = autoKitRequestDefaultKit.get().trim();
        if (defaultKit.isEmpty()) defaultKit = autoKitName.get().trim();
        if (defaultKit.isEmpty()) defaultKit = "-";

        return "enabled=" + autoKitRequestEnabled.get()
            + " defaultKit=" + defaultKit
            + " cooldown=" + autoKitRequestCooldownSeconds.get() + "s"
            + " busyReplyInterval=" + autoKitRequestBusyReplySeconds.get() + "s";
    }

    public String feedbackParserStatusLine() {
        String regex = feedbackMessageRegex.get().trim();
        if (regex.isEmpty()) regex = "off";

        return "enabled=" + parse6b6tCooldownMessages.get()
            + " ignorePlayerChat=" + ignorePlayerChatForFeedbackParser.get()
            + " regex=" + abbreviateForLog(regex, 90);
    }

    public String discordBotEnvStatusLine() {
        Path dir = resolveDiscordBotDirectory();
        boolean dirConfigured = dir != null;
        boolean dirExists = dirConfigured && Files.isDirectory(dir);
        boolean envExists = dirExists && Files.isRegularFile(dir.resolve(".env"));

        String guild = normalizeDiscordBotEnvValue(discordBotGuildId.get());
        if (guild.isEmpty()) guild = "-";

        return "discordEnv autoSync=" + autoSyncDiscordBotEnv.get()
            + " dirConfigured=" + dirConfigured
            + " dirExists=" + dirExists
            + " envExists=" + envExists
            + " endpointPort=" + discordBridgePort.get()
            + " tokenSet=" + !normalizeDiscordBotEnvValue(discordBotToken.get()).isEmpty()
            + " clientIdSet=" + !normalizeDiscordBotEnvValue(discordBotClientId.get()).isEmpty()
            + " sharedTokenSet=" + !normalizeDiscordBotEnvValue(discordControlToken.get()).isEmpty()
            + " guildId=" + guild
            + " allowUsers=" + sanitizeDiscordBotEnvList(discordBotAllowedUserIds.get()).size()
            + " allowRoles=" + sanitizeDiscordBotEnvList(discordBotAllowedRoleIds.get()).size();
    }

    public String discordStatusLine() {
        pruneDiscordBotRestartHistory(System.currentTimeMillis());
        boolean alive = discordBotProcess != null && discordBotProcess.isAlive();
        String pid = alive ? String.valueOf(discordBotProcess.pid()) : "-";
        int queueMax = discordCommandQueueMaxSize.get();
        String queueLimit = queueMax <= 0 ? "unlimited" : String.valueOf(queueMax);

        return "bridgeEnabled=" + enableDiscordControl.get()
            + " autoStartBot=" + autoStartDiscordBot.get()
            + " botAlive=" + alive
            + " pid=" + pid
            + " watchdog=" + enableDiscordBotWatchdog.get()
            + " wdInterval=" + discordBotWatchdogIntervalTicks.get() + "t"
            + " envSync=" + autoSyncDiscordBotEnv.get()
            + " botTokenSet=" + !normalizeDiscordBotEnvValue(discordBotToken.get()).isEmpty()
            + " botClientIdSet=" + !normalizeDiscordBotEnvValue(discordBotClientId.get()).isEmpty()
            + " queue=" + discordCommandQueue.size() + "/" + queueLimit
            + " restartBackoffLeft=" + discordBotRestartCooldownTicksLeft + "t"
            + " restarts1h=" + discordBotRestartHistoryMs.size()
            + "/" + (discordBotMaxRestartsPerHour.get() <= 0 ? "unlimited" : discordBotMaxRestartsPerHour.get());
    }

    public boolean addWhitelistPlayer(String player) {
        if (containsWhitelistPlayer(player)) return false;
        List<String> values = new ArrayList<>(msgWhitelist.get());
        values.add(player);
        msgWhitelist.set(values);
        return true;
    }

    public boolean removeWhitelistPlayer(String player) {
        List<String> values = new ArrayList<>(msgWhitelist.get());
        boolean removed = values.removeIf(name -> name.equalsIgnoreCase(player));
        if (removed) msgWhitelist.set(values);
        return removed;
    }

    public List<String> getWhitelistPlayers() {
        return new ArrayList<>(msgWhitelist.get());
    }

    public String executeRemoteControl(String sender, String commandBody) {
        if (!enableMsgControl.get()) return null;
        if (!containsWhitelistPlayer(sender)) return null;

        String args = normalizeRemoteArgs(commandBody);
        if (args == null) return null;
        String effectiveArgs = args.isEmpty() ? "status" : args;

        if (!isRemoteRateBypassCommand(effectiveArgs)) {
            RemoteCommandGateResult gate = checkAndRegisterRemoteCommand(sender, effectiveArgs);
            if (!gate.allowed()) return gate.message();
        }

        if (args.isEmpty()) return statusLine();

        return handleRawCommand(args, true, sender);
    }

    public DiscordBridgeReply handleDiscordBridgeCommand(String token, String sender, String commandBody) {
        if (!enableDiscordControl.get()) return new DiscordBridgeReply(503, false, "discord control disabled");

        String expectedToken = discordControlToken.get().trim();
        if (expectedToken.isEmpty()) return new DiscordBridgeReply(503, false, "discord-control-token is empty");

        String providedToken = token == null ? "" : token.trim();
        if (!expectedToken.equals(providedToken)) return new DiscordBridgeReply(401, false, "unauthorized");

        String effectiveSender = sender == null ? "" : sender.trim();
        if (effectiveSender.isEmpty()) effectiveSender = "discord";
        if (!isDiscordSenderAllowed(effectiveSender)) return new DiscordBridgeReply(403, false, "sender not allowed");

        String args = normalizeRemoteArgs(commandBody);
        if (args == null) return new DiscordBridgeReply(400, false, "unsupported command");
        String effectiveArgs = args.isEmpty() ? "status" : args;

        if (!isRemoteRateBypassCommand(effectiveArgs)) {
            RemoteCommandGateResult gate = checkAndRegisterRemoteCommand(effectiveSender, effectiveArgs);
            if (!gate.allowed()) return new DiscordBridgeReply(429, false, gate.message());
        }

        if (args.isEmpty()) return new DiscordBridgeReply(200, true, statusLine());

        int queueMax = Math.max(0, discordCommandQueueMaxSize.get());
        if (queueMax > 0 && discordCommandQueue.size() >= queueMax) {
            return new DiscordBridgeReply(503, false, "discord command queue is full");
        }

        CompletableFuture<String> future = new CompletableFuture<>();
        discordCommandQueue.offer(new QueuedDiscordCommand(effectiveSender, args, future));

        try {
            String result = future.get(6, TimeUnit.SECONDS);
            if (result == null || result.isBlank()) result = "ok";
            return new DiscordBridgeReply(200, true, result);
        } catch (TimeoutException e) {
            return new DiscordBridgeReply(202, true, "queued");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new DiscordBridgeReply(500, false, "interrupted");
        } catch (Exception e) {
            SixB6tKitBotAddon.LOG.warn("Discord bridge command failed", e);
            return new DiscordBridgeReply(500, false, "internal error");
        }
    }

    public String handleRawCommand(String raw, boolean remote, String sender) {
        String[] split = raw.trim().split("\\s+");
        if (split.length == 0 || split[0].isEmpty()) return "empty";

        String sub = split[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "start" -> {
                if (split.length < 3) return "usage: start <player> <kitName|kitName2|...>";
                if (!isStartAllowedForCurrentServer()) return "blocked: server filter mismatch (" + requiredServerSubstring.get().trim() + ")";
                String player = split[1];
                String kit = raw.substring(raw.indexOf(player) + player.length()).trim();
                start(player, kit, remote ? sender : null);
                return running ? "started" : "not started";
            }
            case "stop" -> {
                stop(remote ? "remote stop by " + sender : "local stop");
                return "stopped";
            }
            case "panic" -> {
                if (!running) return "panic ignored: not running";
                emergencyReturn("manual panic by " + (remote ? sender : "local"), true);
                return "panic -> emergency return";
            }
            case "status" -> {
                return statusLine();
            }
            case "targetstatus" -> {
                return targetStatusLine();
            }
            case "retrystatus" -> {
                return retryStatusLine();
            }
            case "retryreset" -> {
                clearRetryState("manual command");
                return retryStatusLine();
            }
            case "discordstatus" -> {
                return discordStatusLine();
            }
            case "discordenv" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return discordBotEnvStatusLine();
                if ("sync".equalsIgnoreCase(split[1])) {
                    String sync = syncDiscordBotEnvFile(true);
                    if (sync.startsWith("ok:")) return discordBotEnvStatusLine();
                    return sync;
                }
                return "usage: discordenv <status|sync>";
            }
            case "discordrestart" -> {
                return restartDiscordBotNow(remote ? "remote command by " + sender : "local command");
            }
            case "discordrefresh" -> {
                return refreshDiscordBotNow(remote ? "remote command by " + sender : "local command");
            }
            case "events" -> {
                if (split.length >= 2) {
                    String arg = split[1].toLowerCase(Locale.ROOT);
                    if ("clear".equals(arg) || "reset".equals(arg)) {
                        eventLog.clear();
                        return "events cleared";
                    }
                    try {
                        int limit = Integer.parseInt(split[1]);
                        return eventsSnapshot(Math.max(1, limit));
                    } catch (NumberFormatException ignored) {
                        return "usage: events [n|clear]";
                    }
                }
                return eventsSnapshot(12);
            }
            case "eventsclear" -> {
                eventLog.clear();
                return "events cleared";
            }
            case "ratestatus" -> {
                String senderFilter = remote ? sender : "";
                if (split.length >= 2) senderFilter = raw.substring(sub.length()).trim();
                return remoteRateStatusLine(senderFilter);
            }
            case "ratereset" -> {
                if (split.length >= 2) {
                    String senderFilter = raw.substring(sub.length()).trim();
                    if (senderFilter.isEmpty()) return "usage: ratereset [sender]";

                    boolean cleared = clearRemoteRateStateForSender(senderFilter);
                    return cleared ? "rate state cleared for " + senderFilter : "rate state not found for " + senderFilter;
                }

                clearRemoteRateState();
                return "rate state cleared";
            }
            case "stats" -> {
                if (split.length >= 2 && "reset".equalsIgnoreCase(split[1])) {
                    resetStats();
                    return "stats reset";
                }
                return statsLine();
            }
            case "setradius" -> {
                if (split.length < 2) return "usage: setradius <n>";
                try {
                    int v = Integer.parseInt(split[1]);
                    setRadiusValue(v);
                    return "radius=" + radius.get();
                } catch (NumberFormatException ignored) {
                    return "invalid number";
                }
            }
            case "setdroprange" -> {
                if (split.length < 2) return "usage: setdroprange <n>";
                try {
                    double v = Double.parseDouble(split[1]);
                    setDropRangeValue(v);
                    return "dropRange=" + dropRange.get();
                } catch (NumberFormatException ignored) {
                    return "invalid number";
                }
            }
            case "settp" -> {
                String value = raw.substring(sub.length()).trim();
                if (value.isEmpty()) return "usage: settp <template>";
                setTpTemplateValue(value);
                return "tpTemplate updated";
            }
            case "setstashhome" -> {
                String value = raw.substring(sub.length()).trim();
                if (value.isEmpty()) return "usage: setstashhome <nameOrCommand>";
                setHomeCommandValue(value);
                return "homeCommand=" + homeCommand.get();
            }
            case "setreturnmode" -> {
                String value = raw.substring(sub.length()).trim();
                if (value.isEmpty()) return "usage: setreturnmode <kill|home>";
                setReturnStrategyValue(value);
                return "returnMode=" + getReturnStrategyValue();
            }
            case "setconfirm" -> {
                String value = raw.substring(sub.length()).trim();
                if (value.isEmpty()) return "usage: setconfirm <regexOrPreset>";
                setConfirmRegexValue(value);
                return "confirmRegex updated";
            }
            case "debug" -> {
                if (split.length < 2) return "usage: debug <on|off>";
                setDebugValue(isOn(split[1]));
                return "debug=" + debug.get();
            }
            case "stopaftersuccess" -> {
                if (split.length < 2) return "usage: stopaftersuccess <on|off>";
                setStopAfterSuccessValue(isOn(split[1]));
                return "stopAfterSuccess=" + stopAfterSuccess.get();
            }
            case "msgcontrol" -> {
                if (split.length < 2) return "usage: msgcontrol <on|off>";
                setMsgControlValue(isOn(split[1]));
                return "msgControl=" + enableMsgControl.get();
            }
            case "feedbackparser" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return feedbackParserStatusLine();
                if (split.length < 2) return "usage: feedbackparser <on|off|status>";
                setFeedbackParserEnabledValue(isOn(split[1]));
                return feedbackParserStatusLine();
            }
            case "feedbackchatfilter" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return feedbackParserStatusLine();
                if (split.length < 2) return "usage: feedbackchatfilter <on|off|status>";
                setIgnorePlayerChatForFeedbackParserValue(isOn(split[1]));
                return feedbackParserStatusLine();
            }
            case "feedbackregex" -> {
                String value = raw.substring(sub.length()).trim();
                if (value.isEmpty() || "status".equalsIgnoreCase(value)) return feedbackParserStatusLine();
                setFeedbackMessageRegexValue(value);
                return feedbackParserStatusLine();
            }
            case "discordqueue" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return discordStatusLine();
                try {
                    int max = Integer.parseInt(split[1]);
                    setDiscordCommandQueueMaxSizeValue(max);
                    return discordStatusLine();
                } catch (NumberFormatException ignored) {
                    return "usage: discordqueue <max|status>";
                }
            }
            case "setserverenforce" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return serverGuardStatusLine();
                setEnforce6b6tOnlyValue(isOn(split[1]));
                return serverGuardStatusLine();
            }
            case "setserverfilter" -> {
                String value = raw.substring(sub.length()).trim();
                if (value.isEmpty() || "status".equalsIgnoreCase(value)) return serverGuardStatusLine();

                if ("off".equalsIgnoreCase(value) || "disable".equalsIgnoreCase(value)) {
                    setRequiredServerSubstringValue("");
                    setEnforce6b6tOnlyValue(false);
                } else {
                    setRequiredServerSubstringValue(value);
                }
                return serverGuardStatusLine();
            }
            case "setratelimit" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return remoteControlLimitsStatusLine();
                if (split.length < 3) return "usage: setratelimit <windowSeconds> <maxCommands>|status";
                try {
                    int windowSeconds = Integer.parseInt(split[1]);
                    int maxCommands = Integer.parseInt(split[2]);
                    setRemoteRateLimitValue(windowSeconds, maxCommands);
                    clearRemoteRateState();
                    return remoteControlLimitsStatusLine();
                } catch (NumberFormatException ignored) {
                    return "invalid number";
                }
            }
            case "setdedup" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return remoteControlLimitsStatusLine();
                try {
                    int dedupMs = Integer.parseInt(split[1]);
                    setRemoteDedupWindowMsValue(dedupMs);
                    clearRemoteRateState();
                    return remoteControlLimitsStatusLine();
                } catch (NumberFormatException ignored) {
                    return "usage: setdedup <milliseconds|status>";
                }
            }
            case "setdanger" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return safetyStatusLine();
                setDangerFailsafeEnabledValue(isOn(split[1]));
                return safetyStatusLine();
            }
            case "setdiscordwatchdog" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return discordStatusLine();
                setDiscordBotWatchdogEnabledValue(isOn(split[1]));
                return discordStatusLine();
            }
            case "preset6b6t" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return preset6b6tStatusLine();
                String mode = split[1].toLowerCase(Locale.ROOT);
                if ("competitive".equals(mode) || "apply".equals(mode) || "on".equals(mode)) {
                    apply6b6tCompetitivePreset();
                    return "preset6b6t competitive applied -> " + preset6b6tStatusLine();
                }
                return "usage: preset6b6t <status|competitive>";
            }
            case "autokitrequest" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return autoKitRequestStatusLine();
                if (split.length < 2) return "usage: autokitrequest <on|off|status>";
                setAutoKitRequestValue(isOn(split[1]));
                return autoKitRequestStatusLine();
            }
            case "autokitdefault" -> {
                String value = raw.substring(sub.length()).trim();
                if (value.isEmpty()) return "usage: autokitdefault <kitName|use-auto>";
                if ("use-auto".equalsIgnoreCase(value) || "auto".equalsIgnoreCase(value)) value = "";
                setAutoKitRequestDefaultKitValue(value);
                return autoKitRequestStatusLine();
            }
            case "autokitcooldown" -> {
                if (split.length < 2) return "usage: autokitcooldown <seconds>";
                try {
                    int seconds = Integer.parseInt(split[1]);
                    setAutoKitRequestCooldownSecondsValue(seconds);
                    return autoKitRequestStatusLine();
                } catch (NumberFormatException ignored) {
                    return "invalid number";
                }
            }
            case "setautotarget" -> {
                String value = raw.substring(sub.length()).trim();
                if (value.isEmpty()) return "usage: setautotarget <player>";
                setAutoTargetPlayerValue(value);
                return "autoTarget=" + autoTargetPlayer.get().trim();
            }
            case "setautokit" -> {
                String value = raw.substring(sub.length()).trim();
                if (value.isEmpty()) return "usage: setautokit <kitName|kitName2|...>";
                setAutoKitNameValue(value);
                return "autoKit=" + autoKitName.get().trim();
            }
            case "setcooldowns" -> {
                if (split.length < 3) return "usage: setcooldowns <tpaSeconds> <homeSeconds>";
                try {
                    int tpaSeconds = Integer.parseInt(split[1]);
                    int homeSeconds = Integer.parseInt(split[2]);
                    setCustomCooldownsValue(tpaSeconds, homeSeconds);
                    return "customCooldowns tpa=" + customTpaCooldownSeconds.get() + "s home=" + customHomeCooldownSeconds.get() + "s";
                } catch (NumberFormatException ignored) {
                    return "invalid number";
                }
            }
            case "cooldownstatus" -> {
                long now = System.currentTimeMillis();
                long tpLeft = Math.max(0L, nextTpAllowedAtMs - now) / 1000L;
                long homeLeft = Math.max(0L, nextHomeAllowedAtMs - now) / 1000L;
                long reqLeft = Math.max(0L, tpaRequestExpiresAtMs - now) / 1000L;
                return "cooldowns tpLeft=" + tpLeft + "s homeLeft=" + homeLeft + "s tpaRequestLeft=" + reqLeft + "s";
            }
            case "auto" -> {
                if (split.length == 1 || "status".equalsIgnoreCase(split[1])) return autoStatusLine();

                String mode = split[1].toLowerCase(Locale.ROOT);
                if ("on".equals(mode)) {
                    setAutoModeValue(true);
                    return autoStatusLine();
                }

                if ("off".equals(mode)) {
                    setAutoModeValue(false);
                    return autoStatusLine();
                }

                if ("start".equals(mode) || "now".equals(mode)) {
                    if (!autoModeEnabled.get()) return "auto mode is disabled";
                    if (!hasAutoProfile()) return "auto profile missing: setautotarget + setautokit";
                    scheduleAutoStart("manual auto start", 0);
                    return "auto start scheduled";
                }

                return "usage: auto <status|on|off|start>";
            }
            case "whitelist" -> {
                if (split.length < 2) return "usage: whitelist <add|remove|list> [player]";
                String mode = split[1].toLowerCase(Locale.ROOT);
                if ("list".equals(mode)) return "whitelist=" + String.join(", ", msgWhitelist.get());
                if (split.length < 3) return "usage: whitelist " + mode + " <player>";
                if ("add".equals(mode)) return addWhitelistPlayer(split[2]) ? "added" : "already present";
                if ("remove".equals(mode)) return removeWhitelistPlayer(split[2]) ? "removed" : "not found";
                return "unknown whitelist action";
            }
            default -> {
                return "unknown subcommand";
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onGameLeft(GameLeftEvent event) {
        if (!running) return;

        deactivatingForDisconnect = true;
        if (!reconnectResumePending && !reconnectRecoveryActive) stateBeforeDisconnect = state;

        reconnectResumePending = true;
        reconnectRecoveryActive = false;
        waitingForMainServerWelcome = false;
        reconnectTicks = 0;
        lobbyPathRetryLeft = 0;
        lobbyPortalGoal = null;
        reconnectRecoveryAttempts = 0;
        reconnectBackoffTicksLeft = 0;
        reconnectLastPos = null;
        reconnectNoMoveTicks = 0;
        reconnectEvents++;

        PathManagers.get().stop();
        actionLog("reconnect -> disconnected, saved state=" + stateBeforeDisconnect);
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        if (running && reconnectResumePending && !reconnectRecoveryActive) {
            beginReconnectRecovery();
            return;
        }

        if (!running && autoStartOnJoin.get()) {
            scheduleAutoStart("game joined", autoStartDelayTicks.get());
        }
    }

    @EventHandler
    private void onReceiveMessage(ReceiveMessageEvent event) {
        String message = event.getMessage().getString();
        if (message == null || message.isBlank()) return;

        // Ignore module echo messages to prevent self-trigger recursion in chat confirm handling.
        if (isOwnKitBotMessage(message)) return;

        if (enable6b6tExclusiveRecovery.get() && (reconnectRecoveryActive || reconnectResumePending) && isMainServerWelcomeMessage(message)) {
            onMainServerWelcome();
        }

        if (enable6b6tExclusiveRecovery.get() && reconnectRecoveryActive && looksLikeBaritoneBreakInstruction(message)) {
            handleWrongLobbyPath("baritone requested breaking blocks");
            return;
        }

        if (running && parse6b6tCooldownMessages.get() && shouldProcess6b6tFeedbackMessage(message)) {
            handle6b6tChatFeedback(message);
        }

        if (running && waitingKillConfirmation && state == State.WAIT_HOME_CONFIRM && looksLikeOwnDeathMessage(message)) {
            killDeathObserved = true;
            chatConfirmed = true;
            lastConfirmSource = "kill chat";
        }

        if (running && state == State.WAIT_TP_CONFIRM && matchesConfirmRegex(message)) {
            chatConfirmed = true;
            lastConfirmSource = "chat";
            debugLog("confirm by chat: " + abbreviateForLog(message, 140));
        }

        if (running && state == State.WAIT_HOME_CONFIRM && !waitingKillConfirmation && matchesConfirmRegex(message)) {
            chatConfirmed = true;
            lastConfirmSource = "chat";
            debugLog("home confirm by chat: " + abbreviateForLog(message, 140));
        }

        if (!enableMsgControl.get()) return;
        Msg msg = parsePrivateMessage(message);
        if (msg == null) return;

        if (!containsWhitelistPlayer(msg.sender())) {
            debugLog("ignored msg from non-whitelisted player=" + msg.sender());
            return;
        }

        if (tryHandleAutoKitRequest(msg)) return;

        String result = executeRemoteControl(msg.sender(), msg.body());
        if (result == null) return;

        infoLog("remote command by " + msg.sender() + " -> " + result);
        sendRemoteReply(msg.sender(), result);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        syncDiscordBridgeServer();
        tickDiscordBotWatchdog();
        if (!Utils.canUpdate()) return;
        tickDiscordCommands();
        tickDelays();
        tickAutoStartScheduler();

        if (reconnectRecoveryActive) {
            tickReconnectRecovery();
            return;
        }

        tickDangerFailsafe();

        if (!running || state == State.IDLE || state == State.ERROR_STOPPED) return;
        stateTicks++;
        tickStateWatchdog();
        if (!running || state == State.IDLE || state == State.ERROR_STOPPED) return;

        switch (state) {
            case FIND_CONTAINER -> tickFindContainer();
            case OPEN_CONTAINER -> tickOpenContainer();
            case LOOT_KIT -> tickLootKit();
            case EQUIP -> tickEquip();
            case SEND_TP -> tickSendTp();
            case WAIT_TP_CONFIRM -> tickWaitTpConfirm();
            case WAIT_TARGET_IN_RANGE -> tickWaitTargetInRange();
            case DROP_KIT -> tickDropKit();
            case SEND_HOME -> tickSendHome();
            case WAIT_HOME_CONFIRM -> tickWaitHomeConfirm();
            case COOLDOWN -> tickCooldown();
            default -> {
            }
        }
    }

    private void tickDiscordCommands() {
        QueuedDiscordCommand queued;
        while ((queued = discordCommandQueue.poll()) != null) {
            try {
                String result = handleRawCommand(queued.command(), true, queued.sender());
                if (result == null || result.isBlank()) result = "ok";
                queued.future().complete(result);
                infoLog("discord command by " + queued.sender() + " -> " + result);
            } catch (Exception e) {
                SixB6tKitBotAddon.LOG.warn("Discord command execution error", e);
                queued.future().complete("error: " + e.getClass().getSimpleName());
            }
        }
    }

    private void syncDiscordBridgeServer() {
        try {
            discordBridgeServer.sync(enableDiscordControl.get(), discordBridgePort.get());
        } catch (Exception e) {
            SixB6tKitBotAddon.LOG.error("Discord bridge could not start on port {}", discordBridgePort.get(), e);
            enableDiscordControl.set(false);
            discordBridgeServer.stop();
        }
    }

    private void ensureDiscordBotStarted() {
        ensureDiscordBotStarted(false);
    }

    private void ensureDiscordBotStarted(boolean manual) {
        if (!manual && !autoStartDiscordBot.get()) return;
        if (discordBotProcess != null && discordBotProcess.isAlive()) return;

        Path dir = resolveDiscordBotDirectory();
        if (dir == null) {
            warningLog("discord bot autostart -> directory is empty");
            return;
        }

        if (!Files.isDirectory(dir)) {
            warningLog("discord bot autostart -> directory not found: " + dir);
            return;
        }

        String envSyncResult = syncDiscordBotEnvFile(false);
        if (envSyncResult.startsWith("error:")) {
            warningLog("discord bot env sync -> " + envSyncResult.substring("error:".length()).trim());
        }

        String command = discordBotStartCommand.get().trim();
        if (command.isEmpty()) command = "npm start";

        Path logPath = dir.resolve("kitbot-discord-bot.log");
        ProcessBuilder builder = new ProcessBuilder("sh", "-lc", command);
        builder.directory(dir.toFile());
        builder.redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.appendTo(logPath.toFile()));

        try {
            discordBotProcess = builder.start();
            infoLog("discord bot autostart -> started pid=" + discordBotProcess.pid() + " dir=" + dir);
        } catch (IOException e) {
            errorLog("discord bot autostart failed: " + e.getClass().getSimpleName());
            SixB6tKitBotAddon.LOG.warn("Failed to start discord bot process. dir={} cmd={}", dir, command, e);
        }
    }

    private Path resolveDiscordBotDirectory() {
        String dirValue = discordBotDirectory.get().trim();
        if (dirValue.isEmpty()) return null;

        Path dir = Path.of(dirValue);
        if (!dir.isAbsolute()) dir = Path.of(System.getProperty("user.dir")).resolve(dir).normalize();
        return dir;
    }

    private String syncDiscordBotEnvFile(boolean force) {
        if (!force && !autoSyncDiscordBotEnv.get()) return "skip: disabled";

        Path dir = resolveDiscordBotDirectory();
        if (dir == null) return "error: directory is empty";
        if (!Files.isDirectory(dir)) return "error: directory not found";

        Path envPath = dir.resolve(".env");
        String endpoint = "http://127.0.0.1:" + discordBridgePort.get() + "/kitbot/command";

        String content = "# Auto-generated by KitBot addon. Manual edits may be overwritten.\n"
            + "DISCORD_TOKEN=" + toDotEnvValue(normalizeDiscordBotEnvValue(discordBotToken.get())) + "\n"
            + "DISCORD_CLIENT_ID=" + toDotEnvValue(normalizeDiscordBotEnvValue(discordBotClientId.get())) + "\n"
            + "KITBOT_SHARED_TOKEN=" + toDotEnvValue(normalizeDiscordBotEnvValue(discordControlToken.get())) + "\n"
            + "DISCORD_GUILD_ID=" + toDotEnvValue(normalizeDiscordBotEnvValue(discordBotGuildId.get())) + "\n"
            + "KITBOT_ENDPOINT=" + toDotEnvValue(endpoint) + "\n"
            + "ALLOWED_USER_IDS=" + toDotEnvValue(String.join(",", sanitizeDiscordBotEnvList(discordBotAllowedUserIds.get()))) + "\n"
            + "ALLOWED_ROLE_IDS=" + toDotEnvValue(String.join(",", sanitizeDiscordBotEnvList(discordBotAllowedRoleIds.get()))) + "\n";

        try {
            Files.writeString(envPath, content, StandardCharsets.UTF_8);
            return "ok: synced";
        } catch (IOException e) {
            SixB6tKitBotAddon.LOG.warn("Failed to sync discord-bot .env file at {}", envPath, e);
            return "error: write failed (" + e.getClass().getSimpleName() + ")";
        }
    }

    private String refreshDiscordBotNow(String reason) {
        String syncResult = syncDiscordBotEnvFile(true);
        String restartResult = restartDiscordBotNow(reason);
        return "discord refresh -> " + syncResult + " | " + restartResult;
    }

    private String normalizeDiscordBotEnvValue(String value) {
        if (value == null) return "";
        return value.replace("\r", "").replace("\n", "").trim();
    }

    private List<String> sanitizeDiscordBotEnvList(List<String> values) {
        List<String> out = new ArrayList<>();
        if (values == null) return out;

        for (String value : values) {
            if (value == null) continue;

            String normalized = normalizeDiscordBotEnvValue(value);
            if (normalized.isEmpty()) continue;

            for (String part : normalized.split(",")) {
                String token = normalizeDiscordBotEnvValue(part);
                if (token.isEmpty()) continue;
                if (!out.contains(token)) out.add(token);
            }
        }

        return out;
    }

    private String toDotEnvValue(String value) {
        String normalized = normalizeDiscordBotEnvValue(value);
        if (normalized.isEmpty()) return "";

        boolean needsQuotes = normalized.contains(" ")
            || normalized.contains("#")
            || normalized.contains("\"")
            || normalized.contains("=");
        if (!needsQuotes) return normalized;

        return "\"" + normalized.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private void stopDiscordBotIfNeeded(String reason) {
        if (!stopDiscordBotOnDeactivate.get()) return;
        stopDiscordBotProcess(reason);
    }

    private void stopDiscordBotProcess(String reason) {
        Process process = discordBotProcess;
        if (process == null) return;
        discordBotProcess = null;

        if (!process.isAlive()) return;

        process.destroy();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly();
            infoLog("discord bot -> stopped (" + reason + ")");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    private void pruneDiscordBotRestartHistory(long nowMs) {
        long cutoff = nowMs - TimeUnit.HOURS.toMillis(1);
        discordBotRestartHistoryMs.removeIf(ts -> ts < cutoff);
    }

    private String restartDiscordBotNow(String reason) {
        stopDiscordBotProcess("manual restart");
        ensureDiscordBotStarted(true);
        if (discordBotProcess != null && discordBotProcess.isAlive()) {
            long now = System.currentTimeMillis();
            pruneDiscordBotRestartHistory(now);
            discordBotRestartHistoryMs.add(now);
            discordBotRestartCooldownTicksLeft = Math.max(20, discordBotRestartBackoffTicks.get());
            return "discord bot restarted pid=" + discordBotProcess.pid() + " (" + reason + ")";
        }

        return "discord bot restart failed";
    }

    private String eventsSnapshot(int requestedLimit) {
        if (eventLog.isEmpty()) return "events empty";

        int maxLimit = Math.max(1, Math.min(eventLogSize.get(), requestedLimit));
        StringBuilder sb = new StringBuilder();
        long now = System.currentTimeMillis();
        int count = 0;

        for (Iterator<EventEntry> it = eventLog.descendingIterator(); it.hasNext() && count < maxLimit; ) {
            EventEntry entry = it.next();
            long ageSec = Math.max(0L, (now - entry.timeMs()) / 1000L);

            if (count > 0) sb.append('\n');
            sb.append('#').append(count + 1)
                .append(" [").append(entry.level()).append("]")
                .append(" -").append(ageSec).append("s ")
                .append(entry.message());
            count++;
        }

        sb.append("\nshown=").append(count).append('/').append(eventLog.size());
        return sb.toString();
    }

    private void recordEvent(String level, String message) {
        if (message == null || message.isBlank()) return;
        if ("DEBUG".equals(level) && !eventLogIncludeDebug.get()) return;

        String oneLine = message.replace('\n', ' ').replace('\r', ' ').trim();
        if (oneLine.isEmpty()) return;
        if (oneLine.length() > 220) oneLine = oneLine.substring(0, 217) + "...";

        int cap = Math.max(10, eventLogSize.get());
        while (eventLog.size() >= cap) {
            eventLog.removeFirst();
        }

        eventLog.addLast(new EventEntry(System.currentTimeMillis(), level, oneLine));
    }

    private void tickDiscordBotWatchdog() {
        if (!enableDiscordBotWatchdog.get()) {
            discordBotWatchdogTicksLeft = 0;
            discordBotRestartCooldownTicksLeft = 0;
            return;
        }

        if (!autoStartDiscordBot.get() || !enableDiscordControl.get()) {
            discordBotWatchdogTicksLeft = 0;
            discordBotRestartCooldownTicksLeft = 0;
            return;
        }

        if (discordBotProcess != null && discordBotProcess.isAlive()) {
            discordBotWatchdogTicksLeft = Math.max(1, discordBotWatchdogIntervalTicks.get());
            return;
        }

        if (discordBotRestartCooldownTicksLeft > 0) {
            discordBotRestartCooldownTicksLeft--;
            return;
        }

        if (discordBotWatchdogTicksLeft > 0) {
            discordBotWatchdogTicksLeft--;
            return;
        }

        long now = System.currentTimeMillis();
        discordBotWatchdogTicksLeft = Math.max(1, discordBotWatchdogIntervalTicks.get());
        pruneDiscordBotRestartHistory(now);

        int maxRestarts = discordBotMaxRestartsPerHour.get();
        if (maxRestarts > 0 && discordBotRestartHistoryMs.size() >= maxRestarts) {
            warningLog("discord bot watchdog -> restart limit reached (" + maxRestarts + "/hour)");
            discordBotRestartCooldownTicksLeft = Math.max(discordBotRestartBackoffTicks.get(), discordBotWatchdogIntervalTicks.get());
            return;
        }

        long previousPid = discordBotProcess != null ? discordBotProcess.pid() : -1;
        ensureDiscordBotStarted(false);
        if (discordBotProcess != null && discordBotProcess.isAlive() && discordBotProcess.pid() != previousPid) {
            discordBotRestartHistoryMs.add(now);
            discordBotRestartCooldownTicksLeft = Math.max(20, discordBotRestartBackoffTicks.get());
            warningLog("discord bot watchdog -> restarted pid=" + discordBotProcess.pid());
        }
    }

    private void failPendingDiscordCommands(String reason) {
        QueuedDiscordCommand queued;
        while ((queued = discordCommandQueue.poll()) != null) {
            queued.future().complete("error: " + reason);
        }
    }

    private void scheduleAutoStart(String reason, int delayTicks) {
        if (!autoModeEnabled.get()) return;
        if (!hasAutoProfile()) return;

        autoStartTicksLeft = Math.max(0, delayTicks);
        autoStartReason = reason == null ? "auto" : reason;
        lastServerMismatchNoticeAtMs = 0;
    }

    private void clearAutoStartSchedule() {
        autoStartTicksLeft = -1;
        autoStartReason = "";
        lastServerMismatchNoticeAtMs = 0;
    }

    private long circuitBreakerRemainingSeconds() {
        long leftMs = circuitBreakerUntilMs - System.currentTimeMillis();
        if (leftMs <= 0) return 0;
        return (leftMs + 999L) / 1000L;
    }

    private void clearRetryState(String reason) {
        boolean hadState = consecutiveErrorCount > 0 || circuitBreakerUntilMs > 0 || !lastErrorReason.isBlank();
        consecutiveErrorCount = 0;
        lastErrorReason = "";
        circuitBreakerUntilMs = 0;
        lastCircuitBreakerNoticeAtMs = 0;
        if (hadState && reason != null && !reason.isBlank()) debugLog("auto-retry -> reset (" + reason + ")");
    }

    private void scheduleAutoRetryAfterError(String reason) {
        if (!autoModeEnabled.get() || !autoRetryAfterError.get() || !hasAutoProfile()) return;

        consecutiveErrorCount++;
        lastErrorReason = reason == null ? "" : reason;

        int baseDelay = Math.max(0, autoRetryDelayTicks.get());
        int maxDelay = Math.max(baseDelay, autoRetryMaxDelayTicks.get());
        int delayTicks;

        if (!adaptiveAutoRetryBackoff.get()) {
            delayTicks = Math.min(baseDelay, maxDelay);
        } else {
            long scaled = Math.max(20, baseDelay);
            int steps = Math.max(0, consecutiveErrorCount - 1);
            for (int i = 0; i < steps; i++) {
                scaled *= 2L;
                if (scaled >= maxDelay) {
                    scaled = maxDelay;
                    break;
                }
            }
            delayTicks = (int) Math.min((long) maxDelay, scaled);
        }

        int threshold = autoRetryCircuitBreakerThreshold.get();
        if (threshold > 0 && consecutiveErrorCount >= threshold) {
            int breakerTicks = Math.max(delayTicks, autoRetryCircuitBreakerCooldownTicks.get());
            circuitBreakerUntilMs = System.currentTimeMillis() + breakerTicks * 50L;
            delayTicks = breakerTicks;
            warningLog("auto -> circuit breaker active after " + consecutiveErrorCount + " errors, pause ~" + Math.max(1, delayTicks / 20) + "s");
            if (!activeRequesterPlayer.isBlank()) {
                sendDirectMessage(activeRequesterPlayer, "KitBot: troppi errori consecutivi (" + consecutiveErrorCount + "), pausa auto ~" + Math.max(1, delayTicks / 20) + "s.");
            }
        }

        scheduleAutoStart("retry after error #" + consecutiveErrorCount, delayTicks);
    }

    private void tickAutoStartScheduler() {
        if (!autoModeEnabled.get()) {
            clearAutoStartSchedule();
            return;
        }

        if (running || reconnectRecoveryActive || reconnectResumePending) {
            clearAutoStartSchedule();
            return;
        }

        long breakerLeftSec = circuitBreakerRemainingSeconds();
        if (breakerLeftSec > 0) {
            long now = System.currentTimeMillis();
            if (now - lastCircuitBreakerNoticeAtMs >= 15_000L) {
                warningLog("auto -> circuit breaker cooldown " + breakerLeftSec + "s remaining");
                lastCircuitBreakerNoticeAtMs = now;
            }
            if (autoStartTicksLeft > 0) autoStartTicksLeft--;
            return;
        } else if (circuitBreakerUntilMs > 0) {
            circuitBreakerUntilMs = 0;
            lastCircuitBreakerNoticeAtMs = 0;
            infoLog("auto -> circuit breaker released");
        }

        if (!hasAutoProfile()) {
            if (!warnedAutoProfileMissing) {
                warningLog("auto -> profile missing, configure auto-target-player and auto-kit-name");
                warnedAutoProfileMissing = true;
            }
            clearAutoStartSchedule();
            return;
        }

        warnedAutoProfileMissing = false;

        if (autoStartTicksLeft < 0) return;
        if (autoStartTicksLeft > 0) {
            autoStartTicksLeft--;
            return;
        }

        if (!isStartAllowedForCurrentServer()) {
            if (!autoWaitForServerMatch.get()) {
                warningLog("auto -> start paused, server mismatch (required contains '" + requiredServerSubstring.get().trim() + "')");
                clearAutoStartSchedule();
                return;
            }

            long now = System.currentTimeMillis();
            long intervalMs = Math.max(2, autoServerMismatchNoticeIntervalSeconds.get()) * 1000L;
            if (lastServerMismatchNoticeAtMs == 0 || now - lastServerMismatchNoticeAtMs >= intervalMs) {
                warningLog("auto -> waiting server match '" + requiredServerSubstring.get().trim() + "', current=" + currentServerName());
                lastServerMismatchNoticeAtMs = now;
            }
            return;
        }

        lastServerMismatchNoticeAtMs = 0;

        String target = autoTargetPlayer.get().trim();
        String kits = autoKitName.get().trim();
        String reason = autoStartReason.isBlank() ? "auto scheduler" : autoStartReason;
        clearAutoStartSchedule();

        infoLog("auto -> start (" + reason + ") target=" + target + " kits=" + kits);
        start(target, kits);
    }

    private boolean isWaitingServerMatchForAutoStart() {
        return autoStartTicksLeft == 0 && autoWaitForServerMatch.get() && !isStartAllowedForCurrentServer();
    }

    private boolean hasAutoProfile() {
        return !autoTargetPlayer.get().trim().isEmpty() && !autoKitName.get().trim().isEmpty();
    }

    private void tickDangerFailsafe() {
        if (!enableDangerFailsafe.get()) return;
        if (!running) return;
        if (state == State.IDLE || state == State.ERROR_STOPPED) return;
        if (state == State.SEND_HOME || state == State.WAIT_HOME_CONFIRM || state == State.COOLDOWN) return;

        if (dangerCheckTicksLeft > 0) {
            dangerCheckTicksLeft--;
            return;
        }

        dangerCheckTicksLeft = Math.max(1, dangerCheckIntervalTicks.get());

        String reason = detectDangerReason();
        if (reason == null) return;

        long now = System.currentTimeMillis();
        long cooldownMs = Math.max(1, dangerActionCooldownSeconds.get()) * 1000L;
        if (now - lastDangerActionAtMs < cooldownMs) return;

        if (dangerResponse.get() == DangerResponse.STOP) {
            lastDangerActionAtMs = now;
            dangerTriggers++;
            failAndStop("danger failsafe stop: " + reason);
            return;
        }

        emergencyReturn(reason, false);
    }

    private String detectDangerReason() {
        if (mc.player == null || mc.world == null) return null;

        double currentHealth = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        if (currentHealth <= lowHealthThreshold.get()) {
            return "low health " + String.format(Locale.ROOT, "%.1f", currentHealth);
        }

        PlayerEntity threat = findNearbyThreatPlayer();
        if (threat != null) {
            double distance = mc.player.distanceTo(threat);
            return "player nearby " + threat.getName().getString() + " (" + String.format(Locale.ROOT, "%.1f", distance) + "m)";
        }

        return null;
    }

    private PlayerEntity findNearbyThreatPlayer() {
        if (mc.player == null || mc.world == null) return null;

        double maxRange = dangerPlayerRange.get();
        PlayerEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        String target = targetPlayer == null ? "" : targetPlayer.trim();

        for (PlayerEntity other : mc.world.getPlayers()) {
            if (other == null || other == mc.player) continue;
            if (!other.isAlive()) continue;

            String otherName = other.getName().getString();
            if (!target.isEmpty() && otherName.equalsIgnoreCase(target)) continue;

            double distance = mc.player.distanceTo(other);
            if (distance > maxRange) continue;
            if (distance >= bestDistance) continue;

            bestDistance = distance;
            best = other;
        }

        return best;
    }

    private void emergencyReturn(String reason, boolean manual) {
        if (!running) return;

        String safeReason = (reason == null || reason.isBlank()) ? "unknown danger" : reason;
        lastDangerActionAtMs = System.currentTimeMillis();
        dangerCheckTicksLeft = Math.max(1, dangerCheckIntervalTicks.get());
        dangerTriggers++;
        dangerReturnActive = true;

        if (state == State.SEND_HOME || state == State.WAIT_HOME_CONFIRM) {
            warningLog("danger -> already returning (" + safeReason + ")");
            return;
        }

        PathManagers.get().stop();
        closeCurrentScreen();
        currentContainerPos = null;
        containerQueue.clear();
        failedOpenContainers.clear();
        retries = 0;
        dropRetries = 0;
        droppedThisTp = 0;
        tpaRequestExpiresAtMs = 0;
        chatConfirmed = false;
        lastConfirmSource = "";
        waitingKillConfirmation = false;
        killDeathObserved = false;
        confirmReferencePos = mc.player != null ? mc.player.getEntityPos() : null;

        boolean useHomeCommand = shouldUseHomeCommandForCurrentReturn();
        String returnCmd = useHomeCommand ? homeCommand.get() : "/kill";

        if (notifyRequesterOnDanger.get() && !activeRequesterPlayer.isBlank()) {
            sendDirectMessage(activeRequesterPlayer, "KitBot emergenza: " + safeReason + ". Rientro con " + returnCmd + ".");
        }

        warningLog("danger -> emergency return (" + safeReason + ") cmd=" + returnCmd);
        transition(State.SEND_HOME, manual ? "panic return: " + safeReason : "danger failsafe: " + safeReason);
    }

    private boolean isStartAllowedForCurrentServer() {
        if (!enforce6b6tOnly.get()) return true;

        String required = requiredServerSubstring.get().trim().toLowerCase(Locale.ROOT);
        if (required.isEmpty()) return true;

        String server = currentServerName().toLowerCase(Locale.ROOT);
        return !server.isEmpty() && server.contains(required);
    }

    private String currentServerName() {
        String worldName = Utils.getWorldName();
        return worldName == null ? "" : worldName.trim();
    }

    private void tickFindContainer() {
        closeCurrentScreen();
        if (hasAllRequiredKitsInInventory()) {
            retries = 0;
            transition(State.EQUIP, "all requested kits ready before TP");
            return;
        }

        if (containerQueue.isEmpty()) {
            if (containersCheckedInPass > 0) {
                if (lootedCount == lootedCountAtPassStart) {
                    noKitPasses++;
                    warningLog("scan -> no matching kit found in pass " + noKitPasses + "/" + retryMax.get());
                    if (noKitPasses > retryMax.get()) {
                        failAndStop("no matching kit found after full scans");
                        return;
                    }
                } else {
                    noKitPasses = 0;
                }

                containersCheckedInPass = 0;
                lootedCountAtPassStart = lootedCount;
                failedOpenContainers.clear();
            }

            fillContainerQueue();
            if (containerQueue.isEmpty()) {
                if (stateTicks > confirmTimeoutTicks.get()) {
                    retries++;
                    stateTicks = 0;
                    warningLog("error -> no containers found in radius=" + radius.get() + " retry=" + retries + "/" + retryMax.get());
                    if (retries > retryMax.get()) {
                        failAndStop("container scan retries exceeded");
                    }
                }
                return;
            }
        }

        currentContainerPos = containerQueue.removeFirst();
        containersCheckedInPass++;
        retries = 0;
        transition(State.OPEN_CONTAINER, "open at " + currentContainerPos.toShortString());
    }

    private void tickOpenContainer() {
        if (currentContainerPos == null) {
            transition(State.FIND_CONTAINER, "missing container pos");
            return;
        }

        if (isContainerScreenOpen()) {
            transition(State.LOOT_KIT, "screen opened");
            return;
        }

        if (stateTicks == 1) {
            openCurrentContainer();
            return;
        }

        int openRetryTicks = Math.max(20, clickDelayTicks.get() * 3 + 8);
        if (stateTicks >= openRetryTicks) {
            retries++;
            if (retries > retryMax.get()) {
                warningLog("error -> failed to open container at " + currentContainerPos.toShortString());
                failedOpenContainers.add(currentContainerPos.toImmutable());
                retries = 0;
                transition(State.FIND_CONTAINER, "open retries exceeded");
                return;
            }
            stateTicks = 0;
            return;
        }
    }

    private void tickLootKit() {
        if (!isContainerScreenOpen()) {
            retries++;
            if (retries > retryMax.get()) {
                retries = 0;
                transition(State.FIND_CONTAINER, "container closed before loot");
            }
            return;
        }

        ScreenHandler handler = mc.player.currentScreenHandler;
        int playerInvStart = SlotUtils.indexToId(SlotUtils.MAIN_START);
        if (playerInvStart <= 0) {
            playerInvStart = Math.max(handler.slots.size() - 36, 0);
        }

        int targetSlot = findKitInContainer(handler, playerInvStart);
        if (targetSlot == -1) {
            closeCurrentScreen();
            transition(State.FIND_CONTAINER, "kit not present in container");
            return;
        }

        if (clickDelayLeft > 0) return;

        Slot slot = handler.getSlot(targetSlot);
        if (!slot.hasStack()) {
            transition(State.FIND_CONTAINER, "target slot empty");
            return;
        }

        lastLootedDisplayName = slot.getStack().getName().getString();
        InvUtils.shiftClick().slotId(targetSlot);
        clickDelayLeft = clickDelayTicks.get();
        lootedCount++;
        noKitPasses = 0;
        actionLog("looted kit=" + lastLootedDisplayName + " from slot=" + targetSlot);

        closeCurrentScreen();
        if (hasAllRequiredKitsInInventory()) transition(State.EQUIP, "all requested kits collected");
        else transition(State.FIND_CONTAINER, "collect remaining kits " + kitProgressSummary());
    }

    private void tickEquip() {
        if (clickDelayLeft > 0) return;

        if (equipBestArmorStep()) {
            clickDelayLeft = clickDelayTicks.get();
            return;
        }

        if (ensureHotbarWeapon(0)) {
            clickDelayLeft = clickDelayTicks.get();
            return;
        }

        if (ensureHotbarFood(1)) {
            clickDelayLeft = clickDelayTicks.get();
            return;
        }

        if (ensureOffhandUtility()) {
            clickDelayLeft = clickDelayTicks.get();
            return;
        }

        transition(State.SEND_TP, "equip finished");
    }

    private void tickSendTp() {
        if (requireTargetOnlineBeforeTp.get() && !isTargetLikelyOnline()) {
            int recheckTicks = Math.max(5, targetOfflineRecheckTicks.get());
            if (stateTicks <= 1 || stateTicks % recheckTicks == 0) {
                handleTargetOfflineBeforeTp();
            }
            return;
        }
        lastTargetOfflineNoticeAtMs = 0;

        long now = System.currentTimeMillis();
        if (now < nextTpAllowedAtMs) {
            maybeLogTpCooldownWait(now);
            return;
        }

        if (commandDelayLeft > 0) return;

        String cmd = tpTemplate.get().replace("{player}", targetPlayer);
        ChatUtils.sendPlayerMsg(cmd);
        commandDelayLeft = commandDelayTicks.get();
        tpSentCount++;

        confirmReferencePos = mc.player.getEntityPos();
        tpaRequestExpiresAtMs = now + tpaRequestExpirySeconds.get() * 1000L;
        chatConfirmed = false;
        lastConfirmSource = "";
        retries = 0;
        actionLog("tp -> sent " + cmd);
        transition(State.WAIT_TP_CONFIRM, "wait confirmation");
    }

    private void tickWaitTpConfirm() {
        long now = System.currentTimeMillis();

        if (tpaRequestExpiresAtMs > 0 && now >= tpaRequestExpiresAtMs) {
            retries++;
            if (retries > retryMax.get()) {
                tpTimeoutCount++;
                failAndStop("tpa request expired");
                return;
            }

            actionLog("tp -> request expired, retry " + retries + "/" + retryMax.get());
            tpaRequestExpiresAtMs = 0;
            applyCooldown(CooldownCommand.TP, Math.min(5_000L, configuredTpCooldownMs() / 2), "tpa-expired-quick-retry");
            transition(State.SEND_TP, "tpa request expired");
            return;
        }

        if (isPositionConfirmed()) {
            lastConfirmSource = "position";
        }

        if (chatConfirmed || "position".equals(lastConfirmSource)) {
            actionLog("tp -> confirmed by " + lastConfirmSource + "; distanceFromRef=" + String.format(Locale.ROOT, "%.2f", confirmDistance()));
            tpConfirmedCount++;
            watchdogRecoveries = 0;
            retries = 0;
            dropRetries = 0;
            droppedThisTp = 0;
            tpaRequestExpiresAtMs = 0;
            transition(State.WAIT_TARGET_IN_RANGE, "tp confirmed");
            return;
        }

        if (stateTicks >= confirmTimeoutTicks.get()) {
            retries++;
            if (retries > retryMax.get()) {
                tpTimeoutCount++;
                failAndStop("tp confirmation timeout");
                return;
            }

            if (commandDelayLeft == 0) {
                String cmd = tpTemplate.get().replace("{player}", targetPlayer);
                ChatUtils.sendPlayerMsg(cmd);
                commandDelayLeft = commandDelayTicks.get();
                tpRetryCount++;
                actionLog("tp -> retry " + retries + "/" + retryMax.get());
                confirmReferencePos = mc.player.getEntityPos();
                chatConfirmed = false;
                lastConfirmSource = "";
                tpaRequestExpiresAtMs = now + tpaRequestExpirySeconds.get() * 1000L;
                stateTicks = 0;
            }
        }
    }

    private void tickWaitTargetInRange() {
        if (returnHomeWhenTargetOfflineAfterTp.get() && requireTargetOnlineBeforeTp.get() && !isTargetLikelyOnline()) {
            warningLog("target offline after tp -> immediate return");
            retries = 0;
            transition(State.SEND_HOME, "target offline after tp");
            return;
        }

        PlayerEntity target = findTargetPlayer();
        if (target != null) {
            double dist = mc.player.distanceTo(target);
            debugLog("target distance=" + String.format(Locale.ROOT, "%.2f", dist));
            if (dist <= dropRange.get()) {
                retries = 0;
                transition(State.DROP_KIT, "target in range=" + String.format(Locale.ROOT, "%.2f", dist));
                return;
            }
        }

        if (stateTicks >= targetWaitTicks.get()) {
            retries++;
            if (retries > retryMax.get()) {
                if (stopIfTargetNotInRange.get()) {
                    failAndStop("target not in range");
                } else {
                    warningLog("target not in range -> fallback home");
                    retries = 0;
                    transition(State.SEND_HOME, "fallback home");
                }
                return;
            }
            stateTicks = 0;
        }
    }

    private void tickDropKit() {
        if (clickDelayLeft > 0) return;

        PlayerEntity target = findTargetPlayer();
        if (target == null || mc.player.distanceTo(target) > dropRange.get()) {
            transition(State.WAIT_TARGET_IN_RANGE, "target moved before drop");
            return;
        }

        int slot = findKitInInventory();
        if (slot == -1) {
            if (droppedThisTp > 0) {
                dropRetries = 0;
                retries = 0;
                transition(State.SEND_HOME, "all requested kits dropped");
            } else {
                dropRetries++;
                if (dropRetries > retryMax.get()) {
                    dropFailCount++;
                    failAndStop("kit stack missing before drop");
                } else {
                    warningLog("drop -> kit stack missing, retry " + dropRetries + "/" + retryMax.get());
                    nudgeHotbarSelection();
                    clickDelayLeft = Math.max(2, clickDelayTicks.get());
                }
            }
            return;
        }

        dropRetries = 0;
        retries = 0;
        InvUtils.drop().slot(slot);
        clickDelayLeft = clickDelayTicks.get();
        droppedThisTp++;
        dropSuccessCount++;
        actionLog("drop -> slot=" + slot + " dropped=" + droppedThisTp + " kits=" + kitTargetsDisplay());
    }

    private void tickSendHome() {
        boolean useHomeCommand = shouldUseHomeCommandForCurrentReturn();
        long now = System.currentTimeMillis();
        if (useHomeCommand && now < nextHomeAllowedAtMs) {
            maybeLogHomeCooldownWait(now);
            return;
        }

        if (commandDelayLeft > 0) return;

        String cmd = useHomeCommand ? homeCommand.get() : "/kill";
        ChatUtils.sendPlayerMsg(cmd);
        commandDelayLeft = commandDelayTicks.get();
        homeSentCount++;

        confirmReferencePos = mc.player.getEntityPos();
        chatConfirmed = false;
        lastConfirmSource = "";
        waitingKillConfirmation = !useHomeCommand;
        killDeathObserved = false;
        actionLog("home -> sent " + cmd);
        transition(State.WAIT_HOME_CONFIRM, waitingKillConfirmation ? "wait kill confirmation" : "wait home confirmation");
    }

    private void tickWaitHomeConfirm() {
        if (waitingKillConfirmation) {
            attemptAutoRespawnAfterKill();

            if (mc.player != null && !mc.player.isAlive()) {
                killDeathObserved = true;
                return;
            }

            if (killDeathObserved && mc.player != null && mc.player.isAlive()) {
                lastConfirmSource = "kill respawn";
                chatConfirmed = true;
            }
        }

        if (isPositionConfirmed()) {
            lastConfirmSource = "position";
        }

        if (chatConfirmed || "position".equals(lastConfirmSource)) {
            actionLog("home -> confirmed by " + lastConfirmSource);
            homeConfirmedCount++;
            loopsCompleted++;
            watchdogRecoveries = 0;
            retries = 0;
            clearRetryState("loop success");
            dangerReturnActive = false;
            if (stopAfterSuccess.get()) {
                stopInternal("stop-after-success");
                transition(State.IDLE, "stop-after-success");
            } else {
                transition(State.COOLDOWN, "home confirmed");
            }
            return;
        }

        if (stateTicks >= confirmTimeoutTicks.get()) {
            retries++;
            if (retries > retryMax.get()) {
                homeTimeoutCount++;
                failAndStop("home confirmation timeout");
                return;
            }

            if (commandDelayLeft == 0) {
                boolean useHomeCommand = shouldUseHomeCommandForCurrentReturn();
                String cmd = useHomeCommand ? homeCommand.get() : "/kill";
                ChatUtils.sendPlayerMsg(cmd);
                commandDelayLeft = commandDelayTicks.get();
                waitingKillConfirmation = !useHomeCommand;
                if (waitingKillConfirmation) killDeathObserved = false;
                actionLog("home -> retry " + retries + "/" + retryMax.get() + " cmd=" + cmd);
                confirmReferencePos = mc.player.getEntityPos();
                chatConfirmed = false;
                lastConfirmSource = "";
                stateTicks = 0;
            }
        }
    }

    private boolean shouldUseHomeCommandForCurrentReturn() {
        if (returnStrategy.get() != ReturnStrategy.HOME_COMMAND) return false;
        return !(dangerReturnActive && dangerUseKillCommand.get());
    }

    private void tickCooldown() {
        if (stateTicks < loopCooldownTicks.get()) return;

        closeCurrentScreen();
        currentContainerPos = null;
        containerQueue.clear();
        failedOpenContainers.clear();
        containersCheckedInPass = 0;
        lootedCountAtPassStart = lootedCount;
        transition(State.FIND_CONTAINER, "loop restart");
    }

    private void tickStateWatchdog() {
        if (!enableStateWatchdog.get()) return;
        if (state == State.IDLE || state == State.ERROR_STOPPED) return;
        if (state == State.SEND_TP && requireTargetOnlineBeforeTp.get() && !isTargetLikelyOnline()) return;
        if (stateTicks < stateWatchdogTicks.get()) return;

        watchdogRecoveries++;
        warningLog("watchdog -> state " + state + " stuck for " + stateTicks + " ticks, recovery " + watchdogRecoveries + "/" + watchdogRecoveryMax.get());

        if (watchdogRecoveries > watchdogRecoveryMax.get()) {
            failAndStop("watchdog recoveries exceeded in state " + state);
            return;
        }

        recoverFromStuckState(state);
    }

    private void recoverFromStuckState(State stuckState) {
        switch (stuckState) {
            case FIND_CONTAINER, OPEN_CONTAINER, LOOT_KIT, EQUIP -> {
                closeCurrentScreen();
                currentContainerPos = null;
                containerQueue.clear();
                failedOpenContainers.clear();
                retries = 0;
                dropRetries = 0;
                transition(State.FIND_CONTAINER, "watchdog recover " + stuckState);
            }
            case SEND_TP, WAIT_TP_CONFIRM, WAIT_TARGET_IN_RANGE, DROP_KIT -> {
                retries = 0;
                dropRetries = 0;
                tpaRequestExpiresAtMs = 0;
                transition(State.SEND_HOME, "watchdog fallback return from " + stuckState);
            }
            case SEND_HOME, WAIT_HOME_CONFIRM -> {
                retries = 0;
                if (returnStrategy.get() == ReturnStrategy.KILL) {
                    waitingKillConfirmation = false;
                    killDeathObserved = false;
                    transition(State.SEND_HOME, "watchdog retry kill return");
                } else {
                    failAndStop("watchdog stuck on home return");
                }
            }
            case COOLDOWN -> transition(State.FIND_CONTAINER, "watchdog cooldown reset");
            case IDLE, ERROR_STOPPED -> {
            }
        }
    }

    private void beginReconnectRecovery() {
        reconnectRecoveryActive = true;
        reconnectResumePending = true;
        waitingForMainServerWelcome = enable6b6tExclusiveRecovery.get();
        if (reconnectRecoveryAttempts <= 0) reconnectRecoveryAttempts = 1;
        reconnectTicks = 0;
        lobbyPathRetryLeft = 0;
        lobbyPortalGoal = null;
        lobbyStartPos = null;
        lobbyStartYaw = 0;
        lobbyRecoveryRetries = 0;
        reconnectBackoffTicksLeft = 0;
        reconnectLastPos = mc.player != null ? mc.player.getEntityPos() : null;
        reconnectNoMoveTicks = 0;

        if (enable6b6tExclusiveRecovery.get()) {
            infoLog("reconnect -> joined, waiting for main-server welcome (attempt " + reconnectRecoveryAttempts + "/" + reconnectRecoveryMaxAttempts.get() + ")");
        } else {
            infoLog("reconnect -> joined, generic mode (non-6b6t), resuming state (attempt " + reconnectRecoveryAttempts + "/" + reconnectRecoveryMaxAttempts.get() + ")");
        }
    }

    private void tickReconnectRecovery() {
        if (!running) {
            clearReconnectRecovery(true);
            return;
        }

        if (reconnectBackoffTicksLeft > 0) {
            reconnectBackoffTicksLeft--;
            return;
        }

        reconnectTicks++;
        if (reconnectTicks >= reconnectRecoveryTimeoutTicks.get()) {
            restartReconnectRecoveryAttempt("attempt timeout after " + reconnectTicks + " ticks");
            return;
        }

        if (!enable6b6tExclusiveRecovery.get()) {
            if (reconnectTicks >= 5) resumeAfterReconnect("generic reconnect");
            return;
        }

        if (waitingForMainServerWelcome) {
            if (reconnectTicks < lobbyDetectTicks.get()) return;

            waitingForMainServerWelcome = false;
            lobbyStartPos = mc.player.getEntityPos();
            lobbyStartYaw = mc.player.getYaw();
            actionLog("reconnect -> lobby assumed, navigating to portal");
            startLobbyPortalPathing();
            return;
        }

        if (!enableLobbyRecovery.get()) {
            warningLog("reconnect -> lobby recovery disabled, resuming state directly");
            resumeAfterReconnect("lobby recovery disabled");
            return;
        }

        if (!isPathingAvailable()) {
            restartReconnectRecoveryAttempt("Baritone path manager unavailable");
            return;
        }

        if (isLobbyPathTooLong()) {
            handleWrongLobbyPath("walked more than " + lobbyMaxWalkDistance.get() + " blocks in lobby");
            return;
        }

        tickReconnectMovementWatchdog();
        if (!reconnectRecoveryActive || !running) return;

        if (lobbyPathRetryLeft > 0) {
            lobbyPathRetryLeft--;
            return;
        }

        startLobbyPortalPathing();
    }

    private void onMainServerWelcome() {
        actionLog("reconnect -> main server confirmed by welcome message");
        watchdogRecoveries = 0;
        resumeAfterReconnect("welcome confirmed");
    }

    private void resumeAfterReconnect(String reason) {
        PathManagers.get().stop();

        State resumeState = normalizeResumeState(stateBeforeDisconnect);
        clearReconnectRecovery(false);
        transition(resumeState, "resume after reconnect: " + reason);
    }

    private State normalizeResumeState(State candidate) {
        if (candidate == null || candidate == State.IDLE || candidate == State.ERROR_STOPPED) return State.FIND_CONTAINER;
        return candidate;
    }

    private boolean isPathingAvailable() {
        return !"none".equalsIgnoreCase(PathManagers.get().getName());
    }

    private void startLobbyPortalPathing() {
        if (!isPathingAvailable()) return;

        int searchRadius = Math.min(lobbyPortalSearchRadius.get(), lobbyMaxWalkDistance.get());
        BlockPos portalPos = findPortalAhead(searchRadius);

        if (portalPos != null) {
            lobbyPortalGoal = portalPos;
            PathManagers.get().moveTo(portalPos);
            actionLog("reconnect -> pathing to nether portal at " + portalPos.toShortString());
        } else {
            lobbyPortalGoal = null;
            float yaw = lobbyStartPos != null ? lobbyStartYaw : mc.player.getYaw();
            PathManagers.get().moveInDirection(yaw);
            actionLog("reconnect -> portal not found, moving straight forward");
        }

        lobbyPathRetryLeft = lobbyPathRetryTicks.get();
    }

    private void tickReconnectMovementWatchdog() {
        if (waitingForMainServerWelcome) return;
        if (mc.player == null) return;

        Vec3d currentPos = mc.player.getEntityPos();
        if (reconnectLastPos == null) {
            reconnectLastPos = currentPos;
            reconnectNoMoveTicks = 0;
            return;
        }

        double moved = currentPos.distanceTo(reconnectLastPos);
        reconnectLastPos = currentPos;

        if (moved < 0.04) reconnectNoMoveTicks++;
        else reconnectNoMoveTicks = 0;

        if (reconnectNoMoveTicks >= reconnectStallTicks.get()) {
            handleWrongLobbyPath("movement stalled for " + reconnectNoMoveTicks + " ticks");
        }
    }

    private boolean isLobbyPathTooLong() {
        if (lobbyStartPos == null || mc.player == null) return false;
        return mc.player.getEntityPos().distanceTo(lobbyStartPos) > lobbyMaxWalkDistance.get();
    }

    private void handleWrongLobbyPath(String reason) {
        PathManagers.get().stop();
        lobbyRecoveryRetries++;

        warningLog("reconnect -> wrong lobby path (" + reason + "), local failures=" + lobbyRecoveryRetries);
        restartReconnectRecoveryAttempt("lobby path failure: " + reason);
    }

    private void restartReconnectRecoveryAttempt(String reason) {
        PathManagers.get().stop();
        reconnectRecoveryAttempts++;

        if (reconnectRecoveryAttempts > reconnectRecoveryMaxAttempts.get()) {
            failAndStop("reconnect recovery failed: " + reason);
            return;
        }

        warningLog("reconnect -> restarting recovery attempt " + reconnectRecoveryAttempts + "/" + reconnectRecoveryMaxAttempts.get() + " (" + reason + ")");

        waitingForMainServerWelcome = enable6b6tExclusiveRecovery.get();
        reconnectTicks = 0;
        reconnectBackoffTicksLeft = reconnectRecoveryBackoffTicks.get();
        lobbyPathRetryLeft = 0;
        lobbyPortalGoal = null;
        reconnectNoMoveTicks = 0;
        reconnectLastPos = mc.player != null ? mc.player.getEntityPos() : null;

        if (mc.player != null) {
            lobbyStartPos = mc.player.getEntityPos();
            lobbyStartYaw = mc.player.getYaw();
        } else {
            lobbyStartPos = null;
            lobbyStartYaw = 0;
        }
    }

    private BlockPos findPortalAhead(int searchRadius) {
        if (mc.player == null || mc.world == null) return null;

        BlockPos base = mc.player.getBlockPos();
        Vec3d eyes = mc.player.getEyePos();
        Vec3d look = mc.player.getRotationVec(1f);

        BlockPos bestPos = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int x = base.getX() - searchRadius; x <= base.getX() + searchRadius; x++) {
            for (int y = base.getY() - searchRadius; y <= base.getY() + searchRadius; y++) {
                for (int z = base.getZ() - searchRadius; z <= base.getZ() + searchRadius; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = mc.world.getBlockState(pos);
                    if (!state.isOf(Blocks.NETHER_PORTAL)) continue;

                    Vec3d toPortal = Vec3d.ofCenter(pos).subtract(eyes);
                    if (toPortal.lengthSquared() > (double) lobbyMaxWalkDistance.get() * lobbyMaxWalkDistance.get()) continue;
                    if (toPortal.dotProduct(look) <= 0) continue;

                    double distSq = toPortal.lengthSquared();
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        bestPos = pos.toImmutable();
                    }
                }
            }
        }

        return bestPos;
    }

    private void fillContainerQueue() {
        containerQueue.clear();

        for (BlockEntity be : Utils.blockEntities()) {
            if (!(be instanceof ChestBlockEntity || be instanceof ShulkerBoxBlockEntity || be instanceof BarrelBlockEntity)) continue;
            if (!PlayerUtils.isWithin(be.getPos(), radius.get())) continue;
            if (failedOpenContainers.contains(be.getPos())) continue;
            containerQueue.add(be.getPos().toImmutable());
        }

        containerQueue.sort(Comparator.comparingDouble(pos -> PlayerUtils.distanceTo(pos.toCenterPos())));
        debugLog("scan -> containers=" + containerQueue.size());
    }

    private boolean isContainerScreenOpen() {
        return mc.currentScreen instanceof GenericContainerScreen || mc.currentScreen instanceof ShulkerBoxScreen || (mc.currentScreen instanceof HandledScreen<?> handledScreen && handledScreen.getScreenHandler() != mc.player.playerScreenHandler);
    }

    private int findKitInContainer(ScreenHandler handler, int endExclusive) {
        List<String> missing = getMissingKitTargetsInInventory();
        int end = Math.min(endExclusive, handler.slots.size());
        for (int i = 0; i < end; i++) {
            Slot slot = handler.getSlot(i);
            if (!slot.hasStack()) continue;
            ItemStack stack = slot.getStack();

            if (!missing.isEmpty()) {
                for (String candidate : missing) {
                    if (matchesKitName(normalizeKitName(stack.getName().getString()), candidate)) return i;
                }
                continue;
            }

            if (matchesKitStack(stack)) return i;
        }
        return -1;
    }

    private int findKitInInventory() {
        for (int i = 0; i < mc.player.getInventory().size(); i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.isEmpty()) continue;
            if (matchesKitStack(stack)) return i;
        }
        return -1;
    }

    private boolean matchesKitStack(ItemStack stack) {
        String display = stack.getName().getString();
        String lcDisplay = normalizeKitName(display);

        if (!kitNames.isEmpty()) {
            for (String candidate : kitNames) {
                if (matchesKitName(lcDisplay, candidate)) return true;
            }
        } else if (!kitName.isBlank() && matchesKitName(lcDisplay, kitName)) {
            return true;
        }

        if (!lastLootedDisplayName.isBlank() && display.equals(lastLootedDisplayName)) return true;

        String marker = markerFallback.get().trim();
        if (!marker.isEmpty() && lcDisplay.contains(marker.toLowerCase(Locale.ROOT))) return true;

        if (!marker.isEmpty() && Utils.isShulker(stack.getItem())) {
            ItemStack[] preview = new ItemStack[27];
            Utils.getItemsInContainerItem(stack, preview);
            for (ItemStack inner : preview) {
                if (inner == null || inner.isEmpty()) continue;
                String s = inner.getName().getString().toLowerCase(Locale.ROOT);
                if (s.contains(marker.toLowerCase(Locale.ROOT))) return true;
            }
        }

        return false;
    }

    private boolean hasAllRequiredKitsInInventory() {
        return getMissingKitTargetsInInventory().isEmpty();
    }

    private List<String> getMissingKitTargetsInInventory() {
        List<String> missing = new ArrayList<>();
        if (kitNames.isEmpty()) return missing;

        for (String target : kitNames) {
            if (!hasKitTargetInInventory(target)) missing.add(target);
        }

        return missing;
    }

    private boolean hasKitTargetInInventory(String target) {
        for (int i = 0; i < mc.player.getInventory().size(); i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.isEmpty()) continue;
            if (matchesKitName(normalizeKitName(stack.getName().getString()), target)) return true;
        }
        return false;
    }

    private String kitProgressSummary() {
        if (kitNames.isEmpty()) return "1/1";

        int missing = getMissingKitTargetsInInventory().size();
        int total = kitNames.size();
        return (total - missing) + "/" + total;
    }

    private boolean matchesKitName(String normalizedDisplay, String candidateRaw) {
        String candidate = normalizeKitName(candidateRaw);
        if (candidate.isEmpty()) return false;

        return switch (kitNameMatchMode.get()) {
            case EXACT -> normalizedDisplay.equals(candidate);
            case CONTAINS -> normalizedDisplay.contains(candidate);
        };
    }

    private String normalizeKitName(String value) {
        if (value == null) return "";
        String noColor = value.replaceAll("(?i)§.", "");
        return noColor.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private void setKitTargets(String raw) {
        kitNames.clear();

        this.kitName = raw == null ? "" : raw.trim();
        if (this.kitName.isEmpty()) return;

        String[] split = this.kitName.split("\\s*[|,;]\\s*");
        for (String part : split) {
            String token = part.trim();
            if (token.isEmpty()) continue;

            String lower = token.toLowerCase(Locale.ROOT);
            boolean exists = false;
            for (String existing : kitNames) {
                if (existing.equals(lower)) {
                    exists = true;
                    break;
                }
            }

            if (!exists) kitNames.add(lower);
        }

        if (kitNames.isEmpty()) kitNames.add(this.kitName.toLowerCase(Locale.ROOT));
    }

    private String kitTargetsDisplay() {
        if (kitNames.isEmpty()) return kitName.isBlank() ? "-" : kitName;
        return String.join(" | ", kitNames);
    }

    private boolean equipBestArmorStep() {
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            int bestIndex = findBestArmorFor(slot);
            if (bestIndex == -1) continue;

            ItemStack current = mc.player.getEquippedStack(slot);
            ItemStack candidate = mc.player.getInventory().getStack(bestIndex);
            if (armorScore(candidate) <= armorScore(current)) continue;

            InvUtils.move().from(bestIndex).toArmor(slot.getEntitySlotId());
            actionLog("equip -> moved " + candidate.getName().getString() + " to " + slot.getName());
            return true;
        }

        return false;
    }

    private int findBestArmorFor(EquipmentSlot slot) {
        int bestIndex = -1;
        int bestScore = Integer.MIN_VALUE;

        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.isEmpty()) continue;
            if (!stack.contains(DataComponentTypes.EQUIPPABLE)) continue;
            if (stack.get(DataComponentTypes.EQUIPPABLE).slot() != slot) continue;

            int score = armorScore(stack);
            if (score > bestScore) {
                bestScore = score;
                bestIndex = i;
            }
        }

        return bestIndex;
    }

    private int armorScore(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        int score = 0;

        if (stack.contains(DataComponentTypes.ATTRIBUTE_MODIFIERS)) {
            score += 50;
        }

        if (stack.isDamageable()) {
            score += Math.max(0, stack.getMaxDamage() - stack.getDamage()) / 10;
        }

        score += stack.getEnchantments().getEnchantmentEntries().size() * 4;
        return score;
    }

    private boolean ensureHotbarWeapon(int targetHotbarSlot) {
        ItemStack current = mc.player.getInventory().getStack(targetHotbarSlot);
        if (isWeapon(current)) return false;

        int best = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (!isWeapon(stack)) continue;

            int score = weaponScore(stack);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }

        if (best == -1) return false;
        InvUtils.move().from(best).toHotbar(targetHotbarSlot);
        actionLog("equip -> weapon to hotbar=" + targetHotbarSlot);
        return true;
    }

    private boolean ensureHotbarFood(int targetHotbarSlot) {
        ItemStack current = mc.player.getInventory().getStack(targetHotbarSlot);
        if (isFood(current)) return false;

        int best = -1;
        float bestScore = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (!isFood(stack)) continue;

            FoodComponent food = stack.get(DataComponentTypes.FOOD);
            if (food == null) continue;

            float score = food.nutrition() + food.saturation();
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }

        if (best == -1) return false;
        InvUtils.move().from(best).toHotbar(targetHotbarSlot);
        actionLog("equip -> food to hotbar=" + targetHotbarSlot);
        return true;
    }

    private boolean ensureOffhandUtility() {
        if (!mc.player.getOffHandStack().isEmpty()) return false;

        int foodSlot = -1;
        for (int i = 9; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (isFood(stack)) {
                foodSlot = i;
                break;
            }
        }

        if (foodSlot == -1) return false;
        InvUtils.move().from(foodSlot).toOffhand();
        actionLog("equip -> moved food to offhand");
        return true;
    }

    private boolean isWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.isIn(ItemTags.SWORDS) || stack.getItem() instanceof AxeItem;
    }

    private int weaponScore(ItemStack stack) {
        int score = 0;
        if (stack.isIn(ItemTags.SWORDS)) score += 20;
        if (stack.getItem() instanceof AxeItem) score += 16;
        score += stack.getEnchantments().getEnchantmentEntries().size() * 3;
        if (stack.isDamageable()) score += Math.max(0, stack.getMaxDamage() - stack.getDamage()) / 30;
        return score;
    }

    private boolean isFood(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.contains(DataComponentTypes.FOOD);
    }

    private PlayerEntity findTargetPlayer() {
        if (targetPlayer.isBlank()) return null;
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p.getName().getString().equalsIgnoreCase(targetPlayer)) return p;
        }
        return null;
    }

    private boolean isTargetLikelyOnline() {
        String target = targetPlayer == null ? "" : targetPlayer.trim();
        if (target.isEmpty()) return false;
        if (mc.getNetworkHandler() == null) return true;

        for (var entry : mc.getNetworkHandler().getPlayerList()) {
            if (entry == null || entry.getProfile() == null) continue;
            String name = entry.getProfile().name();
            if (name != null && name.equalsIgnoreCase(target)) return true;
        }

        return false;
    }

    private void handleTargetOfflineBeforeTp() {
        long now = System.currentTimeMillis();
        long noticeIntervalMs = Math.max(2, targetOfflineNoticeIntervalSeconds.get()) * 1000L;
        if (lastTargetOfflineNoticeAtMs != 0 && now - lastTargetOfflineNoticeAtMs < noticeIntervalMs) return;

        int recheckTicks = Math.max(5, targetOfflineRecheckTicks.get());
        long recheckSeconds = Math.max(1L, recheckTicks / 20L);
        targetOfflineWaits++;
        lastTargetOfflineNoticeAtMs = now;

        warningLog("tp -> target '" + targetPlayer + "' offline, waiting ~" + recheckSeconds + "s");
        if (!activeRequesterPlayer.isBlank()) {
            sendDirectMessage(activeRequesterPlayer, "KitBot: " + targetPlayer + " is offline, retrying /tpa in ~" + recheckSeconds + "s.");
        }
    }

    private boolean shouldProcess6b6tFeedbackMessage(String message) {
        if (message == null || message.isBlank()) return false;

        String plain = message.replaceAll("(?i)§.", "").trim();
        if (plain.isEmpty()) return false;

        if (ignorePlayerChatForFeedbackParser.get() && looksLikePlayerChatMessage(plain)) return false;

        String regex = feedbackMessageRegex.get().trim();
        if (regex.isEmpty()) return true;

        try {
            return Pattern.compile(regex).matcher(plain).find();
        } catch (PatternSyntaxException e) {
            warningLog("invalid feedback-message-regex, using default");
            feedbackMessageRegex.set(DEFAULT_FEEDBACK_MESSAGE_REGEX);
            return Pattern.compile(feedbackMessageRegex.get()).matcher(plain).find();
        }
    }

    private boolean looksLikePlayerChatMessage(String plainMessage) {
        for (Pattern pattern : PLAYER_CHAT_PATTERNS) {
            if (pattern.matcher(plainMessage).find()) return true;
        }

        return false;
    }

    private void handle6b6tChatFeedback(String message) {
        if (!isStartAllowedForCurrentServer()) return;

        String lower = message.replaceAll("(?i)§.", "").toLowerCase(Locale.ROOT).trim();
        if (lower.isBlank()) return;

        if (isTpBlockedBySpawn(lower)) {
            handleTpBlocked("spawn region restriction");
            return;
        }

        if (isTpBlockedByPvp(lower)) {
            handleTpBlocked("pvp mode restriction");
            return;
        }

        if (looksLikeTpExpiredMessage(lower)) {
            if (state == State.WAIT_TP_CONFIRM) {
                applyCooldown(CooldownCommand.TP, Math.min(5_000L, configuredTpCooldownMs() / 2), "chat-expired");
                tpaRequestExpiresAtMs = 0;
                retries++;
                warningLog("tp -> request expired by chat, retry " + retries + "/" + retryMax.get());
                if (retries > retryMax.get()) {
                    tpTimeoutCount++;
                    failAndStop("tpa request expired");
                } else {
                    transition(State.SEND_TP, "chat request expired");
                }
            }
            return;
        }

        if (!looksLikeCooldownMessage(lower)) return;

        CooldownCommand command = inferCooldownCommand(lower);
        if (command == null) return;

        long durationMs = parseDurationMs(lower);
        if (durationMs <= 0) {
            durationMs = command == CooldownCommand.TP ? configuredTpCooldownMs() : configuredHomeCooldownMs();
        }

        applyCooldown(command, durationMs, "chat");

        if (command == CooldownCommand.TP && (state == State.SEND_TP || state == State.WAIT_TP_CONFIRM)) {
            transition(State.SEND_TP, "tp cooldown detected");
        } else if (command == CooldownCommand.HOME && (state == State.SEND_HOME || state == State.WAIT_HOME_CONFIRM)) {
            transition(State.SEND_HOME, "home cooldown detected");
        }
    }

    private boolean looksLikeCooldownMessage(String lower) {
        return lower.contains("cooldown")
            || lower.contains("wait")
            || lower.contains("please wait")
            || lower.contains("before using")
            || lower.contains("before you can use")
            || lower.contains("can use this command again");
    }

    private CooldownCommand inferCooldownCommand(String lower) {
        if (state == State.WAIT_TP_CONFIRM || state == State.SEND_TP) return CooldownCommand.TP;
        if ((state == State.WAIT_HOME_CONFIRM || state == State.SEND_HOME) && returnStrategy.get() == ReturnStrategy.HOME_COMMAND) {
            return CooldownCommand.HOME;
        }

        boolean tpHint = lower.contains("/tpa")
            || lower.contains("tpa ")
            || lower.contains("teleport request")
            || lower.contains("teleport to");
        boolean homeHint = lower.contains("/home")
            || lower.contains(" home ")
            || lower.contains("home command");

        if (tpHint && !homeHint) return CooldownCommand.TP;
        if (homeHint && !tpHint) return CooldownCommand.HOME;
        return null;
    }

    private boolean isTpBlockedBySpawn(String lower) {
        if (!lower.contains("spawn")) return false;
        boolean commandHint = lower.contains("/tpa")
            || lower.contains("tpa ")
            || lower.contains("teleport")
            || lower.contains("request");
        boolean blockedHint = lower.contains("cannot")
            || lower.contains("can't")
            || lower.contains("not allowed")
            || lower.contains("blocked")
            || lower.contains("while in");
        return commandHint && blockedHint;
    }

    private boolean isTpBlockedByPvp(String lower) {
        if (!(lower.contains("pvp") || lower.contains("pvp mode"))) return false;
        boolean commandHint = lower.contains("/tpa")
            || lower.contains("tpa ")
            || lower.contains("teleport")
            || lower.contains("request")
            || lower.contains("cannot");
        boolean blockedHint = lower.contains("cannot")
            || lower.contains("can't")
            || lower.contains("not allowed")
            || lower.contains("disabled")
            || lower.contains("blocked");
        return commandHint && blockedHint;
    }

    private boolean looksLikeTpExpiredMessage(String lower) {
        if (!lower.contains("request")) return false;
        return lower.contains("expired") || lower.contains("timeout") || lower.contains("timed out");
    }

    private void handleTpBlocked(String reason) {
        long now = System.currentTimeMillis();
        if (now - lastTpBlockedNoticeAtMs > 2_000L) {
            warningLog("tp -> blocked: " + reason);
            lastTpBlockedNoticeAtMs = now;
        }

        applyCooldown(CooldownCommand.TP, configuredTpCooldownMs(), reason);

        if (state != State.WAIT_TP_CONFIRM && state != State.SEND_TP) return;

        retries++;
        if (retries > retryMax.get()) {
            tpTimeoutCount++;
            failAndStop("tp blocked too many times (" + reason + ")");
            return;
        }

        if (fallbackHomeWhenTpBlocked.get()) {
            transition(State.SEND_HOME, "tp blocked -> fallback home");
        } else {
            transition(State.SEND_TP, "tp blocked -> wait cooldown");
        }
    }

    private long parseDurationMs(String lower) {
        Matcher hms = DURATION_HMS_PATTERN.matcher(lower);
        if (hms.find()) {
            long h = Long.parseLong(hms.group(1));
            long m = Long.parseLong(hms.group(2));
            long s = Long.parseLong(hms.group(3));
            return ((h * 3600L) + (m * 60L) + s) * 1000L;
        }

        Matcher ms = DURATION_MS_PATTERN.matcher(lower);
        if (ms.find()) {
            long m = Long.parseLong(ms.group(1));
            long s = Long.parseLong(ms.group(2));
            return ((m * 60L) + s) * 1000L;
        }

        Matcher hm = DURATION_HM_PATTERN.matcher(lower);
        if (hm.find()) {
            long h = Long.parseLong(hm.group(1));
            long m = Long.parseLong(hm.group(2));
            return ((h * 3600L) + (m * 60L)) * 1000L;
        }

        long totalSeconds = 0;
        Matcher h = DURATION_H_PATTERN.matcher(lower);
        if (h.find()) totalSeconds += Long.parseLong(h.group(1)) * 3600L;

        Matcher m = DURATION_M_PATTERN.matcher(lower);
        if (m.find()) totalSeconds += Long.parseLong(m.group(1)) * 60L;

        Matcher s = DURATION_S_PATTERN.matcher(lower);
        if (s.find()) totalSeconds += Long.parseLong(s.group(1));

        if (totalSeconds > 0) return totalSeconds * 1000L;
        return -1L;
    }

    private void applyCooldown(CooldownCommand command, long durationMs, String source) {
        long now = System.currentTimeMillis();
        long expiresAt = now + Math.max(0L, durationMs);

        if (command == CooldownCommand.TP) {
            nextTpAllowedAtMs = Math.max(nextTpAllowedAtMs, expiresAt);
            debugLog("cooldown tp -> +" + (durationMs / 1000L) + "s source=" + source);
            return;
        }

        nextHomeAllowedAtMs = Math.max(nextHomeAllowedAtMs, expiresAt);
        debugLog("cooldown home -> +" + (durationMs / 1000L) + "s source=" + source);
    }

    private long configuredTpCooldownMs() {
        return customTpaCooldownSeconds.get() * 1000L;
    }

    private long configuredHomeCooldownMs() {
        return customHomeCooldownSeconds.get() * 1000L;
    }

    private void maybeLogTpCooldownWait(long now) {
        if (now - lastCooldownWaitTpNoticeAtMs < 2_000L) return;
        long leftMs = Math.max(0L, nextTpAllowedAtMs - now);
        actionLog("tp -> waiting cooldown " + (leftMs / 1000L) + "s");
        lastCooldownWaitTpNoticeAtMs = now;
        notifyRequesterTpCooldownWait(now, leftMs);
    }

    private void maybeLogHomeCooldownWait(long now) {
        if (now - lastCooldownWaitHomeNoticeAtMs < 2_000L) return;
        long leftMs = Math.max(0L, nextHomeAllowedAtMs - now);
        actionLog("home -> waiting cooldown " + (leftMs / 1000L) + "s");
        lastCooldownWaitHomeNoticeAtMs = now;
    }

    private void notifyRequesterTpCooldownWait(long now, long leftMs) {
        if (activeRequesterPlayer.isBlank()) return;
        if (leftMs <= 0) return;
        if (now - lastRequesterTpCooldownNoticeAtMs < 15_000L) return;

        long leftSeconds = Math.max(1L, leftMs / 1000L);
        sendDirectMessage(activeRequesterPlayer, "KitBot: /tpa is on cooldown, retrying in " + leftSeconds + "s.");
        lastRequesterTpCooldownNoticeAtMs = now;
    }

    private void sendDirectMessage(String player, String message) {
        if (player == null || player.isBlank()) return;
        if (message == null || message.isBlank()) return;

        String safeMessage = message.replace('\n', ' ').replace('\r', ' ').replace('<', '(').replace('>', ')').trim();
        if (safeMessage.isEmpty()) return;
        if (safeMessage.length() > 180) safeMessage = safeMessage.substring(0, 180) + "...";

        ChatUtils.sendPlayerMsg("/msg " + player + " " + safeMessage);
    }

    private String sanitizeRequesterPlayer(String requester) {
        if (requester == null) return "";
        String trimmed = requester.trim();
        if (trimmed.isEmpty()) return "";
        if (!trimmed.matches("^[A-Za-z0-9_]{1,16}$")) return "";
        if (mc.player != null && trimmed.equalsIgnoreCase(mc.player.getName().getString())) return "";
        return trimmed;
    }

    private boolean matchesConfirmRegex(String message) {
        String regex = confirmRegex.get().trim();
        if (regex.isEmpty()) return false;

        try {
            return Pattern.compile(regex).matcher(message).find();
        } catch (PatternSyntaxException e) {
            warningLog("invalid confirm regex, using default");
            confirmRegex.set("(?i)(teleport|teleported|accepted|warp|home)");
            return Pattern.compile(confirmRegex.get()).matcher(message).find();
        }
    }

    private boolean isPositionConfirmed() {
        return confirmReferencePos != null && confirmDistance() >= teleportDistanceThreshold.get();
    }

    private double confirmDistance() {
        if (confirmReferencePos == null) return 0;
        return mc.player.getEntityPos().distanceTo(confirmReferencePos);
    }

    private Msg parsePrivateMessage(String message) {
        for (Pattern pattern : PRIVATE_MESSAGE_PATTERNS) {
            Matcher m = pattern.matcher(message);
            if (m.find()) {
                String sender = m.group(1);
                String body = m.group(2);
                if (sender == null || body == null) continue;
                if (mc.player != null && sender.equalsIgnoreCase(mc.player.getName().getString())) continue;
                return new Msg(sender.trim(), body.trim());
            }
        }

        return null;
    }

    private boolean tryHandleAutoKitRequest(Msg msg) {
        if (!autoKitRequestEnabled.get()) return false;
        if (msg == null) return false;

        String body = msg.body() == null ? "" : msg.body().trim();
        if (body.isEmpty()) return false;

        Matcher matcher = AUTO_KIT_REQUEST_PATTERN.matcher(body);
        if (!matcher.matches()) return false;

        String requester = msg.sender();
        String requestedKit = matcher.group(1) == null ? "" : matcher.group(1).trim();
        if (requestedKit.isEmpty()) {
            requestedKit = autoKitRequestDefaultKit.get().trim();
            if (requestedKit.isEmpty()) requestedKit = autoKitName.get().trim();
        }

        if (requestedKit.isEmpty()) {
            sendDirectMessage(requester, "KitBot: no kit configured. Set auto-kit-name or auto-kit-request-default-kit.");
            return true;
        }

        if (!isStartAllowedForCurrentServer()) {
            sendDirectMessage(requester, "KitBot: start blocked, server mismatch (" + requiredServerSubstring.get().trim() + ").");
            return true;
        }

        String senderKey = remoteSenderKey(requester);
        long now = System.currentTimeMillis();
        long cooldownMs = Math.max(0L, autoKitRequestCooldownSeconds.get() * 1000L);
        long lastRequestAt = lastAutoKitRequestAtMs.getOrDefault(senderKey, 0L);
        if (cooldownMs > 0 && now - lastRequestAt < cooldownMs) {
            long leftSec = Math.max(1L, (cooldownMs - (now - lastRequestAt) + 999L) / 1000L);
            sendDirectMessage(requester, "KitBot: request too soon, retry in " + leftSec + "s.");
            return true;
        }

        if (running || reconnectRecoveryActive || reconnectResumePending) {
            long busyIntervalMs = Math.max(1L, autoKitRequestBusyReplySeconds.get() * 1000L);
            long lastBusyAt = lastAutoKitBusyReplyAtMs.getOrDefault(senderKey, 0L);
            if (now - lastBusyAt >= busyIntervalMs) {
                sendDirectMessage(requester, "KitBot is busy right now (state=" + state + "), retry shortly.");
                lastAutoKitBusyReplyAtMs.put(senderKey, now);
            }
            return true;
        }

        RemoteCommandGateResult gate = checkAndRegisterRemoteCommand(requester, "start " + requester + " " + requestedKit);
        if (!gate.allowed()) {
            sendDirectMessage(requester, "KitBot: " + gate.message());
            return true;
        }

        start(requester, requestedKit, requester);
        lastAutoKitRequestAtMs.put(senderKey, now);

        if (running) {
            sendDirectMessage(requester, "KitBot: delivery started kit=" + requestedKit + ", return=" + getReturnStrategyValue() + ".");
        } else {
            sendDirectMessage(requester, "KitBot: request received but failed to start the cycle.");
        }

        return true;
    }

    private boolean containsWhitelistPlayer(String player) {
        return containsIgnoreCase(msgWhitelist.get(), player);
    }

    private boolean isDiscordSenderAllowed(String sender) {
        List<String> allowed = discordWhitelist.get();
        if (allowed.isEmpty()) return true;

        DiscordSenderInfo info = parseDiscordSenderInfo(sender);
        for (String entry : allowed) {
            if (entry == null) continue;
            String token = entry.trim();
            if (token.isEmpty()) continue;

            if (token.equalsIgnoreCase(info.raw())) return true;
            if (!info.username().isEmpty() && token.equalsIgnoreCase(info.username())) return true;
            if (!info.id().isEmpty() && token.equals(info.id())) return true;

            String mentionId = normalizeDiscordMentionToId(token);
            if (!mentionId.isEmpty() && mentionId.equals(info.id())) return true;
        }

        return false;
    }

    private boolean containsIgnoreCase(List<String> values, String value) {
        for (String entry : values) {
            if (entry.equalsIgnoreCase(value)) return true;
        }
        return false;
    }

    private synchronized RemoteCommandGateResult checkAndRegisterRemoteCommand(String sender, String command) {
        long now = System.currentTimeMillis();
        long windowMs = Math.max(0L, remoteRateLimitWindowSeconds.get() * 1000L);
        int maxCommands = Math.max(0, remoteRateLimitMaxCommands.get());
        long dedupMs = Math.max(0L, remoteDedupWindowMs.get());

        String senderKey = remoteSenderKey(sender);
        String commandKey = normalizeRemoteCommandKey(command);

        if (dedupMs > 0) {
            RemoteLastCommand last = remoteSenderLastCommand.get(senderKey);
            if (last != null && last.commandKey().equals(commandKey)) {
                long ageMs = now - last.timeMs();
                if (ageMs < dedupMs) {
                    long retryMs = Math.max(1L, dedupMs - ageMs);
                    long retrySec = Math.max(1L, (retryMs + 999L) / 1000L);
                    pruneRemoteRateState(now, windowMs, dedupMs);
                    return new RemoteCommandGateResult(false, "duplicate command blocked; retry in " + retrySec + "s");
                }
            }
            remoteSenderLastCommand.put(senderKey, new RemoteLastCommand(now, commandKey));
        } else {
            remoteSenderLastCommand.remove(senderKey);
        }

        if (windowMs > 0 && maxCommands > 0) {
            Deque<Long> history = remoteSenderCommandHistoryMs.computeIfAbsent(senderKey, key -> new ArrayDeque<>());
            trimRemoteCommandHistory(history, now, windowMs);

            if (history.size() >= maxCommands) {
                Long oldest = history.peekFirst();
                long retryMs = oldest == null ? windowMs : Math.max(1L, windowMs - (now - oldest));
                long retrySec = Math.max(1L, (retryMs + 999L) / 1000L);
                pruneRemoteRateState(now, windowMs, dedupMs);
                return new RemoteCommandGateResult(
                    false,
                    "rate limit exceeded; retry in " + retrySec + "s (" + history.size() + "/" + maxCommands + " in " + remoteRateLimitWindowSeconds.get() + "s)"
                );
            }

            history.addLast(now);
        } else {
            remoteSenderCommandHistoryMs.remove(senderKey);
        }

        pruneRemoteRateState(now, windowMs, dedupMs);
        return new RemoteCommandGateResult(true, "ok");
    }

    private synchronized String remoteRateStatusLine(String senderFilterRaw) {
        long now = System.currentTimeMillis();
        long windowMs = Math.max(0L, remoteRateLimitWindowSeconds.get() * 1000L);
        int maxCommands = Math.max(0, remoteRateLimitMaxCommands.get());
        long dedupMs = Math.max(0L, remoteDedupWindowMs.get());

        pruneRemoteRateState(now, windowMs, dedupMs);

        String senderFilter = senderFilterRaw == null ? "" : senderFilterRaw.trim();
        if (senderFilter.isEmpty()) {
            return "rate window=" + remoteRateLimitWindowSeconds.get() + "s"
                + " max=" + remoteRateLimitMaxCommands.get()
                + " dedup=" + remoteDedupWindowMs.get() + "ms"
                + " trackedSenders=" + remoteTrackedSenderCount();
        }

        String senderKey = remoteSenderKey(senderFilter);
        Deque<Long> history = remoteSenderCommandHistoryMs.get(senderKey);
        int used = history == null ? 0 : history.size();

        long windowLeftSec = 0;
        if (history != null && !history.isEmpty() && windowMs > 0) {
            Long oldest = history.peekFirst();
            if (oldest != null) {
                long leftMs = Math.max(0L, windowMs - (now - oldest));
                windowLeftSec = (leftMs + 999L) / 1000L;
            }
        }

        long dedupLeftMs = 0;
        String lastCommand = "-";
        RemoteLastCommand last = remoteSenderLastCommand.get(senderKey);
        if (last != null) {
            lastCommand = last.commandKey();
            if (dedupMs > 0) dedupLeftMs = Math.max(0L, dedupMs - (now - last.timeMs()));
        }

        return "rate sender=" + senderFilter
            + " used=" + used + "/" + (maxCommands <= 0 ? "off" : maxCommands)
            + " window=" + remoteRateLimitWindowSeconds.get() + "s"
            + " windowLeft=" + windowLeftSec + "s"
            + " dedup=" + remoteDedupWindowMs.get() + "ms"
            + " dedupLeft=" + dedupLeftMs + "ms"
            + " last=" + lastCommand
            + " trackedSenders=" + remoteTrackedSenderCount();
    }

    private synchronized void clearRemoteRateState() {
        remoteSenderCommandHistoryMs.clear();
        remoteSenderLastCommand.clear();
    }

    private synchronized boolean clearRemoteRateStateForSender(String sender) {
        String senderKey = remoteSenderKey(sender);
        boolean hadHistory = remoteSenderCommandHistoryMs.remove(senderKey) != null;
        boolean hadDedup = remoteSenderLastCommand.remove(senderKey) != null;
        return hadHistory || hadDedup;
    }

    private synchronized int remoteTrackedSenderCount() {
        Set<String> senders = new HashSet<>(remoteSenderCommandHistoryMs.keySet());
        senders.addAll(remoteSenderLastCommand.keySet());
        return senders.size();
    }

    private synchronized void pruneRemoteRateState(long nowMs, long windowMs, long dedupMs) {
        long historyWindow = windowMs > 0 ? windowMs : 60_000L;
        Iterator<Map.Entry<String, Deque<Long>>> historyIt = remoteSenderCommandHistoryMs.entrySet().iterator();
        while (historyIt.hasNext()) {
            Map.Entry<String, Deque<Long>> entry = historyIt.next();
            Deque<Long> history = entry.getValue();
            trimRemoteCommandHistory(history, nowMs, historyWindow);
            if (history.isEmpty()) historyIt.remove();
        }

        long dedupWindow = dedupMs > 0 ? dedupMs : 60_000L;
        Iterator<Map.Entry<String, RemoteLastCommand>> dedupIt = remoteSenderLastCommand.entrySet().iterator();
        while (dedupIt.hasNext()) {
            Map.Entry<String, RemoteLastCommand> entry = dedupIt.next();
            if (nowMs - entry.getValue().timeMs() >= dedupWindow) dedupIt.remove();
        }
    }

    private void trimRemoteCommandHistory(Deque<Long> history, long nowMs, long windowMs) {
        while (!history.isEmpty()) {
            Long ts = history.peekFirst();
            if (ts == null || nowMs - ts > windowMs) history.removeFirst();
            else break;
        }
    }

    private boolean isRemoteRateBypassCommand(String args) {
        if (args == null) return false;
        String[] split = args.trim().split("\\s+");
        if (split.length == 0 || split[0].isEmpty()) return false;
        String sub = split[0].toLowerCase(Locale.ROOT);
        return "ratestatus".equals(sub) || "ratereset".equals(sub);
    }

    private String remoteSenderKey(String sender) {
        if (sender == null) return "unknown";
        String trimmed = sender.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) return "unknown";
        return trimmed.replaceAll("\\s+", " ");
    }

    private String normalizeRemoteCommandKey(String command) {
        if (command == null) return "";
        return command.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private String normalizeRemoteArgs(String commandBody) {
        if (commandBody == null) return null;

        String trimmed = commandBody.trim();
        if (trimmed.isEmpty()) return null;
        if (trimmed.startsWith(".") || trimmed.startsWith("/")) trimmed = trimmed.substring(1).trim();
        if (trimmed.isEmpty()) return null;

        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("kitbot")) return trimmed.length() > 6 ? trimmed.substring(6).trim() : "";
        if (isRemoteSubcommand(trimmed)) return trimmed;
        return null;
    }

    private void sendRemoteReply(String targetPlayer, String result) {
        if (result == null || result.isBlank()) return;

        String oneLine = result.replace('\n', ' ').replace('\r', ' ').trim();
        if (oneLine.isEmpty()) return;

        String clipped = oneLine.length() > 180 ? oneLine.substring(0, 180) + "..." : oneLine;
        String safe = clipped.replace('<', '(').replace('>', ')');
        sendDirectMessage(targetPlayer, "[KitBot] " + safe);
    }

    private DiscordSenderInfo parseDiscordSenderInfo(String senderRaw) {
        String raw = senderRaw == null ? "" : senderRaw.trim();
        if (raw.isEmpty()) return new DiscordSenderInfo("", "", "");

        String username = raw;
        String id = "";

        int sep = raw.lastIndexOf(':');
        if (sep > 0 && sep < raw.length() - 1) {
            String candidateId = raw.substring(sep + 1).trim();
            if (candidateId.matches("\\d{5,}")) {
                id = candidateId;
                username = raw.substring(0, sep).trim();
            }
        }

        if (username.isEmpty()) username = raw;
        return new DiscordSenderInfo(raw, username, id);
    }

    private String normalizeDiscordMentionToId(String value) {
        String trimmed = value.trim();
        if (trimmed.matches("^<@!?\\d{5,}>$")) {
            String digits = trimmed.replaceAll("[^0-9]", "");
            return digits;
        }
        return "";
    }

    private boolean isRemoteSubcommand(String body) {
        String[] split = body.trim().split("\\s+");
        if (split.length == 0 || split[0].isEmpty()) return false;

        String sub = split[0].toLowerCase(Locale.ROOT);
        return sub.equals("start")
            || sub.equals("stop")
            || sub.equals("panic")
            || sub.equals("status")
            || sub.equals("targetstatus")
            || sub.equals("retrystatus")
            || sub.equals("retryreset")
            || sub.equals("discordstatus")
            || sub.equals("discordenv")
            || sub.equals("discordrestart")
            || sub.equals("discordrefresh")
            || sub.equals("events")
            || sub.equals("eventsclear")
            || sub.equals("ratestatus")
            || sub.equals("ratereset")
            || sub.equals("stats")
            || sub.equals("setradius")
            || sub.equals("setdroprange")
            || sub.equals("settp")
            || sub.equals("setstashhome")
            || sub.equals("setreturnmode")
            || sub.equals("setconfirm")
            || sub.equals("debug")
            || sub.equals("stopaftersuccess")
            || sub.equals("msgcontrol")
            || sub.equals("feedbackparser")
            || sub.equals("feedbackchatfilter")
            || sub.equals("feedbackregex")
            || sub.equals("discordqueue")
            || sub.equals("setserverenforce")
            || sub.equals("setserverfilter")
            || sub.equals("setratelimit")
            || sub.equals("setdedup")
            || sub.equals("setdanger")
            || sub.equals("setdiscordwatchdog")
            || sub.equals("preset6b6t")
            || sub.equals("autokitrequest")
            || sub.equals("autokitdefault")
            || sub.equals("autokitcooldown")
            || sub.equals("setautotarget")
            || sub.equals("setautokit")
            || sub.equals("setcooldowns")
            || sub.equals("cooldownstatus")
            || sub.equals("auto")
            || sub.equals("whitelist");
    }

    private void ensureAutoReconnectEnabled() {
        if (!enableMeteorAutoReconnect.get()) return;

        AutoReconnect autoReconnect = Modules.get().get(AutoReconnect.class);
        if (autoReconnect != null && !autoReconnect.isActive()) {
            autoReconnect.enable();
            actionLog("reconnect -> enabled Meteor Auto Reconnect");
        }
    }

    private void ensureAutoRespawnEnabled() {
        if (!enableMeteorAutoRespawn.get()) return;

        AutoRespawn autoRespawn = Modules.get().get(AutoRespawn.class);
        if (autoRespawn != null && !autoRespawn.isActive()) {
            autoRespawn.enable();
            actionLog("respawn -> enabled Meteor Auto Respawn");
        }
    }

    private void ensureAutoEatEnabledAndConfigured() {
        if (!enableAutoEatOnStart.get()) return;

        AutoEat autoEat = Modules.get().get(AutoEat.class);
        if (autoEat == null) {
            warningLog("autoeat -> Auto Eat module not found");
            return;
        }

        if (applyAutoEatPresetOnStart.get()) applyAutoEatPreset(autoEat);

        if (!autoEat.isActive()) {
            autoEat.enable();
            actionLog("autoeat -> enabled");
        }
    }

    private void applyAutoEatPreset(AutoEat autoEat) {
        try {
            byte[] data = Base64.getDecoder().decode(AUTOEAT_CONFIG_B64.trim());
            NbtCompound tag = NbtIo.readCompressed(new DataInputStream(new ByteArrayInputStream(data)), NbtSizeTracker.ofUnlimitedBytes());
            if (tag == null) {
                warningLog("autoeat -> preset decode returned null");
                return;
            }

            Optional<NbtCompound> settingsTag = tag.getCompound("settings");
            if (settingsTag.isPresent()) autoEat.settings.fromTag(settingsTag.get());
            else autoEat.settings.fromTag(tag);

            actionLog("autoeat -> preset applied");
        } catch (Exception e) {
            warningLog("autoeat -> failed to apply preset: " + e.getClass().getSimpleName());
        }
    }

    private boolean isMainServerWelcomeMessage(String message) {
        return message.toLowerCase(Locale.ROOT).contains(MAIN_SERVER_WELCOME_PREFIX);
    }

    private boolean looksLikeOwnDeathMessage(String message) {
        if (mc.player == null) return false;
        String lower = message.toLowerCase(Locale.ROOT);
        String self = mc.player.getName().getString().toLowerCase(Locale.ROOT);
        if (!lower.contains(self)) return false;

        return lower.contains(" died")
            || lower.contains(" was slain")
            || lower.contains(" was killed")
            || lower.contains(" blew up")
            || lower.contains(" hit the ground")
            || lower.contains(" fell")
            || lower.contains(" burned")
            || lower.contains(" drowned");
    }

    private boolean looksLikeBaritoneBreakInstruction(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        if (!lower.contains("[baritone]")) return false;
        return lower.contains("break")
            || lower.contains("breaking")
            || lower.contains("mine")
            || lower.contains("to get to goal");
    }

    private boolean isOwnKitBotMessage(String message) {
        return message.contains(METEOR_KITBOT_PREFIX);
    }

    private String abbreviateForLog(String message, int max) {
        if (message.length() <= max) return message;
        return message.substring(0, max - 3) + "...";
    }

    private void tickDelays() {
        if (clickDelayLeft > 0) clickDelayLeft--;
        if (commandDelayLeft > 0) commandDelayLeft--;
    }

    private void transition(State next, String reason) {
        state = next;
        stateTicks = 0;
        chatConfirmed = false;
        lastConfirmSource = "";
        infoLog("state -> " + next + " (" + reason + ")");
    }

    private void failAndStop(String reason) {
        running = false;
        totalErrors++;
        lastTargetOfflineNoticeAtMs = 0;
        dangerReturnActive = false;
        dangerCheckTicksLeft = 0;
        clearReconnectRecovery(true);
        transition(State.ERROR_STOPPED, reason);
        errorLog("error -> " + reason);
        if (!activeRequesterPlayer.isBlank()) {
            sendDirectMessage(activeRequesterPlayer, "KitBot errore: " + reason);
        }
        scheduleAutoRetryAfterError(reason);
    }

    private void stopInternal(String reason) {
        running = false;
        clearAutoStartSchedule();
        clearReconnectRecovery(true);
        retries = 0;
        dropRetries = 0;
        droppedThisTp = 0;
        noKitPasses = 0;
        containersCheckedInPass = 0;
        lootedCountAtPassStart = lootedCount;
        tpaRequestExpiresAtMs = 0;
        activeRequesterPlayer = "";
        waitingKillConfirmation = false;
        killDeathObserved = false;
        lastRequesterTpCooldownNoticeAtMs = 0;
        lastTargetOfflineNoticeAtMs = 0;
        watchdogRecoveries = 0;
        dangerReturnActive = false;
        dangerCheckTicksLeft = 0;
        stateTicks = 0;
        clickDelayLeft = 0;
        commandDelayLeft = 0;
        containerQueue.clear();
        failedOpenContainers.clear();
        currentContainerPos = null;
        confirmReferencePos = null;
        chatConfirmed = false;
        lastConfirmSource = "";
        clearRetryState("stop");
        clearRemoteRateState();
        lastAutoKitRequestAtMs.clear();
        lastAutoKitBusyReplyAtMs.clear();
        discordBotWatchdogTicksLeft = 0;
        discordBotRestartCooldownTicksLeft = 0;
        if (reason != null && !reason.isBlank()) debugLog("stop -> " + reason);
    }

    private void nudgeHotbarSelection() {
        if (mc.player == null || mc.interactionManager == null) return;

        int current = mc.player.getInventory().getSelectedSlot();
        int other = (current + 1) % 9;
        if (other == current) return;

        if (InvUtils.swap(other, true)) InvUtils.swapBack();
    }

    private void openCurrentContainer() {
        if (currentContainerPos == null) {
            transition(State.FIND_CONTAINER, "missing container pos");
            return;
        }

        if (!PlayerUtils.isWithin(currentContainerPos, radius.get() + 1.5)) {
            transition(State.FIND_CONTAINER, "container out of range");
            return;
        }

        mc.interactionManager.interactBlock(
            mc.player,
            Hand.MAIN_HAND,
            new BlockHitResult(Vec3d.ofCenter(currentContainerPos), Direction.UP, currentContainerPos, false)
        );
        clickDelayLeft = clickDelayTicks.get();
        actionLog("opened container at " + currentContainerPos.toShortString());
    }

    private void clearReconnectRecovery(boolean clearSavedState) {
        reconnectRecoveryActive = false;
        reconnectResumePending = false;
        waitingForMainServerWelcome = false;
        reconnectTicks = 0;
        lobbyPathRetryLeft = 0;
        lobbyPortalGoal = null;
        lobbyStartPos = null;
        lobbyStartYaw = 0;
        lobbyRecoveryRetries = 0;
        reconnectRecoveryAttempts = 0;
        reconnectBackoffTicksLeft = 0;
        reconnectLastPos = null;
        reconnectNoMoveTicks = 0;
        deactivatingForDisconnect = false;
        if (clearSavedState) stateBeforeDisconnect = State.FIND_CONTAINER;
    }

    private void closeCurrentScreen() {
        if (mc.currentScreen instanceof HandledScreen<?> handledScreen && handledScreen.getScreenHandler() != mc.player.playerScreenHandler) {
            mc.currentScreen.close();
        }
    }

    private void attemptAutoRespawnAfterKill() {
        if (!waitingKillConfirmation) return;
        if (mc.player == null) return;
        if (!(mc.currentScreen instanceof DeathScreen)) return;

        mc.player.requestRespawn();
        mc.setScreen(null);
        debugLog("kill -> requested auto respawn");
    }

    private String normalizeHomeCommand(String value) {
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return "/home stash";
        if (trimmed.startsWith("/")) return trimmed;
        return "/home " + trimmed;
    }

    private boolean isOn(String value) {
        String v = value.toLowerCase(Locale.ROOT);
        return v.equals("on") || v.equals("true") || v.equals("1") || v.equals("yes");
    }

    private void infoLog(String message) {
        recordEvent("INFO", message);
        ChatUtils.infoPrefix("KitBot", message);
    }

    private void actionLog(String message) {
        recordEvent("ACTION", message);
        ChatUtils.infoPrefix("KitBot", "action -> " + message);
    }

    private void warningLog(String message) {
        recordEvent("WARN", message);
        ChatUtils.warningPrefix("KitBot", message);
    }

    private void errorLog(String message) {
        recordEvent("ERROR", message);
        ChatUtils.errorPrefix("KitBot", message);
    }

    private void debugLog(String message) {
        recordEvent("DEBUG", message);
        if (debug.get()) ChatUtils.infoPrefix("KitBot", "debug -> " + message);
    }

    public record DiscordBridgeReply(int statusCode, boolean ok, String message) {}

    private record DiscordSenderInfo(String raw, String username, String id) {}

    private record RemoteCommandGateResult(boolean allowed, String message) {}

    private record RemoteLastCommand(long timeMs, String commandKey) {}

    private record QueuedDiscordCommand(String sender, String command, CompletableFuture<String> future) {}

    private record Msg(String sender, String body) {}

    private record EventEntry(long timeMs, String level, String message) {}
}
