# KitBot Discord Bot Bridge

Discord bot that forwards `/kitbot` commands to the KitBot addon bridge running in Meteor client.

## Requirements

- Node.js 20+
- A Discord bot application
- KitBot addon loaded in Meteor client

## Setup

1. Install dependencies:
   ```bash
   npm install
   ```
2. Copy `.env.example` to `.env` and fill the values.
3. In Meteor -> `KitBot` settings:
   - Enable `discord-control`
   - Set `discord-control-token` to the same value as `KITBOT_SHARED_TOKEN`
   - Keep `discord-bridge-port` aligned with `KITBOT_ENDPOINT`
   - Optional: configure `discord-bot-token`, `discord-bot-client-id`, `discord-bot-guild-id`, `discord-bot-allowed-user-ids`, `discord-bot-allowed-role-ids`
   - Optional: enable `auto-sync-discord-bot-env` so addon rewrites `.env` automatically
   - Optional autostart from addon:
     - `auto-start-discord-bot` = ON
     - `discord-bot-directory` = path to this folder
     - `discord-bot-start-command` = `npm start`
4. Start the bot:
   ```bash
   npm start
   ```

## Slash command

- `/kitbot` opens a full control panel with buttons/modals:
  - Status and automation (`status`, `auto status`, `auto on/off/start`)
  - Start modal (`start <target> <kit...>`)
  - Auto profile modal (`setautotarget` + `setautokit`)
  - Cooldown modal (`setcooldowns`)
  - 6b6t preset apply (`preset6b6t competitive`)
  - Return mode buttons (`setreturnmode kill` / `setreturnmode home`)
  - Cooldown status (`cooldownstatus`)
  - Stats and stats reset (`stats`, `stats reset`)
  - Retry status and reset (`retrystatus`, `retryreset`)
  - Discord bridge/process status and refresh (`discordstatus`, `discordrefresh`)
  - Event journal and clear (`events`, `eventsclear`)
  - Remote rate-limit status and reset (`ratestatus`, `ratereset`)
  - Auto PM kit-request status/config via raw command (`autokitrequest`, `autokitdefault`, `autokitcooldown`)
  - `Arm Auto` (composite: `auto on` + `auto start`)
  - `Panic` (composite: `panic` + `auto off`)
- `/kitbot command:<raw command>` still works for direct commands

Examples:
- `/kitbot`
- `/kitbot command:status`
- `/kitbot command:start Player123 crystal|totem`
- `/kitbot command:setautotarget Player123`
- `/kitbot command:setautokit crystal|totem`
- `/kitbot command:setreturnmode kill`
- `/kitbot command:setcooldowns 90 120`
- `/kitbot command:cooldownstatus`
- `/kitbot command:targetstatus`
- `/kitbot command:retrystatus`
- `/kitbot command:retryreset`
- `/kitbot command:discordstatus`
- `/kitbot command:discordenv status`
- `/kitbot command:discordenv sync`
- `/kitbot command:discordrestart`
- `/kitbot command:discordrefresh`
- `/kitbot command:events 8`
- `/kitbot command:eventsclear`
- `/kitbot command:ratestatus`
- `/kitbot command:ratereset`
- `/kitbot command:autokitrequest status`
- `/kitbot command:autokitrequest on`
- `/kitbot command:autokitdefault crystal|totem`
- `/kitbot command:autokitcooldown 30`
- `/kitbot command:feedbackparser status`
- `/kitbot command:feedbackchatfilter on`
- `/kitbot command:feedbackregex default`
- `/kitbot command:discordqueue 120`
- `/kitbot command:setserverenforce on`
- `/kitbot command:setserverfilter 6b6t.org`
- `/kitbot command:setratelimit 20 8`
- `/kitbot command:setdedup 1500`
- `/kitbot command:setdanger on`
- `/kitbot command:setdiscordwatchdog on`
- `/kitbot command:preset6b6t competitive`
- `/kitbot command:preset6b6t status`
- `/kitbot command:panic`
- `/kitbot command:auto on`
- `/kitbot command:stats`
- `/kitbot command:stop`

## Security notes

- The addon bridge only binds to `127.0.0.1`.
- Keep `discord-control-token` non-empty.
- In KitBot `discord-whitelist`, you can allow by `username`, `userId`, `username:userId`, or `<@userId>`.
- Use `ALLOWED_USER_IDS` / `ALLOWED_ROLE_IDS` and KitBot `discord-whitelist` when possible.
