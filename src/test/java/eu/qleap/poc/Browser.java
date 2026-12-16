package eu.qleap.poc;

import java.time.Duration;
import java.util.Objects;

import org.openqa.selenium.By;
import org.openqa.selenium.ElementClickInterceptedException;
import org.openqa.selenium.ElementNotInteractableException;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.Keys;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.FluentWait;
import org.openqa.selenium.support.ui.Wait;

/**
 * Driver factory and synchronised actions.
 *
 * Every action waits for the target state before acting, and retries on the transient errors
 * of a single-page application (element re-rendered, overlay still animating, input not yet
 * interactive). No Thread.sleep anywhere: each wait ends as soon as its condition is met.
 */
public final class Browser {

    private static final Duration TIMEOUT = Duration.ofSeconds(Long.parseLong(PocConfig.getOrDefault("wait.timeout.seconds", "20")));
    private static final Duration POLLING = Duration.ofMillis(200);
    /** "Select all" is Cmd+A on macOS and Ctrl+A elsewhere (the browser runs on this machine). */
    private static final Keys SELECT_ALL_MODIFIER =
            System.getProperty("os.name", "").toLowerCase().contains("mac") ? Keys.COMMAND : Keys.CONTROL;

    private final WebDriver driver;
    private final Wait<WebDriver> wait;

    private Browser(WebDriver driver) {
        this.driver = driver;
        this.wait = new FluentWait<>(driver)
                .withTimeout(TIMEOUT)
                .pollingEvery(POLLING)
                .ignoring(NoSuchElementException.class)
                .ignoring(StaleElementReferenceException.class)
                .ignoring(ElementClickInterceptedException.class)
                .ignoring(ElementNotInteractableException.class);
    }

    public static Browser open() {
        ChromeOptions options = new ChromeOptions();
        if (Boolean.parseBoolean(PocConfig.getOrDefault("browser.headless", "true"))) {
            options.addArguments("--headless=new");
        }
        // Fixed size: the side navigation of the bank app collapses on narrow windows.
        options.addArguments("--window-size=1400,1000");
        // Needed when Chrome runs inside a container (Jenkins agent), harmless elsewhere.
        options.addArguments("--no-sandbox", "--disable-dev-shm-usage");
        return new Browser(new ChromeDriver(options));
    }

    public WebDriver driver() {
        return driver;
    }

    public void quit() {
        driver.quit();
    }

    /** Opens a URL and waits until the document is fully loaded. */
    public void get(String url) {
        driver.get(url);
        wait.until(d -> "complete".equals(((JavascriptExecutor) d).executeScript("return document.readyState")));
    }

    public static By testId(String id) {
        return By.cssSelector("[data-test='" + id + "']");
    }

    /** Waits until the element is visible and returns it. */
    public WebElement visible(By locator) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(locator));
    }

    /** Waits until the element is clickable, then clicks; retried if an overlay or a re-render gets in the way. */
    public void click(By locator) {
        wait.until(d -> {
            WebElement e = d.findElement(locator);
            if (!e.isDisplayed() || !e.isEnabled()) {
                return false;
            }
            e.click();
            return true;
        });
    }

    /**
     * Types a value into a (React controlled) input and checks the value actually landed.
     * If the input is re-rendered while typing, the value is cleared and typed again.
     */
    public void type(By locator, String value) {
        wait.until(d -> {
            WebElement e = d.findElement(locator);
            if (!e.isDisplayed() || !e.isEnabled()) {
                return false;
            }
            replaceValue(e, value);
            return hasValue(e, value);
        });
    }

    /** One input of a form and the value it must hold, for {@link #fill(Field...)}. */
    public record Field(By locator, String value) {
    }

    public static Field field(By locator, String value) {
        return new Field(locator, value);
    }

    /**
     * Fills a whole form and returns only once every input holds its value.
     *
     * A form can be reset by its page after typing has started (seen on slow GitHub Windows
     * runners: the first inputs of the sign-up form were empty when the button was clicked).
     * Each pass retypes the inputs that lost their value; the form is considered filled after a
     * pass that finds every value in place, i.e. values that stayed put for one polling interval.
     */
    public void fill(Field... fields) {
        wait.until(d -> {
            boolean stable = true;
            for (Field f : fields) {
                WebElement e = d.findElement(f.locator());
                if (!e.isDisplayed() || !e.isEnabled()) {
                    return false;
                }
                if (!hasValue(e, f.value())) {
                    replaceValue(e, f.value());
                    stable = false;
                }
            }
            return stable;
        });
    }

    private static void replaceValue(WebElement e, String value) {
        e.sendKeys(Keys.chord(SELECT_ALL_MODIFIER, "a"), Keys.DELETE);
        e.sendKeys(value);
    }

    private static boolean hasValue(WebElement e, String value) {
        return Objects.equals(value, e.getDomProperty("value"));
    }

    /** Waits until the element text contains the expected value; returns the text. */
    public String textContains(By locator, String expected) {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(locator, expected));
        return driver.findElement(locator).getText();
    }

    public void urlContains(String fragment) {
        wait.until(ExpectedConditions.urlContains(fragment));
    }

    public void invisible(By locator) {
        wait.until(ExpectedConditions.invisibilityOfElementLocated(locator));
    }
}
