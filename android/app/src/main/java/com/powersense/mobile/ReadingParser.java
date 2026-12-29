package com.powersense.mobile;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** Frames newline-delimited ASCII readings, even when Bluetooth fragments a line. */
final class ReadingParser {
    private final StringBuilder line = new StringBuilder();
    private boolean discard;
    void accept(byte[] bytes, int count, Consumer<String> onLine) {
        for (int i=0;i<count;i++) {
            int b = bytes[i] & 255;
            if (b == 10) {
                if (!discard) {
                    String result=line.toString().trim();
                    if (!result.isEmpty()) onLine.accept(result);
                }
                line.setLength(0); discard=false;
            } else if (b != 13 && !discard) {
                if (line.length() >= 96 || b > 127) { line.setLength(0); discard=true; }
                else line.append((char)b);
            }
        }
    }
    static Double current(String line) {
        try {
            double amps=Double.parseDouble(line);
            return Double.isFinite(amps) && amps>=0 && amps<=100 ? amps : null;
        } catch (NumberFormatException ex) { return null; }
    }
}
