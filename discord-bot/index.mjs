import "dotenv/config";
import {
    ActionRowBuilder,
    ButtonBuilder,
    ButtonStyle,
    Client,
    GatewayIntentBits,
    ModalBuilder,
    REST,
    Routes,
    SlashCommandBuilder,
    TextInputBuilder,
    TextInputStyle
} from "discord.js";

const DISCORD_TOKEN = process.env.DISCORD_TOKEN;
const DISCORD_CLIENT_ID = process.env.DISCORD_CLIENT_ID;
const DISCORD_GUILD_ID = process.env.DISCORD_GUILD_ID;
const KITBOT_ENDPOINT = process.env.KITBOT_ENDPOINT || "http://127.0.0.1:17865/kitbot/command";
const KITBOT_SHARED_TOKEN = process.env.KITBOT_SHARED_TOKEN;
const ALLOWED_USER_IDS = parseCsvSet(process.env.ALLOWED_USER_IDS);
const ALLOWED_ROLE_IDS = parseCsvSet(process.env.ALLOWED_ROLE_IDS);
const CUSTOM = {
    STATUS: "kb:status",
    AUTO_STATUS: "kb:auto_status",
    AUTO_ON: "kb:auto_on",
    AUTO_OFF: "kb:auto_off",
    AUTO_START: "kb:auto_start",
    START_MODAL: "kb:start_modal",
    PROFILE_MODAL: "kb:profile_modal",
    COOLDOWN_MODAL: "kb:cooldown_modal",
    COOLDOWN_STATUS: "kb:cooldown_status",
    RETURN_KILL: "kb:return_kill",
    RETURN_HOME: "kb:return_home",
    ARM_AUTO: "kb:arm_auto",
    PANIC: "kb:panic",
    STATS: "kb:stats",
    STATS_RESET: "kb:stats_reset",
    RETRY_STATUS: "kb:retry_status",
    RETRY_RESET: "kb:retry_reset",
    DISCORD_STATUS: "kb:discord_status",
    DISCORD_REFRESH: "kb:discord_refresh",
    EVENTS: "kb:events",
    EVENTS_CLEAR: "kb:events_clear",
    RATE_STATUS: "kb:rate_status",
    RATE_RESET: "kb:rate_reset",
    PRESET_6B6T: "kb:preset_6b6t",
    STOP: "kb:stop",
    MODAL_START: "kb:start_submit",
    MODAL_PROFILE: "kb:profile_submit",
    MODAL_COOLDOWNS: "kb:cooldown_submit"
};
const FIELD_TARGET = "target_player";
const FIELD_KIT = "kit_name";
const FIELD_AUTO_TARGET = "auto_target_player";
const FIELD_AUTO_KIT = "auto_kit_name";
const FIELD_TPA_COOLDOWN = "tpa_cooldown_seconds";
const FIELD_HOME_COOLDOWN = "home_cooldown_seconds";

if (!DISCORD_TOKEN || !DISCORD_CLIENT_ID || !KITBOT_SHARED_TOKEN) {
    console.error("Missing required env vars: DISCORD_TOKEN, DISCORD_CLIENT_ID, KITBOT_SHARED_TOKEN");
    process.exit(1);
}

const commandSchema = new SlashCommandBuilder()
    .setName("kitbot")
    .setDescription("Control KitBot from Discord (buttons + raw command).")
    .addStringOption(option =>
        option
            .setName("command")
            .setDescription("Optional raw command, e.g. start PlayerName crystal|totem")
            .setRequired(false)
    );

const client = new Client({ intents: [GatewayIntentBits.Guilds] });

client.once("ready", async () => {
    console.log(`Logged in as ${client.user.tag}`);
    await registerCommands();
});

client.on("interactionCreate", async interaction => {
    try {
        if (interaction.isChatInputCommand()) await handleChatInput(interaction);
        else if (interaction.isButton()) await handleButton(interaction);
        else if (interaction.isModalSubmit()) await handleModalSubmit(interaction);
    } catch (error) {
        const msg = error instanceof Error ? error.message : String(error);
        console.error("Interaction handler failed:", msg);

        if (!interaction.replied && !interaction.deferred) {
            await interaction.reply({
                content: `Internal handler error: \`${clip(msg, 1500)}\``,
                ephemeral: true
            });
        } else if (interaction.deferred) {
            await interaction.editReply(`Internal handler error: \`${clip(msg, 1500)}\``);
        }
    }
});

