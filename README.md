# KitBot 6b6t (Meteor Addon)

Addon per Meteor Client pensato per 6b6t: delivery kit automatico, recovery dopo disconnect, controllo remoto da Discord.

## Requisiti

- Java 21
- Meteor Client (snapshot compatibile con 1.21.11)
- Node.js 20+ (solo se usi il bridge Discord)

## Build

```bash
./gradlew clean build
```

Jar generato in `build/libs/`.
Metti il jar in `mods/` insieme a Meteor.

## Setup rapido in gioco

```text
.kitbot preset6b6t competitive
.kitbot setautotarget <nick>
.kitbot setautokit crystal|totem
.kitbot setreturnmode kill
.kitbot auto on
.kitbot auto start
```

Controllo stato:

```text
.kitbot status
```

## Discord (opzionale)

La cartella bot è `discord-bot/`.

Configurazione minima lato addon (`KitBot -> Control`):

- `discord-control` = ON
- `discord-control-token` = secret condiviso col bot
- `discord-bot-directory` = path a `discord-bot`
- `discord-bot-start-command` = `npm start`

Configurazione bot direttamente dall'addon (niente dati hardcoded):

- `discord-bot-token`
- `discord-bot-client-id`
- `discord-bot-guild-id` (opzionale)
- `discord-bot-allowed-user-ids` (opzionale)
- `discord-bot-allowed-role-ids` (opzionale)
- `auto-sync-discord-bot-env` (consigliato ON)

Dopo aver cambiato questi valori:

```text
.kitbot discordrefresh
```

`discordrefresh` fa sync di `discord-bot/.env` e riavvia il processo bot.

Se non usi autostart:

```bash
cd discord-bot
npm install
npm start
```

Comando Discord: `/kitbot` (pannello a bottoni).

## Comandi essenziali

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

## Sicurezza

`discord-bot/.env` è locale ed è ignorato da git.
Non committare token reali.

## CI/Release

- `Addon CI`: build su `push`/`pull_request`
- `Addon Release`: su `main` + `workflow_dispatch`, pubblica release GitHub
- Asset release: solo jar principale

## License

MIT.
Uso/modifica/distribuzione permessi, ma va mantenuto il notice di copyright/licenza.
