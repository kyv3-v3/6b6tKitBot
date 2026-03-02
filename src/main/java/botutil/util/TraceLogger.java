package botutil.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class TraceLogger {
    private static final Path LOG_FILE = Path.of(System.getProperty("user.home"), ".kitbot-trace.log");
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final Object LOCK = new Object();

    public static void log(String message) {
        String line = FORMATTER.format(LocalDateTime.now()) + " " + message;
        System.out.println(line);
        synchronized (LOCK) {
            try {
                Files.createDirectories(LOG_FILE.getParent());
                Files.writeString(LOG_FILE, line + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ignored) {
            }
        }
    }

    public static void log(Throwable t) {
        log("Throwable: " + t);
        t.printStackTrace(System.out);
    }
}
