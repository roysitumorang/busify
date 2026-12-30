package com.roysitumorang.busify.helper;

/**
 * Writes log lines. {@code context} is "Class-method" and {@code label} is "Err" plus the name of the method that
 * failed, so a line leads straight to the code: {@code BusService-create ErrInsert ...}.
 */
public final class Log {
    private static final java.util.logging.Logger LOGGER = java.util.logging.Logger.getLogger("busify");
    /** Held here, because the JDK forgets the level of a logger nobody holds. */
    private static final java.util.logging.Logger KAFKA_LOGGER = java.util.logging.Logger.getLogger("org.apache.kafka");

    private Log() {
    }

    /** Called first in main, because the JDK reads the format once, when anything writes the first line. */
    public static void configure() {
        // one line per entry: time, level, logger, message, stack trace
        System.setProperty("java.util.logging.SimpleFormatter.format", "%1$tFT%1$tT.%1$tL%1$tz %4$s %3$s %5$s%6$s%n");
        // kafka-clients prints its whole configuration at INFO
        KAFKA_LOGGER.setLevel(java.util.logging.Level.WARNING);
    }

    public static void info(String context, String message) {
        LOGGER.info(context + " " + message);
    }

    public static void warning(String context, String label, String message) {
        LOGGER.warning(context + " " + label + " " + message);
    }

    public static void error(String context, String label, Throwable cause) {
        LOGGER.log(java.util.logging.Level.SEVERE, context + " " + label + " " + cause.getMessage(), cause);
    }
}
