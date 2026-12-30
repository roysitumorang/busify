package com.roysitumorang.busify.cli;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** The commands of the program. {@code java -jar busify.jar} without arguments lists them. */
public final class CommandLine {
    private static final String USAGE = """
            Usage: java -jar busify.jar <command>

              run                                          start the server
              migration run                                update the database schema
              migration down [how many] [--yes]            undo the last migrations, 1 when not said; asks first
              migration status                             list the migrations, and whether each one ran
              migration new <name>                         create the two empty files of a migration
              account create_owner <username> <full name>  create an owner; asks for the password
              keys                                         print a new pair of RSA keys for .env
              routes                                       list every route with its roles
              version                                      print the version
            """;

    private CommandLine() {
    }

    public static void run(String[] arguments) throws Exception {
        String command = String.join(" ", Arrays.copyOf(arguments, Math.min(arguments.length, 2)));
        switch (command) {
            case "run" -> RunCommand.run();
            case "migration run" -> MigrationCommand.migrate();
            case "migration down" -> migrateDown(arguments);
            case "migration status" -> MigrationCommand.printStatuses();
            case "migration new" -> MigrationCommand.create(argument(arguments, 2));
            case "account create_owner" -> AccountCommand.createOwner(argument(arguments, 2), argument(arguments, 3));
            case "keys" -> KeysCommand.print();
            case "routes" -> RoutesCommand.print();
            case "version" -> System.out.println("busify " + version());
            default -> System.out.print(USAGE);
        }
    }

    private static void migrateDown(String[] arguments) throws IOException {
        List<String> options = new ArrayList<>(Arrays.asList(arguments).subList(2, arguments.length));
        boolean isAgreed = options.remove("--yes");
        if (options.size() > 1) {
            throw new IllegalArgumentException("too many arguments\n" + USAGE);
        }
        MigrationCommand.migrateDown(options.isEmpty() ? "1" : options.getFirst(), isAgreed);
    }

    private static String argument(String[] arguments, int index) {
        if (arguments.length <= index || arguments[index].isBlank()) {
            throw new IllegalArgumentException("an argument is missing\n" + USAGE);
        }
        return arguments[index];
    }

    private static String version() {
        return Objects.requireNonNullElse(CommandLine.class.getPackage().getImplementationVersion(), "development");
    }
}
