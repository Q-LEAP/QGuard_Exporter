package eu.qleap.poc;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * Run configuration (URL, credentials, browser options).
 * Lookup order: JVM system property, then environment variable, then config/poc.properties.
 * The environment variable name is the key in upper case with dots replaced by underscores
 * (bank.password -> BANK_PASSWORD): this is how Jenkins credentials will be injected.
 */
public final class PocConfig {

    private static final String CONFIG_PROPERTY = "poc.config";
    private static final String DEFAULT_FILE = "config/poc.properties";
    private static final Properties FILE = load();

    private PocConfig() {
    }

    public static String get(String key) {
        String value = System.getProperty(key);
        if (isBlank(value)) {
            value = System.getenv(key.toUpperCase().replace('.', '_'));
        }
        if (isBlank(value)) {
            value = FILE.getProperty(key);
        }
        if (isBlank(value)) {
            throw new IllegalStateException("Missing configuration value '" + key + "' (system property, environment variable "
                    + key.toUpperCase().replace('.', '_') + " or " + source() + ")");
        }
        return value.trim();
    }

    /** Same lookup as {@link #get(String)}, with a default value instead of an error when the key is missing. */
    public static String getOrDefault(String key, String defaultValue) {
        try {
            return get(key);
        } catch (IllegalStateException e) {
            return defaultValue;
        }
    }

    public static String bankUrl() {
        return get("bank.url");
    }

    /**
     * Password of the user created by the run. Not stored in the repository: if no value is
     * configured (system property, BANK_PASSWORD, or config file), a random one is generated
     * once per run. It is never printed.
     */
    public static String bankPassword() {
        return getOrDefault("bank.password", GENERATED_PASSWORD);
    }

    private static final String GENERATED_PASSWORD = "Poc!" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16);

    private static Path source() {
        return Paths.get(System.getProperty(CONFIG_PROPERTY, DEFAULT_FILE)).toAbsolutePath();
    }

    private static Properties load() {
        Properties props = new Properties();
        Path file = source();
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + file, e);
            }
        }
        return props;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