client.login(DISCORD_TOKEN);

async function registerCommands() {
    const rest = new REST({ version: "10" }).setToken(DISCORD_TOKEN);
    const payload = [commandSchema.toJSON()];

    if (DISCORD_GUILD_ID) {
        await rest.put(Routes.applicationGuildCommands(DISCORD_CLIENT_ID, DISCORD_GUILD_ID), { body: payload });
        console.log(`Registered /kitbot in guild ${DISCORD_GUILD_ID}`);
        return;
    }

    await rest.put(Routes.applicationCommands(DISCORD_CLIENT_ID), { body: payload });
    console.log("Registered /kitbot globally. Propagation can take up to an hour.");
}

async function handleChatInput(interaction) {
    if (interaction.commandName !== "kitbot") return;

    if (!isInteractionAllowed(interaction)) {
        await interaction.reply({
            content: "You are not allowed to use this command.",
            ephemeral: true
        });
        return;
    }

    const command = interaction.options.getString("command");
    if (!command || !command.trim()) {
        await interaction.reply({
            content: "KitBot panel ready. Use these buttons:",
            ephemeral: true,
            components: buildPanelComponents()
        });
        return;
    }

    await interaction.deferReply({ ephemeral: true });
    await interaction.editReply(await executeBridgeCommand(command.trim(), interaction.user));
}

async function handleButton(interaction) {
    if (!interaction.customId.startsWith("kb:")) return;

    if (!isInteractionAllowed(interaction)) {
        await interaction.reply({
            content: "You are not allowed to use this panel.",
            ephemeral: true
        });
        return;
    }

    if (interaction.customId === CUSTOM.START_MODAL) {
        await interaction.showModal(createStartModal());
        return;
    }

    if (interaction.customId === CUSTOM.PROFILE_MODAL) {
        await interaction.showModal(createAutoProfileModal());
        return;
    }

    if (interaction.customId === CUSTOM.COOLDOWN_MODAL) {
        await interaction.showModal(createCooldownModal());
        return;
    }

    const mappedAction = actionFromButton(interaction.customId);
    if (!mappedAction) {
        await interaction.reply({
            content: "Unknown button action.",
            ephemeral: true
        });
        return;
    }

    await interaction.deferReply({ ephemeral: true });
    const content = mappedAction.type === "multi"
        ? await executeBridgeCommands(mappedAction.commands, interaction.user)
        : await executeBridgeCommand(mappedAction.command, interaction.user);

    await interaction.editReply({
        content,
        components: buildPanelComponents()
    });
}

