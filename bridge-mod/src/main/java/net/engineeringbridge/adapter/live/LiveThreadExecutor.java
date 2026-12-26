package net.engineeringbridge.adapter.live;

import net.minecraft.client.MinecraftClient;
import net.minecraft.server.integrated.IntegratedServer;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Shared synchronous execution helpers for client render thread and integrated server thread.
 */
public final class LiveThreadExecutor {
    private LiveThreadExecutor() {}

    public static <T> T runOnClientSync(MinecraftClient client, Supplier<T> task, long timeoutSeconds) throws Exception {
        if (client.isOnThread()) {
            return task.get();
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        client.execute(() -> {
            try {
                future.complete(task.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return future.get(timeoutSeconds, TimeUnit.SECONDS);
    }

    public static <T> T runOnServerSync(IntegratedServer server, Supplier<T> task, long timeoutSeconds) throws Exception {
        if (server.isOnThread()) {
            return task.get();
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        server.execute(() -> {
            try {
                future.complete(task.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return future.get(timeoutSeconds, TimeUnit.SECONDS);
    }
}
