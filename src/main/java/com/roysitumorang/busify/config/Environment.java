package com.roysitumorang.busify.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Reads settings from environment variables, and from the file .env for those that aren't set. */
public final class Environment {
    private final Map<String, String> values;

    public Environment(Map<String, String> values) {
        this.values = Map.copyOf(values);
    }

    /** The process's environment on top of the .env file in the working directory. */
    public static Environment load() throws IOException {
        Map<String, String> values = new HashMap<>();
        Path file = Path.of(".env");
        if (Files.exists(file)) {
            values.putAll(parse(Files.readString(file)));
        }
        values.putAll(System.getenv());
        return new Environment(values);
    }

    /** Parses KEY=value lines; blank lines and lines starting with # are skipped, quotes around a value dropped. */
    static Map<String, String> parse(String text) {
        Map<String, String> values = new HashMap<>();
        for (String line : text.lines().map(String::strip).toList()) {
            int separator = line.indexOf('=');
            if (line.startsWith("#") || separator < 1) {
                continue;
            }
            String value = line.substring(separator + 1).strip();
            if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1);
            }
            values.put(line.substring(0, separator).strip(), value);
        }
        return values;
    }

    public String required(String name) {
        String value = values.getOrDefault(name, "");
        if (value.isBlank()) {
            throw new IllegalStateException("env " + name + " is required, see .env.sample");
        }
        return value;
    }

    public String optional(String name, String defaultValue) {
        String value = values.getOrDefault(name, "");
        return value.isBlank() ? defaultValue : value;
    }

    public int number(String name, int defaultValue, int minimum, int maximum) {
        String value = optional(name, String.valueOf(defaultValue));
        try {
            int number = Integer.parseInt(value);
            if (number >= minimum && number <= maximum) {
                return number;
            }
        } catch (NumberFormatException exception) {
            // answered below, like a number out of range
        }
        throw new IllegalStateException("env " + name + " must be a whole number from " + minimum + " to " + maximum);
    }
}