async function handleModalSubmit(interaction) {
    if (!isInteractionAllowed(interaction)) {
        await interaction.reply({
            content: "You are not allowed to use this panel.",
            ephemeral: true
        });
        return;
    }

    if (interaction.customId === CUSTOM.MODAL_START) {
        const target = interaction.fields.getTextInputValue(FIELD_TARGET).trim();
        const kit = interaction.fields.getTextInputValue(FIELD_KIT).trim();
        if (!target || !kit) {
            await interaction.reply({
                content: "Target and kit are required.",
                ephemeral: true
            });
            return;
        }

        await interaction.deferReply({ ephemeral: true });
        await interaction.editReply({
            content: await executeBridgeCommand(`start ${target} ${kit}`, interaction.user),
            components: buildPanelComponents()
        });
        return;
    }

    if (interaction.customId === CUSTOM.MODAL_PROFILE) {
        const target = interaction.fields.getTextInputValue(FIELD_AUTO_TARGET).trim();
        const kit = interaction.fields.getTextInputValue(FIELD_AUTO_KIT).trim();
        if (!target || !kit) {
            await interaction.reply({
                content: "Auto target and auto kit are required.",
                ephemeral: true
            });
            return;
        }

        await interaction.deferReply({ ephemeral: true });
        const content = await executeBridgeCommands(
            [`setautotarget ${target}`, `setautokit ${kit}`],
            interaction.user
        );
        await interaction.editReply({
            content: `${content}\nNext: press \`Arm Auto\` to enable and start.`,
            components: buildPanelComponents()
        });
        return;
    }

    if (interaction.customId === CUSTOM.MODAL_COOLDOWNS) {
        const tpaRaw = interaction.fields.getTextInputValue(FIELD_TPA_COOLDOWN).trim();
        const homeRaw = interaction.fields.getTextInputValue(FIELD_HOME_COOLDOWN).trim();
        const tpa = Number.parseInt(tpaRaw, 10);
        const home = Number.parseInt(homeRaw, 10);

        if (!Number.isFinite(tpa) || !Number.isFinite(home) || tpa < 1 || home < 1 || tpa > 3600 || home > 3600) {
            await interaction.reply({
                content: "Cooldowns must be integers between 1 and 3600 seconds.",
                ephemeral: true
            });
            return;
        }

        await interaction.deferReply({ ephemeral: true });
        await interaction.editReply({
            content: await executeBridgeCommand(`setcooldowns ${tpa} ${home}`, interaction.user),
            components: buildPanelComponents()
        });
    }
}

async function executeBridgeCommand(command, user) {
    const result = await executeBridgeRaw(command, user);
    return formatBridgeResult(result);
}

async function executeBridgeCommands(commands, user) {
    const lines = [];

    for (let i = 0; i < commands.length; i++) {
        const command = commands[i];
        const result = await executeBridgeRaw(command, user);
        lines.push(`[${i + 1}/${commands.length}] \`${command}\` -> ${formatBridgeResult(result)}`);
    }

    return lines.join("\n");
}

async function executeBridgeRaw(command, user) {
    const sender = `${user.username}:${user.id}`;

    try {
        const response = await postBridge({
            token: KITBOT_SHARED_TOKEN,
            sender,
            command
        });

        return {
            ok: response.httpStatus >= 200 && response.httpStatus < 300 && response.body?.ok === true,
            status: response.httpStatus,
            message: clip(String(response.body?.message || "No response message.").replaceAll("`", "'"), 1200)
        };
    } catch (error) {
        const msg = error instanceof Error ? error.message : String(error);
        return {
            ok: false,
            status: 0,
            message: `Bridge request failed: ${clip(msg, 1200)}`
        };
    }
}

function buildPanelComponents() {
    const row1 = new ActionRowBuilder().addComponents(
        new ButtonBuilder().setCustomId(CUSTOM.STATUS).setLabel("Status").setStyle(ButtonStyle.Primary),
        new ButtonBuilder().setCustomId(CUSTOM.AUTO_STATUS).setLabel("Auto Status").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.AUTO_ON).setLabel("Auto ON").setStyle(ButtonStyle.Success),
        new ButtonBuilder().setCustomId(CUSTOM.AUTO_OFF).setLabel("Auto OFF").setStyle(ButtonStyle.Danger),
        new ButtonBuilder().setCustomId(CUSTOM.AUTO_START).setLabel("Auto Start").setStyle(ButtonStyle.Primary)
    );

    const row2 = new ActionRowBuilder().addComponents(
        new ButtonBuilder().setCustomId(CUSTOM.START_MODAL).setLabel("Start (target+kit)").setStyle(ButtonStyle.Success),
        new ButtonBuilder().setCustomId(CUSTOM.PROFILE_MODAL).setLabel("Set Auto Profile").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.COOLDOWN_MODAL).setLabel("Set Cooldowns").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.ARM_AUTO).setLabel("Arm Auto").setStyle(ButtonStyle.Success),
        new ButtonBuilder().setCustomId(CUSTOM.PRESET_6B6T).setLabel("Preset 6b6t").setStyle(ButtonStyle.Primary)
    );

    const row3 = new ActionRowBuilder().addComponents(
        new ButtonBuilder().setCustomId(CUSTOM.COOLDOWN_STATUS).setLabel("Cooldown Status").setStyle(ButtonStyle.Primary),
        new ButtonBuilder().setCustomId(CUSTOM.RETURN_KILL).setLabel("Return: Kill").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.RETURN_HOME).setLabel("Return: Home").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.STATS).setLabel("Stats").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.STATS_RESET).setLabel("Stats Reset").setStyle(ButtonStyle.Secondary)
    );

    const row4 = new ActionRowBuilder().addComponents(
        new ButtonBuilder().setCustomId(CUSTOM.RETRY_STATUS).setLabel("Retry Status").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.RETRY_RESET).setLabel("Retry Reset").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.DISCORD_STATUS).setLabel("Discord Status").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.STOP).setLabel("Stop").setStyle(ButtonStyle.Danger),
        new ButtonBuilder().setCustomId(CUSTOM.PANIC).setLabel("Panic (Panic+AutoOff)").setStyle(ButtonStyle.Danger)
    );

    const row5 = new ActionRowBuilder().addComponents(
        new ButtonBuilder().setCustomId(CUSTOM.DISCORD_REFRESH).setLabel("Refresh Bot").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.EVENTS).setLabel("Events").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.EVENTS_CLEAR).setLabel("Events Clear").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.RATE_STATUS).setLabel("Rate Status").setStyle(ButtonStyle.Secondary),
        new ButtonBuilder().setCustomId(CUSTOM.RATE_RESET).setLabel("Rate Reset").setStyle(ButtonStyle.Danger)
    );

    return [row1, row2, row3, row4, row5];
}

