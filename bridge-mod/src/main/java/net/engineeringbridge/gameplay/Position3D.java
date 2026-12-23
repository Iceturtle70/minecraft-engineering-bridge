package net.engineeringbridge.gameplay;

import java.util.Locale;

public record Position3D(double x, double y, double z) {
    public String toJson() {
        return String.format(Locale.ROOT, "{\"x\":%.2f,\"y\":%.2f,\"z\":%.2f}", x, y, z);
    }
}
