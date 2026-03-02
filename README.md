# 6b6tkitbot (Meteor Addon)

Meteor addon for 6b6t kit delivery automation, reconnect recovery, and optional Discord remote control.

## How KitBot Works

When running, KitBot loops through this flow:

1. Scan nearby containers.
2. Find and take the configured kit item(s).
3. Send `/tpa` to the target player.
4. Wait for TP confirmation and target range.
5. Drop the kit.
6. Return using `/kill` (default) or `/home`.
7. Stop or continue based on your settings.

Important defaults:

- `return-strategy`: `kill`
- `stop-after-success`: `true`
- `stop-if-target-missing`: `true`
- `debug`: `true`
- Meteor `Auto Respawn`: enabled automatically when KitBot activates

## Requirements

- Java 21+
- Meteor Client (1.21.11 snapshot target)
- Node.js 20+ (only for Discord bridge)

## Build and Install

```bash
./gradlew clean build
```

Output jar: `build/libs/`

Put the jar in your Minecraft `mods/` folder (with Meteor).

## Quick Start (6b6t)

Set a recommended baseline:

```text
.kitbot preset6b6t competitive
```

Set your target and kit name:

```text
.kitbot setautotarget <player>
.kitbot setautokit crystal|totem
```

Choose return mode (`kill` is best for saving TP cooldown):

```text
.kitbot setreturnmode kill
```

Enable automation and arm it:

```text
.kitbot auto on
.kitbot auto start
```

Check status:

```text
.kitbot status
```

## Manual vs Auto Usage

Single manual delivery:

```text
.kitbot start <player> <kit>
```

Stop immediately:

```text
.kitbot stop
```

Continuous mode (instead of stopping after one success):

```text
.kitbot stopaftersuccess off
.kitbot auto on
.kitbot auto start
```

## Common Commands

```text
.kitbot status
.kitbot stats
.kitbot stats reset
.kitbot setcooldowns <tpaSec> <homeSec>
.kitbot cooldownstatus
.kitbot setreturnmode kill|home
.kitbot debug on|off
.kitbot stopaftersuccess on|off
.kitbot panic
```

## Discord (Optional)

`discord-bot/` provides a `/kitbot` button panel for remote control.

Minimum KitBot control settings:

- `discord-control` = ON
- `discord-control-token` = shared token
- `discord-bot-directory` = path to `discord-bot`
- `discord-bot-start-command` = `npm start`

After editing Discord settings in the addon:

```text
.kitbot discordrefresh
```

Manual bot start:

```bash
cd discord-bot
npm install
npm start
```

## Troubleshooting

- KitBot does not start: check server filter (`6b6t.org`) and target/kit values.
- TP seems blocked: run `.kitbot cooldownstatus` and increase cooldowns if needed.
- Bot stops after one run: this is expected with `stop-after-success=true`.
- Discord not responding: verify token match and run `.kitbot discordstatus`.

## Security

- `discord-bot/.env` is gitignored.
- Never commit real tokens.

## License

MIT.
