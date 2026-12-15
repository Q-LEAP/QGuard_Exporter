package eu.qleap.poc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.rules.TestWatcher;
import org.junit.runner.Description;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;

/**
 * Opens one browser per test and closes it afterwards. When the test fails, it first records
 * what the browser was showing, so a failure on a remote machine (Jenkins, GitHub Actions) can be
 * understood without replaying it:
 * <ul>
 *   <li>current URL and page title, printed in the console;</li>
 *   <li>a screenshot and the page HTML, in target/reports/failures/ (published with the reports).</li>
 * </ul>
 * Usage: {@code @Rule public final BrowserRule browserRule = new BrowserRule();}, then
 * {@code browserRule.browser()} in the test or its {@code @Before} method.
 */
public class BrowserRule extends TestWatcher {

    private static final Path FAILURES_DIR = Paths.get("target", "reports", "failures");

    private Browser browser;

    public Browser browser() {
        return browser;
    }

    @Override
    protected void starting(Description description) {
        browser = Browser.open();
    }

    @Override
    protected void failed(Throwable e, Description description) {
        if (browser == null) {
            return;
        }
        String name = description.getTestClass().getSimpleName() + "." + description.getMethodName();
        WebDriver driver = browser.driver();
        try {
            System.out.println("FAILURE " + name + " url=" + driver.getCurrentUrl() + " title=" + driver.getTitle());
            Files.createDirectories(FAILURES_DIR);
            byte[] png = ((TakesScreenshot) driver).getScreenshotAs(OutputType.BYTES);
            Files.write(FAILURES_DIR.resolve(name + ".png"), png);
            Files.write(FAILURES_DIR.resolve(name + ".html"), driver.getPageSource().getBytes(StandardCharsets.UTF_8));
            System.out.println("FAILURE capture: " + FAILURES_DIR.resolve(name + ".png").toAbsolutePath());
        } catch (IOException | RuntimeException captureError) {
            // The capture must never hide the real failure.
            System.out.println("FAILURE capture not possible: " + captureError);
        }
    }

    @Override
    protected void finished(Description description) {
        if (browser != null) {
            browser.quit();
            browser = null;
        }
    }
}
