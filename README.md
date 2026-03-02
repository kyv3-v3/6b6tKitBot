# 6b6tkitbot (Meteor Addon)

Meteor addon focused on 6b6t automation: kit delivery, reconnect recovery, and Discord remote control.

## Requirements

- Java 21
- Meteor Client (snapshot compatible with 1.21.11)
- Node.js 20+ (only if you use the Discord bridge)

## Build

```bash
./gradlew clean build
```

The jar is generated in `build/libs/`.
Put the jar in `mods/` with Meteor.

## Quick In-Game Setup

```text
.kitbot preset6b6t competitive
.kitbot setautotarget <nick>
.kitbot setautokit crystal|totem
.kitbot setreturnmode kill
.kitbot auto on
.kitbot auto start
```

Status check:

```text
.kitbot status
```

## Discord (Optional)

Bot folder: `discord-bot/`.

Minimum addon-side config (`KitBot -> Control`):

- `discord-control` = ON
- `discord-control-token` = shared secret with the bot
- `discord-bot-directory` = path to `discord-bot`
- `discord-bot-start-command` = `npm start`

Bot config from addon (no hardcoded secrets):

- `discord-bot-token`
- `discord-bot-client-id`
- `discord-bot-guild-id` (optional)
- `discord-bot-allowed-user-ids` (optional)
- `discord-bot-allowed-role-ids` (optional)
- `auto-sync-discord-bot-env` (recommended ON)

After changing these values:

```text
.kitbot discordrefresh
```

`discordrefresh` syncs `discord-bot/.env` and restarts the bot process.

If you do not use autostart:

```bash
cd discord-bot
npm install
npm start
```

Discord command: `/kitbot` (button panel).

## Essential Commands

```text
.kitbot start <player> <kit>
.kitbot stop
.kitbot status
.kitbot auto status|on|off|start
.kitbot setautotarget <player>
.kitbot setautokit <kit|kit2>
.kitbot setreturnmode kill|home
.kitbot setcooldowns <tpaSec> <homeSec>
.kitbot cooldownstatus
.kitbot targetstatus
.kitbot retrystatus
.kitbot retryreset
.kitbot panic
.kitbot discordstatus
.kitbot discordenv status|sync
.kitbot discordrefresh
```

## Security

`discord-bot/.env` is local and gitignored.
Do not commit real tokens.

## CI/Release

- `Addon CI`: build on `push`/`pull_request`
- `Addon Release`: on `main` + `workflow_dispatch`, publishes GitHub releases
- Release asset: main jar only

## License

MIT.
Use, modify, and distribute freely, but keep copyright/license notices.
