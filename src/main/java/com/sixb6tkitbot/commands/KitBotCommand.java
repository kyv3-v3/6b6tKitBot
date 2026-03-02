package com.sixb6tkitbot.commands;

import com.sixb6tkitbot.modules.KitBotModule;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.command.CommandSource;

import java.util.List;

public class KitBotCommand extends Command {
    public KitBotCommand() {
        super("kitbot", "Controls KitBot automation (by gqrl).");
    }

    @Override
    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.then(literal("start")
            .then(argument("player", StringArgumentType.word())
                .then(argument("kitName", StringArgumentType.greedyString()).executes(ctx -> {
                    KitBotModule module = module();
                    String player = StringArgumentType.getString(ctx, "player");
                    String kitName = StringArgumentType.getString(ctx, "kitName");

                    module.start(player, kitName);
                    info(module.statusLine());
                    return SINGLE_SUCCESS;
                }))));

        builder.then(literal("stop").executes(ctx -> {
            KitBotModule module = module();
            module.stop("local command");
            info("Stopped KitBot.");
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("status").executes(ctx -> {
            KitBotModule module = module();
            info(module.statusLine());
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("stats")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.statsLine());
                return SINGLE_SUCCESS;
            })
            .then(literal("reset").executes(ctx -> {
                KitBotModule module = module();
                module.resetStats();
                info("KitBot stats reset.");
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("setradius").then(argument("r", IntegerArgumentType.integer(2, 64)).executes(ctx -> {
            KitBotModule module = module();
            module.setRadiusValue(IntegerArgumentType.getInteger(ctx, "r"));
            info("radius=%s", module.getRadiusValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("setstashhome").then(argument("homeNameOrCommand", StringArgumentType.greedyString()).executes(ctx -> {
            KitBotModule module = module();
            module.setHomeCommandValue(StringArgumentType.getString(ctx, "homeNameOrCommand"));
            info("homeCommand=%s", module.getHomeCommandValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("setreturnmode").then(argument("mode", StringArgumentType.word()).executes(ctx -> {
            KitBotModule module = module();
            String mode = StringArgumentType.getString(ctx, "mode");
            module.setReturnStrategyValue(mode);
            info("returnMode=%s", module.getReturnStrategyValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("settp").then(argument("template", StringArgumentType.greedyString()).executes(ctx -> {
            KitBotModule module = module();
            module.setTpTemplateValue(StringArgumentType.getString(ctx, "template"));
            info("tpTemplate=%s", module.getTpTemplateValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("setconfirm").then(argument("regexOrPreset", StringArgumentType.greedyString()).executes(ctx -> {
            KitBotModule module = module();
            module.setConfirmRegexValue(StringArgumentType.getString(ctx, "regexOrPreset"));
            info("confirmRegex=%s", module.getConfirmRegexValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("setdroprange").then(argument("n", DoubleArgumentType.doubleArg(1, 10)).executes(ctx -> {
            KitBotModule module = module();
            module.setDropRangeValue(DoubleArgumentType.getDouble(ctx, "n"));
            info("dropRange=%s", module.getDropRangeValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("debug").then(argument("mode", StringArgumentType.word()).executes(ctx -> {
            KitBotModule module = module();
            String mode = StringArgumentType.getString(ctx, "mode");
            boolean enabled = isOn(mode);
            module.setDebugValue(enabled);
            info("debug=%s", module.getDebugValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("stopaftersuccess").then(argument("mode", StringArgumentType.word()).executes(ctx -> {
            KitBotModule module = module();
            String mode = StringArgumentType.getString(ctx, "mode");
            boolean enabled = isOn(mode);
            module.setStopAfterSuccessValue(enabled);
            info("stopAfterSuccess=%s", module.getStopAfterSuccessValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("msgcontrol").then(argument("mode", StringArgumentType.word()).executes(ctx -> {
            KitBotModule module = module();
            String mode = StringArgumentType.getString(ctx, "mode");
            boolean enabled = isOn(mode);
            module.setMsgControlValue(enabled);
            info("msgControl=%s", module.getMsgControlValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("feedbackparser")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("feedbackparser status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("mode", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String mode = StringArgumentType.getString(ctx, "mode");
                info(module.handleRawCommand("feedbackparser " + mode, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("feedbackchatfilter")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("feedbackchatfilter status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("mode", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String mode = StringArgumentType.getString(ctx, "mode");
                info(module.handleRawCommand("feedbackchatfilter " + mode, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("feedbackregex")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("feedbackregex status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("regexOrPreset", StringArgumentType.greedyString()).executes(ctx -> {
                KitBotModule module = module();
                String regex = StringArgumentType.getString(ctx, "regexOrPreset");
                info(module.handleRawCommand("feedbackregex " + regex, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("discordqueue")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("discordqueue status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("maxOrStatus", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String arg = StringArgumentType.getString(ctx, "maxOrStatus");
                info(module.handleRawCommand("discordqueue " + arg, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("discordstatus").executes(ctx -> {
            KitBotModule module = module();
            info(module.handleRawCommand("discordstatus", false, "local"));
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("discordrestart").executes(ctx -> {
            KitBotModule module = module();
            info(module.handleRawCommand("discordrestart", false, "local"));
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("discordrefresh").executes(ctx -> {
            KitBotModule module = module();
            info(module.handleRawCommand("discordrefresh", false, "local"));
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("discordenv")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("discordenv status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("mode", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String mode = StringArgumentType.getString(ctx, "mode");
                info(module.handleRawCommand("discordenv " + mode, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("setserverenforce")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("setserverenforce status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("mode", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String mode = StringArgumentType.getString(ctx, "mode");
                info(module.handleRawCommand("setserverenforce " + mode, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("setserverfilter")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("setserverfilter status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("value", StringArgumentType.greedyString()).executes(ctx -> {
                KitBotModule module = module();
                String value = StringArgumentType.getString(ctx, "value");
                info(module.handleRawCommand("setserverfilter " + value, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("setratelimit")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("setratelimit status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("windowSeconds", IntegerArgumentType.integer(0, 3600))
                .then(argument("maxCommands", IntegerArgumentType.integer(0, 500)).executes(ctx -> {
                    KitBotModule module = module();
                    int window = IntegerArgumentType.getInteger(ctx, "windowSeconds");
                    int max = IntegerArgumentType.getInteger(ctx, "maxCommands");
                    info(module.handleRawCommand("setratelimit " + window + " " + max, false, "local"));
                    return SINGLE_SUCCESS;
                })))
        );

        builder.then(literal("setdedup")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("setdedup status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("milliseconds", IntegerArgumentType.integer(0, 60000)).executes(ctx -> {
                KitBotModule module = module();
                int ms = IntegerArgumentType.getInteger(ctx, "milliseconds");
                info(module.handleRawCommand("setdedup " + ms, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("setdanger")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("setdanger status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("mode", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String mode = StringArgumentType.getString(ctx, "mode");
                info(module.handleRawCommand("setdanger " + mode, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("setdiscordwatchdog")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("setdiscordwatchdog status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("mode", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String mode = StringArgumentType.getString(ctx, "mode");
                info(module.handleRawCommand("setdiscordwatchdog " + mode, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("preset6b6t")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("preset6b6t status", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("mode", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String mode = StringArgumentType.getString(ctx, "mode");
                info(module.handleRawCommand("preset6b6t " + mode, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("autokitrequest")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.autoKitRequestStatusLine());
                return SINGLE_SUCCESS;
            })
            .then(argument("mode", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String mode = StringArgumentType.getString(ctx, "mode");
                if ("status".equalsIgnoreCase(mode)) {
                    info(module.autoKitRequestStatusLine());
                    return SINGLE_SUCCESS;
                }

                module.setAutoKitRequestValue(isOn(mode));
                info(module.autoKitRequestStatusLine());
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("autokitdefault").then(argument("kitNameOrUseAuto", StringArgumentType.greedyString()).executes(ctx -> {
            KitBotModule module = module();
            String value = StringArgumentType.getString(ctx, "kitNameOrUseAuto");
            if ("use-auto".equalsIgnoreCase(value) || "auto".equalsIgnoreCase(value)) value = "";
            module.setAutoKitRequestDefaultKitValue(value);
            info(module.autoKitRequestStatusLine());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("autokitcooldown").then(argument("seconds", IntegerArgumentType.integer(0, 600)).executes(ctx -> {
            KitBotModule module = module();
            int seconds = IntegerArgumentType.getInteger(ctx, "seconds");
            module.setAutoKitRequestCooldownSecondsValue(seconds);
            info(module.autoKitRequestStatusLine());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("setautotarget").then(argument("player", StringArgumentType.word()).executes(ctx -> {
            KitBotModule module = module();
            String player = StringArgumentType.getString(ctx, "player");
            module.setAutoTargetPlayerValue(player);
            info("autoTarget=%s", module.getAutoTargetPlayerValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("setautokit").then(argument("kitName", StringArgumentType.greedyString()).executes(ctx -> {
            KitBotModule module = module();
            String kitName = StringArgumentType.getString(ctx, "kitName");
            module.setAutoKitNameValue(kitName);
            info("autoKit=%s", module.getAutoKitNameValue());
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("setcooldowns")
            .then(argument("tpaSeconds", IntegerArgumentType.integer(1, 3600))
                .then(argument("homeSeconds", IntegerArgumentType.integer(1, 3600)).executes(ctx -> {
                    KitBotModule module = module();
                    int tpaSeconds = IntegerArgumentType.getInteger(ctx, "tpaSeconds");
                    int homeSeconds = IntegerArgumentType.getInteger(ctx, "homeSeconds");
                    module.setCustomCooldownsValue(tpaSeconds, homeSeconds);
                    String result = module.handleRawCommand("setcooldowns " + tpaSeconds + " " + homeSeconds, false, "local");
                    info(result);
                    return SINGLE_SUCCESS;
                })))
        );

        builder.then(literal("cooldownstatus").executes(ctx -> {
            KitBotModule module = module();
            String result = module.handleRawCommand("cooldownstatus", false, "local");
            info(result);
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("ratestatus")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("ratestatus", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("sender", StringArgumentType.greedyString()).executes(ctx -> {
                KitBotModule module = module();
                String sender = StringArgumentType.getString(ctx, "sender");
                info(module.handleRawCommand("ratestatus " + sender, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("ratereset")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.handleRawCommand("ratereset", false, "local"));
                return SINGLE_SUCCESS;
            })
            .then(argument("sender", StringArgumentType.greedyString()).executes(ctx -> {
                KitBotModule module = module();
                String sender = StringArgumentType.getString(ctx, "sender");
                info(module.handleRawCommand("ratereset " + sender, false, "local"));
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("auto")
            .executes(ctx -> {
                KitBotModule module = module();
                info(module.autoStatusLine());
                return SINGLE_SUCCESS;
            })
            .then(literal("status").executes(ctx -> {
                KitBotModule module = module();
                info(module.autoStatusLine());
                return SINGLE_SUCCESS;
            }))
            .then(literal("on").executes(ctx -> {
                KitBotModule module = module();
                module.setAutoModeValue(true);
                info(module.autoStatusLine());
                return SINGLE_SUCCESS;
            }))
            .then(literal("off").executes(ctx -> {
                KitBotModule module = module();
                module.setAutoModeValue(false);
                info(module.autoStatusLine());
                return SINGLE_SUCCESS;
            }))
            .then(literal("start").executes(ctx -> {
                KitBotModule module = module();
                String result = module.handleRawCommand("auto start", false, "local");
                info(result);
                return SINGLE_SUCCESS;
            }))
        );

        builder.then(literal("whitelist")
            .then(literal("add").then(argument("player", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String player = StringArgumentType.getString(ctx, "player");
                if (module.addWhitelistPlayer(player)) info("Added %s to whitelist.", player);
                else warning("%s already in whitelist.", player);
                return SINGLE_SUCCESS;
            })))
            .then(literal("remove").then(argument("player", StringArgumentType.word()).executes(ctx -> {
                KitBotModule module = module();
                String player = StringArgumentType.getString(ctx, "player");
                if (module.removeWhitelistPlayer(player)) info("Removed %s from whitelist.", player);
                else warning("%s not present in whitelist.", player);
                return SINGLE_SUCCESS;
            })))
            .then(literal("list").executes(ctx -> {
                KitBotModule module = module();
                List<String> players = module.getWhitelistPlayers();
                if (players.isEmpty()) info("Whitelist is empty.");
                else info("Whitelist: %s", String.join(", ", players));
                return SINGLE_SUCCESS;
            }))
        );
    }

    private KitBotModule module() {
        KitBotModule module = Modules.get().get(KitBotModule.class);
        if (module == null) throw new IllegalStateException("KitBot module not registered.");
        return module;
    }

    private boolean isOn(String value) {
        String v = value.toLowerCase();
        return v.equals("on") || v.equals("true") || v.equals("1") || v.equals("yes");
    }
}