function createStartModal() {
    const modal = new ModalBuilder()
        .setCustomId(CUSTOM.MODAL_START)
        .setTitle("KitBot Start");

    const targetInput = new TextInputBuilder()
        .setCustomId(FIELD_TARGET)
        .setLabel("Target player")
        .setStyle(TextInputStyle.Short)
        .setRequired(true)
        .setMaxLength(16)
        .setPlaceholder("Player123");

    const kitInput = new TextInputBuilder()
        .setCustomId(FIELD_KIT)
        .setLabel("Kit name(s)")
        .setStyle(TextInputStyle.Short)
        .setRequired(true)
        .setMaxLength(120)
        .setPlaceholder("crystal|totem");

    modal.addComponents(
        new ActionRowBuilder().addComponents(targetInput),
        new ActionRowBuilder().addComponents(kitInput)
    );

    return modal;
}

function createAutoProfileModal() {
    const modal = new ModalBuilder()
        .setCustomId(CUSTOM.MODAL_PROFILE)
        .setTitle("KitBot Auto Profile");

    const targetInput = new TextInputBuilder()
        .setCustomId(FIELD_AUTO_TARGET)
        .setLabel("Auto target player")
        .setStyle(TextInputStyle.Short)
        .setRequired(true)
        .setMaxLength(16)
        .setPlaceholder("Player123");

    const kitInput = new TextInputBuilder()
        .setCustomId(FIELD_AUTO_KIT)
        .setLabel("Auto kit name(s)")
        .setStyle(TextInputStyle.Short)
        .setRequired(true)
        .setMaxLength(120)
        .setPlaceholder("crystal|totem");

    modal.addComponents(
        new ActionRowBuilder().addComponents(targetInput),
        new ActionRowBuilder().addComponents(kitInput)
    );

    return modal;
}

function createCooldownModal() {
    const modal = new ModalBuilder()
        .setCustomId(CUSTOM.MODAL_COOLDOWNS)
        .setTitle("KitBot Cooldowns");

    const tpaCooldownInput = new TextInputBuilder()
        .setCustomId(FIELD_TPA_COOLDOWN)
        .setLabel("TPA cooldown (seconds)")
        .setStyle(TextInputStyle.Short)
        .setRequired(true)
        .setMaxLength(4)
        .setPlaceholder("90");

    const homeCooldownInput = new TextInputBuilder()
        .setCustomId(FIELD_HOME_COOLDOWN)
        .setLabel("Home cooldown (seconds)")
        .setStyle(TextInputStyle.Short)
        .setRequired(true)
        .setMaxLength(4)
        .setPlaceholder("120");

    modal.addComponents(
        new ActionRowBuilder().addComponents(tpaCooldownInput),
        new ActionRowBuilder().addComponents(homeCooldownInput)
    );

    return modal;
}

