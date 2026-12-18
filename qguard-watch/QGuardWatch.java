import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Q-Guard version watch: reads the deployed Q-Guard version, exports a test case, prepares the
 * export for a Maven run, compares it with the previous export and writes the HTML report.
 *
 * Single-file program, run with the JDK only (no build, no dependency):
 *   java qguard-watch/QGuardWatch.java <command> ...
 *
 * Commands:
 *   version <frontUrl>                                   prints the version, e.g. v1.18.6
 *   export  <frontUrl> <testCaseId|UUID> <outZip> [type] type defaults to SELENIUM_JUNIT; exports the current
 *                                                        version (any id of the test case or its UUID works);
 *                                                        account from QGUARD_USERNAME / QGUARD_PASSWORD
 *   prepare <zip> <testSourceDir> <infoFile> [--headless]   also writes export.java (raw) next to infoFile;
 *                                                        injects BANKAPP_PASSWORD into masked values if set
 *   account <frontUrl> <loginTestCase> <setupTestCase> <infoFile>
 *                                                        runs the login test case in Q-Guard; if it fails,
 *                                                        runs the setup test case then the login again;
 *                                                        exit 0 = login passes, 4 = still failing
 *   diff    <previousFile> <newFile> <outFile>           exit 0 = identical, 3 = different
 *   report  <outDir> <reportHtml>
 *
 * No URL, account or test case id is stored in this file: they come from the arguments and the
 * environment (Jenkins global properties and credentials).
 */
