package com.rexhub.createapparel.commerce;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.rexhub.createapparel.citizen.population.CitizenPopulationManager;
import com.rexhub.createapparel.entity.Citizen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import java.util.Arrays;

public final class CommerceCommand {
    private CommerceCommand() {}

    public static ArgumentBuilder<CommandSourceStack, ?> citizen() {
        return Commands.argument("citizen", EntityArgument.entity())
                .then(Commands.literal("money")
                        .then(Commands.literal("get").executes(ctx -> citizen(ctx, "get")))
                        .then(Commands.literal("set").then(Commands.argument("amount", LongArgumentType.longArg(0))
                                .executes(ctx -> citizen(ctx, "set"))))
                        .then(Commands.literal("add").then(Commands.argument("amount", LongArgumentType.longArg())
                                .executes(ctx -> citizen(ctx, "add")))))
                .then(Commands.literal("shopping")
                        .then(Commands.literal("status").executes(ctx -> citizen(ctx, "status")))
                        .then(Commands.literal("start").executes(ctx -> citizen(ctx, "start"))));
    }

    public static ArgumentBuilder<CommandSourceStack, ?> district() {
        return Commands.literal("district").then(Commands.argument("district", UuidArgument.uuid())
                .then(Commands.literal("sales")
                        .then(Commands.literal("get").executes(ctx -> district(ctx, "get")))
                        .then(Commands.literal("set").then(Commands.argument("amount", LongArgumentType.longArg(0))
                                .executes(ctx -> district(ctx, "set")))))
                .then(Commands.literal("rank").then(Commands.literal("get").executes(ctx -> district(ctx, "rank"))))
                .then(Commands.literal("recalculate").executes(ctx -> district(ctx, "rank"))));
    }

    private static int citizen(CommandContext<CommandSourceStack> ctx, String action) throws CommandSyntaxException {
        var source = ctx.getSource();
        if (!(EntityArgument.getEntity(ctx, "citizen") instanceof Citizen citizen)) {
            source.sendFailure(Component.literal("Expected a loaded Citizen"));
            return 0;
        }
        var wallet = citizen.wallet();
        var currency = Currency.current();
        wallet.currency(currency);
        if (action.equals("set") || action.equals("add")) {
            long amount = LongArgumentType.getLong(ctx, "amount");
            try {
                long balance = action.equals("set") ? amount : Math.addExact(wallet.balance(), amount);
                if (balance > currency.maxConvertible()) throw new ArithmeticException();
                wallet.set(balance);
            } catch (ArithmeticException | IllegalArgumentException e) {
                source.sendFailure(Component.literal("Invalid balance"));
                return 0;
            }
        }
        if (action.equals("start") && !citizen.shopping().start()) {
            source.sendFailure(Component.literal("Shopping unavailable. " + citizen.shopping().status()));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(citizen.getStringUUID() + " " + wallet.balance() + " " + currency.unit()
                + (action.equals("status") || action.equals("start") ? " " + citizen.shopping().status() : "")), false);
        return 1;
    }

    private static int district(CommandContext<CommandSourceStack> ctx, String action) throws CommandSyntaxException {
        var source = ctx.getSource();
        var manager = CitizenPopulationManager.get(source.getLevel());
        var id = UuidArgument.getUuid(ctx, "district");
        var district = manager.data().district(id);
        if (district == null) {
            source.sendFailure(Component.literal("Unknown District in this dimension"));
            return 0;
        }
        var economy = manager.economy(district);
        if (action.equals("set")) {
            long amount = LongArgumentType.getLong(ctx, "amount");
            if (!economy.canSetToday(amount)) {
                source.sendFailure(Component.literal("Sales exceed the currency conversion limit"));
                return 0;
            }
            economy.today(amount, manager.data().population(id));
        }
        String unit = Currency.current().unit();
        source.sendSuccess(() -> Component.literal(district.name() + " " + id + " " + (action.equals("rank")
                ? economy.rank() + " maintain=" + economy.maintainPopulation() + " residents, " + economy.maintainSales()
                    + " " + unit + " shortage=" + economy.shortage() + "/" + com.rexhub.createapparel.config.ModConfigs.SERVER.economy.grace.get()
                : economy.total() + " " + unit + " today first " + Arrays.toString(economy.breakdown()))), false);
        return 1;
    }
}
