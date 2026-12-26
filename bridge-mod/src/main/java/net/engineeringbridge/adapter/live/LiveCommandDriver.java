package net.engineeringbridge.adapter.live;

import net.engineeringbridge.gameplay.CommandBatchResult;
import net.engineeringbridge.gameplay.CommandExecutionResult;
import net.engineeringbridge.gameplay.GameplayActionResult;
import net.minecraft.client.MinecraftClient;
import net.minecraft.command.ReturnValueConsumer;
import net.minecraft.server.command.CommandOutput;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Synchronous server command and batch command execution driver with direct feedback capture.
 */
public final class LiveCommandDriver {
    public CommandExecutionResult runSingleServerCommand(
        IntegratedServer server,
        ServerPlayerEntity serverPlayer,
        int index,
        String rawCommand
    ) {
        String clean = (rawCommand != null) ? rawCommand.trim() : "";
        if (clean.startsWith("/")) {
            clean = clean.substring(1).trim();
        }
        if (clean.isEmpty()) {
            return new CommandExecutionResult(index, "", false, 0, List.of("Command cannot be empty"));
        }

        List<String> feedbackLines = new ArrayList<>();
        CommandOutput capture = new CommandOutput() {
            @Override
            public void sendMessage(Text message) {
                if (message != null) {
                    String s = message.getString();
                    if (s != null && !s.isBlank()) {
                        feedbackLines.add(s);
                    }
                }
            }

            @Override
            public boolean shouldReceiveFeedback() {
                return true;
            }

            @Override
            public boolean shouldTrackOutput() {
                return true;
            }

            @Override
            public boolean shouldBroadcastConsoleToOps() {
                return false;
            }
        };

        AtomicBoolean cmdSuccess = new AtomicBoolean(false);
        AtomicInteger cmdResult = new AtomicInteger(0);
        ReturnValueConsumer rvc = (successful, returnValue) -> {
            cmdSuccess.set(successful);
            cmdResult.set(returnValue);
        };

        ServerCommandSource baseSource = (serverPlayer != null)
            ? serverPlayer.getCommandSource()
            : server.getCommandSource();
        ServerCommandSource source = baseSource
            .withOutput(capture)
            .withLevel(4)
            .withReturnValueConsumer(rvc);

        try {
            server.getCommandManager().executeWithPrefix(source, clean);
        } catch (Throwable t) {
            cmdSuccess.set(false);
            feedbackLines.add("Command execution exception: " + t.getMessage());
        }

        return new CommandExecutionResult(index, clean, cmdSuccess.get(), cmdResult.get(), feedbackLines);
    }

    public GameplayActionResult executeCommand(String command) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("COMMAND", "Player not in game");
        }
        if (command == null || command.isBlank()) {
            return GameplayActionResult.failed("COMMAND", "Command cannot be empty");
        }
        String clean = command.trim();
        if (clean.startsWith("/")) {
            clean = clean.substring(1).trim();
        }
        if (clean.isEmpty()) {
            return GameplayActionResult.failed("COMMAND", "Command cannot be empty");
        }

        IntegratedServer server = client.getServer();
        if (server != null) {
            final String finalClean = clean;
            try {
                CommandExecutionResult res = LiveThreadExecutor.runOnServerSync(server, () -> {
                    ServerPlayerEntity serverPlayer = server.getPlayerManager().getPlayer(client.player.getUuid());
                    return runSingleServerCommand(server, serverPlayer, 0, finalClean);
                }, 10);

                String msg = res.feedback().isEmpty()
                    ? ("Executed command: /" + finalClean + " (success=" + res.success() + ")")
                    : String.join(" | ", res.feedback());
                return GameplayActionResult.ok(
                    "COMMAND",
                    msg,
                    Map.of(
                        "feedback", res.feedback(),
                        "command_success", res.success(),
                        "command_result", res.resultValue()
                    )
                );
            } catch (Exception e) {
                return GameplayActionResult.failed("COMMAND", "Server command execution failed: " + e.getMessage());
            }
        }

        final String fallbackCmd = clean;
        client.execute(() -> {
            if (client.player != null && client.player.networkHandler != null) {
                client.player.networkHandler.sendCommand(fallbackCmd);
            }
        });
        return GameplayActionResult.ok(
            "COMMAND",
            "Sent command to remote server: /" + clean,
            Map.of("feedback", List.of(), "command_success", true, "command_result", 1)
        );
    }

    public CommandBatchResult executeCommandBatch(List<String> commands, boolean stopOnError, boolean includeFeedback) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return CommandBatchResult.failed("Player not in game");
        }
        if (commands == null || commands.isEmpty()) {
            return CommandBatchResult.failed("Command list cannot be empty");
        }

        IntegratedServer server = client.getServer();
        if (server != null) {
            try {
                return LiveThreadExecutor.runOnServerSync(server, () -> {
                    long startNs = System.nanoTime();
                    ServerPlayerEntity serverPlayer = server.getPlayerManager().getPlayer(client.player.getUuid());
                    List<CommandExecutionResult> results = new ArrayList<>(commands.size());
                    int succeeded = 0;
                    int failed = 0;
                    boolean stoppedEarly = false;

                    for (int i = 0; i < commands.size(); i++) {
                        CommandExecutionResult r = runSingleServerCommand(server, serverPlayer, i, commands.get(i));
                        if (r.success()) succeeded++;
                        else failed++;
                        List<String> fb = (includeFeedback || !r.success()) ? r.feedback() : List.of();
                        results.add(new CommandExecutionResult(r.index(), r.command(), r.success(), r.resultValue(), fb));
                        if (!r.success() && stopOnError) {
                            stoppedEarly = true;
                            break;
                        }
                    }

                    long elapsedMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
                    return new CommandBatchResult(
                        failed == 0,
                        commands.size(),
                        succeeded,
                        failed,
                        stoppedEarly,
                        elapsedMs,
                        results,
                        null
                    );
                }, 30);
            } catch (Exception e) {
                return CommandBatchResult.failed("Batch command execution failed: " + e.getMessage());
            }
        }

        long startNs = System.nanoTime();
        List<CommandExecutionResult> fallbackResults = new ArrayList<>(commands.size());
        client.execute(() -> {
            if (client.player != null && client.player.networkHandler != null) {
                for (String raw : commands) {
                    if (raw != null && !raw.isBlank()) {
                        String clean = raw.trim();
                        if (clean.startsWith("/")) clean = clean.substring(1).trim();
                        if (!clean.isEmpty()) client.player.networkHandler.sendCommand(clean);
                    }
                }
            }
        });
        for (int i = 0; i < commands.size(); i++) {
            String raw = commands.get(i);
            String clean = raw == null ? "" : raw.trim();
            if (clean.startsWith("/")) clean = clean.substring(1).trim();
            fallbackResults.add(new CommandExecutionResult(i, clean, !clean.isEmpty(), clean.isEmpty() ? 0 : 1, List.of()));
        }
        long elapsedMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        return new CommandBatchResult(true, commands.size(), commands.size(), 0, false, elapsedMs, fallbackResults, null);
    }
}
