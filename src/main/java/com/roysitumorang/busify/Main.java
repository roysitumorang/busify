package com.roysitumorang.busify;

import com.roysitumorang.busify.cli.CommandLine;
import com.roysitumorang.busify.helper.Log;

/** Where the program starts: hands the command line to {@link CommandLine}. */
public final class Main {
    private Main() {
    }

    public static void main(String[] arguments) {
        Log.configure();
        // the JDK HTTP server answers small responses at once instead of waiting to fill a packet
        System.setProperty("sun.net.httpserver.nodelay", "true");
        // a client gets this many seconds to send its request, so slow clients can't hold connections
        System.setProperty("sun.net.httpserver.maxReqTime", "30");
        try {
            CommandLine.run(arguments);
        } catch (Exception exception) {
            Log.error("Main", "ErrRun", exception);
            // systemd, cron and scripts see that the command failed
            System.exit(1);
        }
    }
}
