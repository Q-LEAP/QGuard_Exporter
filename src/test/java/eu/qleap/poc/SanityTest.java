package eu.qleap.poc;

import static org.junit.Assert.assertTrue;

import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.Capabilities;
import org.openqa.selenium.remote.RemoteWebDriver;

/**
 * Environment gate, run before the tests and after each dependency update.
 * It checks the environment only (browser, driver, application reachable), never the
 * application behaviour.
 */
public class SanityTest {

    private Browser browser;

    @Before
    public void setUp() {
        browser = Browser.open();
    }

    @After
    public void tearDown() {
        if (browser != null) {
            browser.quit();
        }
    }

    @Test
    public void browserDriverAndApplicationReachable() {
        Capabilities caps = ((RemoteWebDriver) browser.driver()).getCapabilities();
        Object chrome = caps.getCapability("chrome");
        String driverVersion = chrome instanceof Map ? String.valueOf(((Map<?, ?>) chrome).get("chromedriverVersion")) : "?";
        System.out.println("SANITY selenium=" + new org.openqa.selenium.BuildInfo().getReleaseLabel()
                + " java=" + System.getProperty("java.version"));
        System.out.println("SANITY browser=" + caps.getBrowserName() + " " + caps.getBrowserVersion() + " driver=" + driverVersion);

        browser.get(PocConfig.bankUrl() + "/signin");
        assertTrue("Sign-in form not displayed", browser.visible(By.id("username")).isDisplayed());
        System.out.println("SANITY app=" + browser.driver().getCurrentUrl() + " title=" + browser.driver().getTitle());
    }
}
