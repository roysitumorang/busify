import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Puts a running server under load and prints requests per second, latencies and memory. See docs/LOAD_TEST.md.
 *
 * <pre>java loadtest/LoadTest.java http://localhost:8080 owner password scenario clients seconds [server's pid]</pre>
 *
 * Each client sends its next request when it has the answer to the last one, like a counter does. Scenarios:
 * search, seats, sell (hold a seat and pay it), mixed (70% search, 20% seats, 10% sell).
 */
public final class LoadTest {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final Pattern ID = Pattern.compile("\"id\":\"([0-9a-f-]{36})\"");
    private static final Pattern TOKEN = Pattern.compile("\"id_token\":\"([^\"]+)\"");
    private static final Pattern MESSAGE = Pattern.compile("\"message\":\"([^\"]*)\"");
    private static final int WARM_UP_SECONDS = 10;

    private static String server;
    private static String token;
    private static List<String> cities;
    private static List<String> trips;
    private static volatile boolean isMeasuring;
    /** Latencies in microseconds, one list per operation and client, so that clients never wait for each other. */
    private static final Map<String, List<Long>> LATENCIES = new ConcurrentHashMap<>();
    private static final Map<String, Integer> ANSWERS = new ConcurrentHashMap<>();

    private record Answer(int status, String body) {
    }

    public static void main(String[] arguments) throws Exception {
        server = arguments[0];
        String password = Base64.getEncoder().encodeToString(arguments[2].getBytes(StandardCharsets.UTF_8));
        token = find(TOKEN, send("POST", "/v1/users/sign_in",
                "{\"username\":\"" + arguments[1] + "\",\"password\":\"" + password + "\"}").body()).getFirst();
        String scenario = arguments[3];
        int clients = Integer.parseInt(arguments[4]);
        int seconds = Integer.parseInt(arguments[5]);
        cities = find(ID, send("GET", "/v1/cities?limit=100", null).body());
        trips = new ArrayList<>();
        // departures from tomorrow on: today's may leave during the test
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Jakarta"));
        for (int day = 1; day <= 28; day++) {
            for (int page = 1; page <= 3; page++) {
                trips.addAll(find(ID, send("GET", "/v1/trips?limit=100&page=" + page + "&date=" + today.plusDays(day), null).body()));
            }
        }
        System.out.printf("%s: %d clients, %d s after %d s of warming up, %d trips%n",
                scenario, clients, seconds, WARM_UP_SECONDS, trips.size());

        long end = System.nanoTime() + Duration.ofSeconds(WARM_UP_SECONDS + seconds).toNanos();
        List<Thread> threads = new ArrayList<>();
        for (int client = 0; client < clients; client++) {
            int number = client;
            threads.add(Thread.startVirtualThread(() -> {
                while (System.nanoTime() < end) {
                    run(scenario, number);
                }
            }));
        }
        Thread.sleep(Duration.ofSeconds(WARM_UP_SECONDS));
        isMeasuring = true;
        for (Thread thread : threads) {
            thread.join();
        }
        report(seconds);
        if (arguments.length > 6) {
            for (String line : Files.readAllLines(Path.of("/proc", arguments[6], "status"))) {
                if (line.startsWith("VmRSS") || line.startsWith("VmHWM")) {
                    System.out.println("  server " + line.replaceAll("\\s+", " "));
                }
            }
        }
    }

    private static void run(String scenario, int client) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int dice = scenario.equals("mixed") ? random.nextInt(100) : -1;
        if (scenario.equals("search") || dice >= 30) {
            int from = random.nextInt(cities.size());
            int to = (from + 1 + random.nextInt(4)) % cities.size();
            LocalDate date = LocalDate.now(ZoneId.of("Asia/Jakarta")).plusDays(1 + random.nextInt(28));
            measure("search", client, "GET", "/v1/trips/search?from_city_id=" + cities.get(from)
                    + "&to_city_id=" + cities.get(to) + "&date=" + date, null);
        } else if (scenario.equals("seats") || dice >= 10) {
            measure("seats", client, "GET", "/v1/trips/" + anyOf(trips) + "/seats?from_stop=1&to_stop=5", null);
        } else {
            sell(client, random);
        }
    }

    private static void sell(int client, ThreadLocalRandom random) {
        int from = 1 + random.nextInt(4);
        int to = from + 1 + random.nextInt(5 - from);
        String seat = (1 + random.nextInt(10)) + String.valueOf((char) ('A' + random.nextInt(4)));
        Answer booking = measure("book", client, "POST", "/v1/bookings", """
                {"trip_id":"%s","from_stop":%d,"to_stop":%d,"contact_name":"Load","contact_phone":"0812",
                 "passengers":[{"seat_number":"%s","name":"Load"}]}""".formatted(anyOf(trips), from, to, seat));
        if (booking.status() == 201) {
            measure("pay", client, "POST", "/v1/bookings/" + find(ID, booking.body()).getFirst() + "/pay",
                    "{\"method\":\"cash\",\"amount\":" + (to - from) * 50_000 + "}");
        }
    }

    private static Answer measure(String operation, int client, String method, String path, String body) {
        long start = System.nanoTime();
        Answer answer = send(method, path, body);
        if (isMeasuring) {
            LATENCIES.computeIfAbsent(operation + " " + client, key -> new ArrayList<>())
                    .add((System.nanoTime() - start) / 1_000);
            String message = answer.status() < 400 ? "" : " " + String.join("", find(MESSAGE, answer.body()));
            ANSWERS.merge(operation + " " + answer.status() + message, 1, Integer::sum);
        }
        return answer;
    }

    private static Answer send(String method, String path, String body) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(server + path))
                .timeout(Duration.ofSeconds(60))
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try {
            HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new Answer(response.statusCode(), response.body());
        } catch (Exception exception) {
            return new Answer(599, "{\"message\":\"" + exception.getClass().getSimpleName() + "\"}");
        }
    }

    private static void report(int seconds) {
        Map<String, List<Long>> operations = new TreeMap<>();
        LATENCIES.forEach((key, values) ->
                operations.computeIfAbsent(key.split(" ")[0], name -> new ArrayList<>()).addAll(values));
        System.out.printf("  %-8s %9s %9s %9s %9s %9s%n", "", "req/s", "p50 ms", "p95 ms", "p99 ms", "max ms");
        operations.forEach((name, values) -> {
            long[] sorted = values.stream().mapToLong(Long::longValue).sorted().toArray();
            System.out.printf("  %-8s %9.0f %9.1f %9.1f %9.1f %9.1f%n", name, (double) sorted.length / seconds,
                    at(sorted, 0.50), at(sorted, 0.95), at(sorted, 0.99), at(sorted, 1));
        });
        new TreeMap<>(ANSWERS).forEach((answer, count) -> System.out.println("  " + count + " × " + answer));
    }

    private static double at(long[] sorted, double part) {
        return sorted[Math.min(sorted.length - 1, (int) (sorted.length * part))] / 1_000.0;
    }

    private static List<String> find(Pattern pattern, String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    private static String anyOf(List<String> values) {
        return values.get(ThreadLocalRandom.current().nextInt(values.size()));
    }
}
