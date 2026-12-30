package com.roysitumorang.busify;

import com.roysitumorang.busify.cli.KeysCommand;
import com.roysitumorang.busify.config.ApplicationConfig;
import com.roysitumorang.busify.config.Environment;
import com.roysitumorang.busify.router.Application;
import com.roysitumorang.busify.router.Router;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.time.Clock;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Keeps docs/specs, the code and the tests together. A rule such as BKG-07 is written once in a specification as
 * {@code **BKG-07**}; this test fails when a rule has no test, when the code or a test names a rule that isn't
 * written down, or when a route is missing from the specifications.
 */
class SpecificationTest {
    private static final Pattern RULE = Pattern.compile("\\b(?:USR|MST|AST|MNT|HR|PAY|ATT|LEV|RTE|TRP|BKG|EVT|RPT|NTF|PMT|EML|PSH)-\\d{2}\\b");
    private static final Pattern RULE_RANGE = Pattern.compile("(\\w+)-(\\d{2}) to \\1-(\\d{2})");
    private static final Pattern WRITTEN_RULE = Pattern.compile("^- \\*\\*([A-Z]+-\\d{2})\\*\\*", Pattern.MULTILINE);
    private static final Pattern WRITTEN_ROUTE =
            Pattern.compile("^\\| `(GET|POST|PUT|DELETE) (/\\S*)` \\| ([^|]+) \\|", Pattern.MULTILINE);

    private static String read(Path folder, String ending) throws IOException {
        StringBuilder text = new StringBuilder();
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.filter(path -> path.toString().endsWith(ending)).sorted().toList()) {
                if (!file.endsWith("SpecificationTest.java")) {
                    text.append(Files.readString(file)).append('\n');
                }
            }
        }
        return text.toString();
    }

    private static Set<String> rulesIn(String text) {
        Set<String> rules = new java.util.TreeSet<>();
        Matcher rule = RULE.matcher(text);
        while (rule.find()) {
            rules.add(rule.group());
        }
        Matcher range = RULE_RANGE.matcher(text);
        while (range.find()) {
            for (int number = Integer.parseInt(range.group(2)); number <= Integer.parseInt(range.group(3)); number++) {
                rules.add(String.format("%s-%02d", range.group(1), number));
            }
        }
        return rules;
    }

    private static List<String> writtenRules() throws IOException {
        return WRITTEN_RULE.matcher(read(Path.of("docs/specs"), ".md")).results().map(rule -> rule.group(1)).toList();
    }

    @Test
    @DisplayName("each rule is written once and has a test")
    void rulesHaveTests() throws IOException {
        List<String> written = writtenRules();
        assertEquals(written.size(), new HashSet<>(written).size(), "a rule is written twice");
        Set<String> untested = new java.util.TreeSet<>(written);
        untested.removeAll(rulesIn(read(Path.of("src/test"), ".java")));
        assertEquals(Set.of(), untested, "rules without a test");
    }

    @Test
    @DisplayName("each rule the code or a test names is written")
    void namedRulesAreWritten() throws IOException {
        Set<String> named = rulesIn(read(Path.of("src"), ".java"));
        named.removeAll(writtenRules());
        assertEquals(Set.of(), named, "rules that no specification has");
    }

    @Test
    @DisplayName("each specification the code points to exists")
    void namedFilesExist() throws IOException {
        Matcher name = Pattern.compile("docs/[\\w/-]+\\.md").matcher(read(Path.of("src"), ".java"));
        while (name.find()) {
            assertTrue(Files.exists(Path.of(name.group())), name.group());
        }
    }

    @Test
    @DisplayName("each route is in a specification, with its roles")
    void routesAreWritten() throws Exception {
        Set<String> written = new java.util.TreeSet<>();
        Matcher route = WRITTEN_ROUTE.matcher(read(Path.of("docs/specs"), ".md"));
        while (route.find()) {
            written.add(route.group(1) + " " + route.group(2) + " " + route.group(3).strip());
        }
        KeyPair keys = KeysCommand.generate();
        // it isn't started, so it needs no database and no Kafka
        ApplicationConfig config = ApplicationConfig.from(new Environment(Map.of(
                "PORT", "0",
                "DB_URL", "postgresql://nobody@localhost/nothing",
                "KAFKA_BROKERS", "localhost:9092",
                "RSA_PRIVATE_KEY", Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded()),
                "RSA_PUBLIC_KEY", Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()))));
        Application application = new Application(config, Clock.systemUTC());
        Set<String> mounted = new java.util.TreeSet<>();
        for (Router.Route item : application.router().routes()) {
            mounted.add(item.method() + " " + item.path() + " " + item.access().describe());
        }
        assertEquals(String.join("\n", mounted), String.join("\n", written));
    }
}
