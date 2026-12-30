package com.roysitumorang.busify.cli;

import com.roysitumorang.busify.config.ApplicationConfig;
import com.roysitumorang.busify.config.Environment;
import com.roysitumorang.busify.router.Application;
import com.roysitumorang.busify.router.Router;
import java.time.Clock;

/** {@code routes}: every route and who may call it. */
final class RoutesCommand {
    private RoutesCommand() {
    }

    static void print() throws Exception {
        try (Application application =
                new Application(ApplicationConfig.from(Environment.load()), Clock.systemUTC())) {
            for (Router.Route route : application.router().routes()) {
                System.out.printf("%-6s %-45s %s%n", route.method(), route.path(), route.access().describe());
            }
        }
    }
}
