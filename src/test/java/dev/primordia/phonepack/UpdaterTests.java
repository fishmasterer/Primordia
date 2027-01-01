package dev.primordia.phonepack;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Runs the phone pack's updater against a pretend builds repository: ./gradlew phonePackTests */
public final class UpdaterTests {
    private static final Map<String, byte[]> SITE = new ConcurrentHashMap<>();
    /** A file that breaks off halfway through. */
    private static volatile String cut = "";
    private static volatile int jarsSent;

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", call -> {
            String path = call.getRequestURI().getPath().substring(1);
            byte[] body = SITE.get(path);
            if (body == null) {
                call.sendResponseHeaders(404, -1);
            } else {
                if (path.endsWith(".jar")) jarsSent++;
                call.sendResponseHeaders(200, body.length);
                call.getResponseBody().write(body, 0, path.equals(cut) ? body.length / 2 : body.length);
            }
            call.close();
        });
        server.start();
        Path folder = Files.createTempDirectory("phone-pack").resolve("updates");
        String site = "http://127.0.0.1:" + server.getAddress().getPort();
        try {
            SITE.put("phone/mods.txt", new byte[0]);
            byte[] one = jar(1), two = jar(2), extra = jar(3);
            SITE.put("releases/v1.0/primordia-1.0.jar", one);
            SITE.put("latest.txt", "primordia-1.0.jar\nWhat is new".getBytes());
            expect("a first start gets the mod", run(site, folder), "primordia-1.0.jar");
            expect("a second start gets nothing again", run(site, folder), "primordia-1.0.jar");
            check("only one download", jarsSent == 1);
            expect("no internet keeps the version", run("http://127.0.0.1:1", folder), "primordia-1.0.jar");

            SITE.put("releases/v1.1/primordia-1.1.jar", two);
            SITE.put("latest.txt", "primordia-1.1.jar".getBytes());
            cut = "releases/v1.1/primordia-1.1.jar";
            expect("a download cut short keeps the old version", run(site, folder), "primordia-1.0.jar");
            cut = "";
            byte[] bad = two.clone();
            bad[bad.length / 2] ^= 1;
            SITE.put("releases/v1.1/primordia-1.1.jar", bad);
            expect("a damaged file without a checksum keeps the old version", run(site, folder), "primordia-1.0.jar");
            SITE.put("releases/v1.1/primordia-1.1.jar", extra);
            SITE.put("phone/mods.txt", line(two, "builds/primordia-1.1.jar"));
            expect("a whole file with another checksum keeps the old version", run(site, folder), "primordia-1.0.jar");
            SITE.put("releases/v1.1/primordia-1.1.jar", two);
            expect("the new version", run(site, folder), "primordia-1.1.jar");
            check("the old version is deleted", names(folder).equals(List.of("have.txt", "primordia-1.1.jar")));

            SITE.put("phone/helper-2.jar", extra);
            SITE.put("phone/mods.txt", (new String(line(one, "builds/primordia-1.0.jar")) + new String(line(extra, "phone/helper-2.jar"))
                    + "0".repeat(64) + "  ../outside.jar\n" + "0".repeat(64) + "  phone/../../outside.jar\n").getBytes());
            expect("another mod comes along, an older Primordia in the list and odd paths don't", run(site, folder), "primordia-1.1.jar", "helper-2.jar");
            expect("a computer leaves the phones' mods out", run(site, folder.resolveSibling("computer"), false), "primordia-1.1.jar");
            SITE.put("builds/primordia-1.2.jar", jar(4));
            SITE.put("latest.txt", "primordia-1.2.jar".getBytes());
            expect("the small jar in the repository is never taken for the version", run(site, folder), "primordia-1.1.jar", "helper-2.jar");
            SITE.put("latest.txt", "../../evil.jar".getBytes());
            expect("an odd name in latest.txt changes nothing", run(site, folder), "primordia-1.1.jar", "helper-2.jar");
            SITE.put("latest.txt", "primordia-1.1.jar".getBytes());

            Files.write(folder.resolve("primordia-1.1.jar"), new byte[] {1, 2, 3});
            expect("a damaged file on the phone is not used", run("http://127.0.0.1:1", folder));
            expect("and is fetched again", run(site, folder), "primordia-1.1.jar", "helper-2.jar");
            check("whole again", Arrays.equals(Files.readAllBytes(folder.resolve("primordia-1.1.jar")), two));
            expect("a first start without internet has nothing", run("http://127.0.0.1:1", folder.resolveSibling("fresh")));
        } finally {
            server.stop(0);
        }
        System.out.println("All phone pack tests passed.");
    }

    private static List<String> run(String site, Path folder) {
        return run(site, folder, true);
    }

    private static List<String> run(String site, Path folder, boolean extras) {
        return new Updater(site, site + "/releases", extras, folder, 2_000, line -> System.out.println("  " + line)).update().stream().map(p -> p.getFileName().toString()).toList();
    }

    private static List<String> names(Path folder) throws Exception {
        try (var files = Files.list(folder)) { return files.map(p -> p.getFileName().toString()).sorted().toList(); }
    }

    private static byte[] line(byte[] file, String path) throws Exception {
        Path temp = Files.createTempFile("sum", ".jar");
        Files.write(temp, file);
        return (Updater.sha256(temp) + "  " + path + "\n").getBytes();
    }

    private static byte[] jar(int seed) throws Exception {
        byte[] noise = new byte[200_000];
        new Random(seed).nextBytes(noise);
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("noise"));
            zip.write(noise);
        }
        return out.toByteArray();
    }

    private static void expect(String what, List<String> got, String... wanted) { check(what + ": " + got, got.equals(List.of(wanted))); }

    private static void check(String what, boolean ok) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok " + what);
    }
}
