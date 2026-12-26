import com.sun.jdi.Bootstrap;
import com.sun.jdi.ReferenceType;
import com.sun.jdi.VirtualMachine;
import com.sun.jdi.connect.AttachingConnector;
import com.sun.jdi.connect.Connector;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loopback-only JDK 21 JDI HotSwap helper invoked via single-file source launcher.
 * Usage: java LoopbackJdwpHotSwapper.java <port> <fqcn>=<class_file_path> [...]
 */
public final class LoopbackJdwpHotSwapper {
    public static void main(String[] args) {
        long startNs = System.nanoTime();
        if (args.length < 2) {
            System.out.println("{\"success\":false,\"error\":\"Usage: <port> <className>=<classFilePath>...\"}");
            System.exit(1);
        }

        int port;
        try {
            port = Integer.parseInt(args[0]);
            if (port < 1024 || port > 65535) {
                throw new IllegalArgumentException("Port out of bounds");
            }
        } catch (Exception e) {
            System.out.println("{\"success\":false,\"error\":\"Invalid port: " + escape(args[0]) + "\"}");
            System.exit(1);
            return;
        }

        AttachingConnector socketConnector = null;
        for (AttachingConnector conn : Bootstrap.virtualMachineManager().attachingConnectors()) {
            if ("com.sun.jdi.SocketAttach".equals(conn.name())) {
                socketConnector = conn;
                break;
            }
        }
        if (socketConnector == null) {
            System.out.println("{\"success\":false,\"error\":\"No com.sun.jdi.SocketAttach connector found\"}");
            System.exit(1);
            return;
        }

        VirtualMachine vm = null;
        List<String> redefined = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        try {
            Map<String, Connector.Argument> connArgs = socketConnector.defaultArguments();
            connArgs.get("hostname").setValue("127.0.0.1");
            connArgs.get("port").setValue(String.valueOf(port));
            Connector.Argument timeoutArg = connArgs.get("timeout");
            if (timeoutArg != null) {
                timeoutArg.setValue("5000");
            }
            vm = socketConnector.attach(connArgs);

            Map<ReferenceType, byte[]> redefMap = new LinkedHashMap<>();
            for (int i = 1; i < args.length; i++) {
                String spec = args[i];
                int eq = spec.indexOf('=');
                if (eq <= 0 || eq >= spec.length() - 1) {
                    throw new IllegalArgumentException("Invalid class spec (expected fqcn=path): " + spec);
                }
                String className = spec.substring(0, eq).replace('/', '.').trim();
                Path classFile = Path.of(spec.substring(eq + 1));
                byte[] bytecode = Files.readAllBytes(classFile);
                List<ReferenceType> loaded = vm.classesByName(className);
                if (loaded.isEmpty()) {
                    missing.add(className);
                    continue;
                }
                for (ReferenceType rt : loaded) {
                    redefMap.put(rt, bytecode);
                    redefined.add(rt.name());
                }
            }

            if (!redefMap.isEmpty()) {
                vm.redefineClasses(redefMap);
            }
            long ms = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            System.out.println(
                "{\"success\":" + (!redefined.isEmpty() && missing.isEmpty())
                    + ",\"redefined_classes\":" + jsonStringArray(redefined)
                    + ",\"missing_classes\":" + jsonStringArray(missing)
                    + ",\"duration_ms\":" + ms + "}"
            );
        } catch (Throwable t) {
            long ms = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            System.out.println(
                "{\"success\":false,\"redefined_classes\":" + jsonStringArray(redefined)
                    + ",\"missing_classes\":" + jsonStringArray(missing)
                    + ",\"duration_ms\":" + ms
                    + ",\"error\":\"" + escape(t.getClass().getSimpleName() + ": " + t.getMessage()) + "\"}"
            );
            System.exit(1);
        } finally {
            if (vm != null) {
                try {
                    vm.dispose();
                } catch (Throwable ignored) {}
            }
        }
    }

    private static String jsonStringArray(List<String> items) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('"').append(escape(items.get(i))).append('"');
        }
        sb.append(']');
        return sb.toString();
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
    }
}