public class QGuardWatch {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            usage();
        }
        switch (args[0]) {
            case "version" -> {
                need(args, 2);
                System.out.println(version(trimSlash(args[1])));
            }
            case "export" -> {
                need(args, 4);
                export(trimSlash(args[1]), args[2], Paths.get(args[3]), args.length > 4 ? args[4] : "SELENIUM_JUNIT");
            }
            case "prepare" -> {
                need(args, 4);
                boolean headless = args.length > 4 && "--headless".equals(args[4]);
                prepare(Paths.get(args[1]), Paths.get(args[2]), Paths.get(args[3]), headless);
            }
            case "account" -> {
                need(args, 5);
                System.exit(account(trimSlash(args[1]), args[2], args[3], Paths.get(args[4])));
            }
            case "diff" -> {
                need(args, 4);
                System.exit(diff(Paths.get(args[1]), Paths.get(args[2]), Paths.get(args[3])) ? 0 : 3);
            }
            case "report" -> {
                need(args, 3);
                report(Paths.get(args[1]), Paths.get(args[2]));
            }
            default -> usage();
        }
    }

    // ---------------------------------------------------------------- version

    /**
     * The front end compiles the version into a tiny JS chunk ("var o=\"v1.18.6\";export{o as a};").
     * Path: index.html -> main-*.js -> import that binds this.version -> chunk -> string.
     * Readable without login. Fails loudly if the build layout changes.
     */
    static String version(String front) throws IOException, InterruptedException {
        String index = getText(front + "/");
        String main = find(index, "src=\"(main-[A-Za-z0-9]+\\.js)\"", "main script in index.html");
        String mainJs = getText(front + "/" + main);
        String var = find(mainJs, "this\\.version=([\\w$]+)", "this.version in " + main);
        Matcher imports = Pattern.compile("import\\{([^}]*)\\}from\"\\./(chunk-[A-Za-z0-9]+\\.js)\"").matcher(mainJs);
        while (imports.find()) {
            Matcher alias = Pattern.compile("(?:^|,)\\s*(\\w+)\\s+as\\s+" + Pattern.quote(var) + "\\s*(?:,|$)").matcher(imports.group(1));
            if (alias.find()) {
                String chunk = getText(front + "/" + imports.group(2));
                return find(chunk, "\"(v?\\d+\\.\\d+\\.\\d+[^\"]*)\"", "version string in " + imports.group(2));
            }
        }
        throw new IllegalStateException("Version chunk not found (imported as " + var + " in " + main + ")");
    }

    // ---------------------------------------------------------------- export

    static void export(String front, String testCaseId, Path outZip, String type) throws IOException, InterruptedException {
        String token = login(front);

        // Each edit of a test case (or of a page object / action it uses) creates a new version with a new
        // id; the old id still exports the old content. Resolve the current version first.
        String currentId = currentVersion(front, token, testCaseId);
        System.out.println("RESOLVED " + testCaseId + " -> " + currentId
                + (currentId.equals(testCaseId) ? "" : " (newer version than the configured id)"));
        testCaseId = currentId;
        exportCurrent(front, token, testCaseId, outZip, type);
    }

    /** Q-Guard login with QGUARD_USERNAME / QGUARD_PASSWORD; returns the bearer token. */
    static String login(String front) throws IOException, InterruptedException {
        String user = env("QGUARD_USERNAME");
        String password = env("QGUARD_PASSWORD");
        String body = "{\"username\":" + json(user) + ",\"password\":" + json(password) + ",\"rememberMe\":false}";
        HttpResponse<String> login = HTTP.send(HttpRequest.newBuilder(URI.create(front + "/auth/token/authenticate"))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (login.statusCode() != 200) {
            throw new IllegalStateException("Login failed: HTTP " + login.statusCode());
        }
        return find(login.body(), "\"id_token\"\\s*:\\s*\"([^\"]+)\"", "id_token in the login response");
    }

    static void exportCurrent(String front, String token, String testCaseId, Path outZip, String type) throws IOException, InterruptedException {
        String query = "ids=" + enc(testCaseId) + "&exportType=" + enc(type);
        HttpResponse<byte[]> export = HTTP.send(HttpRequest.newBuilder(URI.create(front + "/api/test-cases/exporter?" + query))
                .timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer " + token)
                .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        if (export.statusCode() != 200) {
            String text = new String(export.body(), StandardCharsets.UTF_8);
            throw new IllegalStateException("Export failed: HTTP " + export.statusCode() + " " + text.substring(0, Math.min(500, text.length())));
        }
        Files.createDirectories(outZip.toAbsolutePath().getParent());
        Files.write(outZip, export.body());
        System.out.println("EXPORT test case " + testCaseId + " type=" + type + " bytes=" + export.body().length
                + " file=" + export.headers().firstValue("Content-Disposition").orElse("?"));
    }

    /**
     * Id of the current version of a test case, from any of its ids or from its UUID (stable across versions):
     * GET /api/v1/test-cases/{id}/details gives testCaseUUID, GET /api/v1/test-cases/byUUID/{uuid} gives the
     * current version (this is what the "not the latest version" banner of the front end uses).
     */
    static String currentVersion(String front, String token, String idOrUuid) throws IOException, InterruptedException {
        String uuid = idOrUuid;
        if (idOrUuid.matches("\\d+")) {
            String details = getJson(front + "/api/v1/test-cases/" + enc(idOrUuid) + "/details", token);
            uuid = find(details, "\"testCaseUUID\"\\s*:\\s*\"([^\"]+)\"", "testCaseUUID of test case " + idOrUuid);
        }
        String current = getJson(front + "/api/v1/test-cases/byUUID/" + enc(uuid), token);
        return find(current, "^\\s*\\{\\s*\"id\"\\s*:\\s*(\\d+)", "id of the current version (UUID " + uuid + ")");
    }

    static String getJson(String url, String token) throws IOException, InterruptedException {
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (r.statusCode() != 200) {
            throw new IllegalStateException("HTTP " + r.statusCode() + " on " + url.replaceAll("^https?://[^/]+", ""));
        }
        return r.body();
    }

    // ---------------------------------------------------------------- account

    /**
     * Makes sure the tested app's test account exists before the exported script runs (the app's database
     * is wiped at every full redeploy): runs the login test case in Q-Guard; if it fails, runs the setup
     * test case (which creates the account) and the login again. Same environment as the export: the
     * application's default environment. Returns 0 when the login passes, 4 otherwise.
     */
    static int account(String front, String loginTc, String setupTc, Path infoFile) throws IOException, InterruptedException {
        String token = login(front);
        String loginId = currentVersion(front, token, loginTc);
        String setupId = currentVersion(front, token, setupTc);
        String envId = defaultEnvironment(front, token, loginId);
        Properties info = new Properties();
        info.setProperty("login.testcase", loginId);
        info.setProperty("setup.testcase", setupId);
        String first = execute(front, token, loginId, envId);
        info.setProperty("login", first);
        int rc;
        if (first.startsWith("PASSED")) {
            info.setProperty("account", "OK");
            rc = 0;
        } else {
            info.setProperty("setup", execute(front, token, setupId, envId));
            String again = execute(front, token, loginId, envId);
            info.setProperty("login.after.setup", again);
            rc = again.startsWith("PASSED") ? 0 : 4;
            info.setProperty("account", rc == 0 ? "recréé" : "KO");
        }
        store(info, infoFile);
        System.out.println("ACCOUNT " + info.getProperty("account"));
        return rc;
    }

    /** Id of the application's default environment (the recording one, also the export's appUrl). */
    static String defaultEnvironment(String front, String token, String testCaseId) throws IOException, InterruptedException {
        String details = getJson(front + "/api/v1/test-cases/" + enc(testCaseId) + "/details", token);
        String appId = find(details, "\"applicationId\"\\s*:\\s*(\\d+)", "applicationId of test case " + testCaseId);
        String envs = getJson(front + "/api/test-run-environment/application/" + appId, token);
        String def = find(envs, "(\\{[^{}]*\"defaultEnvironment\"\\s*:\\s*true[^{}]*\\})", "default environment of application " + appId);
        return find(def, "\"id\"\\s*:\\s*(\\d+)", "id of the default environment");
    }

    /**
     * Runs one test case in Q-Guard (like the Execute button) and waits for its result: statuses PENDING and
     * RUNNING, then PASSED or FAILED. Returns e.g. "PASSED (execution 1732, 4.9 s)" or "FAILED (…): reason".
     */
    static String execute(String front, String token, String testCaseId, String envId) throws IOException, InterruptedException {
        String before = lastExecutionId(front, token, testCaseId);
        String body = "{\"testCaseIds\":[" + testCaseId + "],\"environmentId\":" + envId
                + ",\"browser\":{\"name\":\"chromium\",\"viewportWidth\":1400,\"viewportHeight\":1000,\"recordVideo\":false}}";
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(front + "/api/v1/test-cases/commands/playwright"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) {
            throw new IllegalStateException("Execution of test case " + testCaseId + " refused: HTTP " + r.statusCode());
        }
        System.out.println("EXECUTE test case " + testCaseId + " on environment " + envId);
        long deadline = System.currentTimeMillis() + Duration.ofMinutes(10).toMillis();
        String status = "PENDING";
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(5000);
            HttpResponse<String> last = lastExecution(front, token, testCaseId);
            if (last.statusCode() != 200) {
                continue;
            }
            String id = find0(last.body(), "^\\s*\\{\\s*\"id\"\\s*:\\s*(\\d+)", "");
            if (id.isEmpty() || id.equals(before)) {
                continue;   // the new execution is not registered yet
            }
            status = find0(last.body(), "\"status\"\\s*:\\s*\"([A-Z_]+)\"", "?");
            if ("PASSED".equals(status) || "FAILED".equals(status)) {
                String duration = find0(last.body(), "\"duration\"\\s*:\\s*(\\d+)", "");
                String reason = find0(last.body(), "\"failedReason\"\\s*:\\s*\"([^\"]*)\"", "");
                String result = status + " (execution " + id + (duration.isEmpty() ? "" : ", " + Long.parseLong(duration) / 100 / 10.0 + " s") + ")"
                        + (reason.isEmpty() ? "" : ": " + reason);
                System.out.println("RESULT test case " + testCaseId + " " + result);
                return result;
            }
        }
        System.out.println("RESULT test case " + testCaseId + " TIMEOUT, last status " + status);
        return "TIMEOUT (10 min, last status " + status + ")";
    }

    static String lastExecutionId(String front, String token, String testCaseId) throws IOException, InterruptedException {
        HttpResponse<String> last = lastExecution(front, token, testCaseId);
        return last.statusCode() == 200 ? find0(last.body(), "^\\s*\\{\\s*\"id\"\\s*:\\s*(\\d+)", "") : "";
    }

    static HttpResponse<String> lastExecution(String front, String token, String testCaseId) throws IOException, InterruptedException {
        return HTTP.send(HttpRequest.newBuilder(URI.create(front + "/api/testExecution/last/testcase/" + enc(testCaseId)))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- prepare

    /**
     * Puts the exported test class in the Maven test sources and records what was found.
     * The export is kept as is, except, when asked, the headless option: a run without a
     * desktop needs it. Every change is listed in the info file and in the report.
     */
    static void prepare(Path zip, Path testSourceDir, Path infoFile, boolean headless) throws IOException {
        List<String> classes = new ArrayList<>();
        Properties info = new Properties();
        List<String> patches = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                String name = Paths.get(e.getName()).getFileName().toString();
                if (e.isDirectory() || !name.endsWith(".java")) {
                    info.setProperty("ignored." + name, "not a .java file");
                    continue;
                }
                String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                // Raw copy, next to the info file: the next run compares exports before any change.
                Files.createDirectories(infoFile.toAbsolutePath().getParent());
                Files.writeString(infoFile.toAbsolutePath().getParent().resolve("export.java"), code);
                String className = name.substring(0, name.length() - 5);
                classes.add(className);
                info.setProperty("source.lines", String.valueOf(code.lines().count()));
                info.setProperty("source.package", find0(code, "(?m)^package\\s+([\\w.]+);", "(default package)"));
                info.setProperty("app.url", find0(code, "appUrl\\s*=\\s*\"([^\"]*)\"", ""));
                info.setProperty("count.verifications", String.valueOf(count(code, "assert(True|False|Equals|That)\\(")));
                info.setProperty("count.waits", String.valueOf(count(code, "new WebDriverWait\\(")));
                info.setProperty("count.obfuscated", String.valueOf(count(code, "obfuscated\\d+\\s*=\\s*\"\\*+\"")));
                info.setProperty("count.absoluteXpath", String.valueOf(count(code, "By\\.xpath\\(\"/html")));
                info.setProperty("count.regexLiteral", String.valueOf(count(code, "\\.matches\\(\"/")));
                if (headless && code.contains("new ChromeDriver()")) {
                    code = code.replace("new ChromeDriver()",
                            "new ChromeDriver(new org.openqa.selenium.chrome.ChromeOptions().addArguments(\"--headless=new\", \"--window-size=1400,1000\"))");
                    patches.add("new ChromeDriver() -> headless ChromeOptions (run without a desktop)");
                }
                // Q-Guard never exports an obfuscated (password) value in clear, by design. Inject the test
                // account's password from the environment (Jenkins credential), never stored in the repository.
                String password = System.getenv("BANKAPP_PASSWORD");
                Matcher masked = Pattern.compile("(obfuscated\\d*\\s*=\\s*)\"\\*+\"").matcher(code);
                if (password != null && !password.isEmpty() && masked.find()) {
                    int n = count(code, "obfuscated\\d*\\s*=\\s*\"\\*+\"");
                    code = masked.replaceAll(m -> Matcher.quoteReplacement(m.group(1) + json(password)));
                    patches.add("obfuscated value(s) \"********\" (" + n + ") -> test account password from the Jenkins credential (value not shown)");
                }
                Files.createDirectories(testSourceDir);
                Files.writeString(testSourceDir.resolve(name), code);
            }
        }
        if (classes.size() != 1) {
            throw new IllegalStateException("Expected one test class in the export, found " + classes.size() + ": " + classes);
        }
        info.setProperty("class", classes.get(0));
        info.setProperty("patches", patches.isEmpty() ? "none" : String.join(" | ", patches));
        store(info, infoFile);
        System.out.println("PREPARE class=" + classes.get(0) + " patches=" + info.getProperty("patches"));
    }

    // ---------------------------------------------------------------- diff

    /** Line diff (LCS). Writes a readable diff; returns true when the files are identical. */
    static boolean diff(Path previous, Path current, Path out) throws IOException {
        List<String> a = Files.readAllLines(previous, StandardCharsets.UTF_8);
        List<String> b = Files.readAllLines(current, StandardCharsets.UTF_8);
        int[][] l = new int[a.size() + 1][b.size() + 1];
        for (int i = a.size() - 1; i >= 0; i--) {
            for (int j = b.size() - 1; j >= 0; j--) {
                l[i][j] = a.get(i).equals(b.get(j)) ? l[i + 1][j + 1] + 1 : Math.max(l[i + 1][j], l[i][j + 1]);
            }
        }
        StringBuilder sb = new StringBuilder();
        int added = 0, removed = 0, i = 0, j = 0;
        while (i < a.size() || j < b.size()) {
            if (i < a.size() && j < b.size() && a.get(i).equals(b.get(j))) {
                i++;
                j++;
            } else if (j < b.size() && (i == a.size() || l[i][j + 1] >= l[i + 1][j])) {
                sb.append(String.format("+ %4d  %s%n", j + 1, b.get(j++)));
                added++;
            } else {
                sb.append(String.format("- %4d  %s%n", i + 1, a.get(i++)));
                removed++;
            }
        }
        String head = (added + removed == 0) ? "identical\n" : "lines added: " + added + ", removed: " + removed + "\n";
        Files.writeString(out, head + sb);
        System.out.println("DIFF " + head.trim());
        return added + removed == 0;
    }

    // ---------------------------------------------------------------- report

    /**
     * HTML report of the run: one section per environment, built from <outDir>/<env>/status.properties,
     * prepare.properties, export.diff and the JUnit XML files of the sanity check and of the run.
     */
    static void report(Path outDir, Path html) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>Q-Guard version watch</title><style>")
          .append("body{font-family:Segoe UI,Arial,sans-serif;font-size:14px;color:#222;max-width:1100px}")
          .append("h1{font-size:20px}h2{font-size:17px;border-bottom:1px solid #ccc;padding-bottom:4px;margin-top:28px}")
          .append("table{border-collapse:collapse;margin:8px 0}td,th{border:1px solid #ddd;padding:4px 8px;text-align:left;vertical-align:top}")
          .append("th{background:#f4f4f4}.ok{color:#1a7f37;font-weight:600}.ko{color:#c62828;font-weight:600}.skip{color:#777;font-weight:600}")
          .append("pre{background:#f7f7f7;border:1px solid #e5e5e5;padding:8px;white-space:pre-wrap;font-size:12px;max-height:420px;overflow:auto}")
          .append("</style></head><body>");
        sb.append("<h1>Q-Guard version watch</h1><p>").append(esc(ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z"))));
        String build = System.getenv("BUILD_URL");
        if (build != null) {
            sb.append(" · <a href=\"").append(esc(build)).append("\">build Jenkins</a>");
        }
        sb.append("</p>");

        List<Path> envDirs;
        try (Stream<Path> s = Files.list(outDir)) {
            envDirs = s.filter(p -> Files.isRegularFile(p.resolve("status.properties"))).sorted().collect(Collectors.toList());
        }
        // Summary table
        sb.append("<table><tr><th>Environnement</th><th>Version</th><th>Compte de test</th><th>Export</th><th>Sanity check</th><th>Run</th></tr>");
        for (Path d : envDirs) {
            Properties st = load(d.resolve("status.properties"));
            sb.append("<tr><td>").append(esc(st.getProperty("env", d.getFileName().toString()))).append("</td><td>")
              .append(esc(st.getProperty("version.previous", "?"))).append(" → <b>").append(esc(st.getProperty("version", "?"))).append("</b></td>")
              .append(cell(st.getProperty("account", "-")))
              .append(cell(st.getProperty("export", "-"))).append(cell(st.getProperty("sanity", "-"))).append(cell(st.getProperty("run", "-")))
              .append("</tr>");
        }
        sb.append("</table>");

        for (Path d : envDirs) {
            Properties st = load(d.resolve("status.properties"));
            sb.append("<h2>").append(esc(st.getProperty("env", d.getFileName().toString()))).append("</h2>");
            sb.append("<table>");
            row(sb, "Version", st.getProperty("version.previous", "?") + " → " + st.getProperty("version", "?"));
            row(sb, "Test case", st.getProperty("testcase", "?"));
            row(sb, "Remarque", st.getProperty("note", ""));
            Path acc = d.resolve("account.properties");
            if (Files.isRegularFile(acc)) {
                Properties a = load(acc);
                row(sb, "Compte de test", a.getProperty("account"));
                row(sb, "Connexion dans Q-Guard (test case " + a.getProperty("login.testcase") + ")", a.getProperty("login"));
                row(sb, "Setup du compte (test case " + a.getProperty("setup.testcase") + ")", a.getProperty("setup"));
                row(sb, "Connexion après le setup", a.getProperty("login.after.setup"));
            }
            Path prep = d.resolve("prepare.properties");
            if (Files.isRegularFile(prep)) {
                Properties p = load(prep);
                row(sb, "Classe exportée", p.getProperty("class") + " (" + p.getProperty("source.lines") + " lignes, " + p.getProperty("source.package") + ")");
                row(sb, "Application", p.getProperty("app.url"));
                row(sb, "Vérifications / attentes", p.getProperty("count.verifications") + " / " + p.getProperty("count.waits"));
                row(sb, "Valeurs masquées (********)", p.getProperty("count.obfuscated"));
                row(sb, "XPath absolus", p.getProperty("count.absoluteXpath"));
                row(sb, "Regex exportées en /…/ (QG-8050)", p.getProperty("count.regexLiteral"));
                row(sb, "Modifications de l'export", p.getProperty("patches"));
            }
            sb.append("</table>");
            String error = st.getProperty("error");
            if (error != null && !error.isBlank()) {
                sb.append("<p class=\"ko\">Erreur</p><pre>").append(esc(error)).append("</pre>");
            }
            Path diff = d.resolve("export.diff");
            if (Files.isRegularFile(diff)) {
                String text = Files.readString(diff);
                sb.append("<p><b>Export comparé au précédent</b> : ").append(esc(text.lines().findFirst().orElse(""))).append("</p>");
                if (!text.startsWith("identical")) {
                    sb.append("<pre>").append(esc(text.substring(text.indexOf('\n') + 1))).append("</pre>");
                }
            }
            junit(sb, "Sanity check", d.resolve("sanity-reports"));
            junit(sb, "Run du script exporté", d.resolve("run-reports"));
        }
        sb.append("</body></html>");
        Files.writeString(html, sb.toString());
        System.out.println("REPORT " + html.toAbsolutePath());
    }

    private static void junit(StringBuilder sb, String title, Path dir) throws Exception {
        if (!Files.isDirectory(dir)) {
            return;
        }
        List<Path> xml;
        try (Stream<Path> s = Files.list(dir)) {
            xml = s.filter(p -> p.getFileName().toString().endsWith(".xml")).sorted().collect(Collectors.toList());
        }
        sb.append("<p><b>").append(esc(title)).append("</b></p><table><tr><th>Test</th><th>Résultat</th><th>Durée</th></tr>");
        List<String> details = new ArrayList<>();
        for (Path p : xml) {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(Files.readAllBytes(p)));
            NodeList cases = doc.getElementsByTagName("testcase");
            for (int i = 0; i < cases.getLength(); i++) {
                Element tc = (Element) cases.item(i);
                String name = tc.getAttribute("classname") + "." + tc.getAttribute("name");
                Element problem = first(tc, "failure", "error");
                boolean skipped = first(tc, "skipped") != null;
                String result = problem != null ? "KO" : skipped ? "ignoré" : "OK";
                sb.append("<tr><td>").append(esc(name)).append("</td>").append(cell(result))
                  .append("<td>").append(esc(tc.getAttribute("time"))).append(" s</td></tr>");
                if (problem != null) {
                    StringBuilder d = new StringBuilder();
                    d.append(problem.getAttribute("type")).append(": ").append(problem.getAttribute("message")).append("\n\n");
                    d.append(limitLines(problem.getTextContent(), 60));
                    Element out = first(tc, "system-out");
                    if (out != null && !out.getTextContent().isBlank()) {
                        d.append("\n--- console (fin) ---\n").append(tail(out.getTextContent(), 30));
                    }
                    details.add("<p class=\"ko\">" + esc(name) + "</p><pre>" + esc(d.toString()) + "</pre>");
                }
            }
        }
        sb.append("</table>");
        details.forEach(sb::append);
    }

    // ---------------------------------------------------------------- helpers

    private static String cell(String v) {
        String css = switch (v) {
            case "OK", "recréé", "nouvelle version", "forcée", "identique" -> "ok";
            case "KO", "échec", "échec (tests)", "échec (sanity)" -> "ko";
            default -> "skip";
        };
        return "<td class=\"" + css + "\">" + esc(v) + "</td>";
    }

    private static void row(StringBuilder sb, String k, String v) {
        if (v != null && !v.isBlank()) {
            sb.append("<tr><th>").append(esc(k)).append("</th><td>").append(esc(v)).append("</td></tr>");
        }
    }

    private static Element first(Element parent, String... tags) {
        for (String t : tags) {
            NodeList n = parent.getElementsByTagName(t);
            if (n.getLength() > 0) {
                return (Element) n.item(0);
            }
        }
        return null;
    }

    private static String limitLines(String s, int max) {
        List<String> lines = s.strip().lines().collect(Collectors.toList());
        return lines.size() <= max ? String.join("\n", lines)
                : String.join("\n", lines.subList(0, max)) + "\n… (" + (lines.size() - max) + " lignes de plus)";
    }

    private static String tail(String s, int max) {
        List<String> lines = s.strip().lines().collect(Collectors.toList());
        return String.join("\n", lines.subList(Math.max(0, lines.size() - max), lines.size()));
    }

    private static String getText(String url) throws IOException, InterruptedException {
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) {
            throw new IllegalStateException("GET " + url + " -> HTTP " + r.statusCode());
        }
        return r.body();
    }

    private static String find(String text, String regex, String what) {
        Matcher m = Pattern.compile(regex).matcher(text);
        if (!m.find()) {
            throw new IllegalStateException("Not found: " + what);
        }
        return m.group(1);
    }

    private static String find0(String text, String regex, String def) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(1) : def;
    }

    private static int count(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    private static Properties load(Path p) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(p)) {
            props.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return props;
    }

    private static void store(Properties props, Path p) throws IOException {
        Files.createDirectories(p.toAbsolutePath().getParent());
        Map<String, String> sorted = new TreeMap<>();
        props.forEach((k, v) -> sorted.put(k.toString(), v.toString()));
        StringBuilder sb = new StringBuilder();
        sorted.forEach((k, v) -> sb.append(k).append('=').append(v.replace("\\", "\\\\").replace("\n", "\\n")).append('\n'));
        Files.writeString(p, sb.toString());
    }

    private static String env(String name) {
        String v = System.getenv(name);
        if (v == null || v.isBlank()) {
            throw new IllegalStateException("Environment variable " + name + " is not set");
        }
        return v;
    }

    private static String json(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String trimSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private static void need(String[] args, int n) {
        if (args.length < n) {
            usage();
        }
    }

    private static void usage() {
        System.err.println("Usage: java QGuardWatch.java version|export|account|prepare|diff|report ... (see the class comment)");
        System.exit(64);
    }
}