function actionFromButton(customId) {
    if (customId === CUSTOM.STATUS) return { type: "single", command: "status" };
    if (customId === CUSTOM.AUTO_STATUS) return { type: "single", command: "auto status" };
    if (customId === CUSTOM.AUTO_ON) return { type: "single", command: "auto on" };
    if (customId === CUSTOM.AUTO_OFF) return { type: "single", command: "auto off" };
    if (customId === CUSTOM.AUTO_START) return { type: "single", command: "auto start" };
    if (customId === CUSTOM.COOLDOWN_STATUS) return { type: "single", command: "cooldownstatus" };
    if (customId === CUSTOM.RETURN_KILL) return { type: "single", command: "setreturnmode kill" };
    if (customId === CUSTOM.RETURN_HOME) return { type: "single", command: "setreturnmode home" };
    if (customId === CUSTOM.STATS) return { type: "single", command: "stats" };
    if (customId === CUSTOM.STATS_RESET) return { type: "single", command: "stats reset" };
    if (customId === CUSTOM.RETRY_STATUS) return { type: "single", command: "retrystatus" };
    if (customId === CUSTOM.RETRY_RESET) return { type: "single", command: "retryreset" };
    if (customId === CUSTOM.DISCORD_STATUS) return { type: "single", command: "discordstatus" };
    if (customId === CUSTOM.DISCORD_REFRESH) return { type: "single", command: "discordrefresh" };
    if (customId === CUSTOM.EVENTS) return { type: "single", command: "events 8" };
    if (customId === CUSTOM.EVENTS_CLEAR) return { type: "single", command: "eventsclear" };
    if (customId === CUSTOM.RATE_STATUS) return { type: "single", command: "ratestatus" };
    if (customId === CUSTOM.RATE_RESET) return { type: "single", command: "ratereset" };
    if (customId === CUSTOM.PRESET_6B6T) return { type: "single", command: "preset6b6t competitive" };
    if (customId === CUSTOM.STOP) return { type: "single", command: "stop" };
    if (customId === CUSTOM.ARM_AUTO) return { type: "multi", commands: ["auto on", "auto start"] };
    if (customId === CUSTOM.PANIC) return { type: "multi", commands: ["panic", "auto off"] };
    return null;
}

function formatBridgeResult(result) {
    if (!result) return "Error: no bridge response";
    const msg = clip(String(result.message || "No response message.").replaceAll("`", "'"), 1800);
    if (result.ok) return `OK: \`${msg}\``;
    if (result.status > 0) return `Error ${result.status}: \`${msg}\``;
    return `Error: \`${msg}\``;
}

async function postBridge(payload) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 10_000);

    try {
        const response = await fetch(KITBOT_ENDPOINT, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload),
            signal: controller.signal
        });

        let json = null;
        try {
            json = await response.json();
        } catch {
            json = null;
        }

        return { httpStatus: response.status, body: json };
    } finally {
        clearTimeout(timer);
    }
}

function isInteractionAllowed(interaction) {
    if (ALLOWED_USER_IDS.size === 0 && ALLOWED_ROLE_IDS.size === 0) return true;
    if (ALLOWED_USER_IDS.has(interaction.user.id)) return true;

    if (ALLOWED_ROLE_IDS.size > 0 && interaction.inGuild() && interaction.member && "roles" in interaction.member) {
        const roles = interaction.member.roles;
        if ("cache" in roles) {
            for (const roleId of ALLOWED_ROLE_IDS) {
                if (roles.cache.has(roleId)) return true;
            }
        }
    }

    return false;
}

function parseCsvSet(value) {
    const out = new Set();
    if (!value) return out;

    for (const token of value.split(",")) {
        const trimmed = token.trim();
        if (trimmed) out.add(trimmed);
    }

    return out;
}

function clip(value, maxLen) {
    if (!value) return "";
    if (value.length <= maxLen) return value;
    return `${value.slice(0, maxLen - 3)}...`;
}
