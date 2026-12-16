package eu.qleap.poc.bank;

import static eu.qleap.poc.Browser.field;
import static eu.qleap.poc.Browser.testId;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.openqa.selenium.By;

import eu.qleap.poc.Browser;
import eu.qleap.poc.BrowserRule;
import eu.qleap.poc.PocConfig;

/**
 * Bank demo - a new user signs up, signs in, creates a bank account during onboarding,
 * and finds it in the "Bank Accounts" page.
 *
 * Self-contained: each run creates its own user (unique name), so runs never depend on
 * existing data or on each other.
 */
public class BankAccountCreationE2ETest {

    // Sign up / sign in
    private static final By FIRST_NAME = By.id("firstName");
    private static final By LAST_NAME = By.id("lastName");
    private static final By SIGNUP_USERNAME = By.id("username");
    private static final By SIGNUP_PASSWORD = By.id("password");
    private static final By CONFIRM_PASSWORD = By.id("confirmPassword");
    private static final By SIGNUP_SUBMIT = testId("signup-submit");
    private static final By SIGNIN_USERNAME = By.id("username");
    private static final By SIGNIN_PASSWORD = By.id("password");
    private static final By SIGNIN_SUBMIT = testId("signin-submit");

    // Onboarding dialog
    private static final By ONBOARDING_DIALOG = testId("user-onboarding-dialog");
    private static final By ONBOARDING_TITLE = testId("user-onboarding-dialog-title");
    private static final By ONBOARDING_NEXT = testId("user-onboarding-next");
    private static final By BANK_NAME = By.id("bankaccount-bankName-input");
    private static final By ROUTING_NUMBER = By.id("bankaccount-routingNumber-input");
    private static final By ACCOUNT_NUMBER = By.id("bankaccount-accountNumber-input");
    private static final By BANK_SUBMIT = testId("bankaccount-submit");

    // Main layout
    private static final By SIDENAV_USERNAME = testId("sidenav-username");
    private static final By SIDENAV_BANK_ACCOUNTS = testId("sidenav-bankaccounts");
    private static final By BANK_ACCOUNT_LIST = testId("bankaccount-list");

    @Rule
    public final BrowserRule browserRule = new BrowserRule();

    private Browser browser;
    private String username;
    private String bankName;

    @Before
    public void setUp() {
        String runId = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MMddHHmmss"))
                + ThreadLocalRandom.current().nextInt(100, 1000);
        username = "poc" + runId;
        bankName = "POC Bank " + runId;
        System.out.println("RUN user=" + username + " bank=" + bankName);
        browser = browserRule.browser();
    }

    @Test
    public void newUserCreatesBankAccount() {
        String base = PocConfig.bankUrl();
        String password = PocConfig.bankPassword();

        // 1. Sign up
        browser.get(base + "/signup");
        browser.fill(
                field(FIRST_NAME, "Poc"),
                field(LAST_NAME, "Selenium"),
                field(SIGNUP_USERNAME, username),
                field(SIGNUP_PASSWORD, password),
                field(CONFIRM_PASSWORD, password));
        browser.click(SIGNUP_SUBMIT);

        // 2. Sign in (the app redirects to /signin once the user is created)
        browser.urlContains("/signin");
        browser.fill(
                field(SIGNIN_USERNAME, username),
                field(SIGNIN_PASSWORD, password));
        browser.click(SIGNIN_SUBMIT);

        // 3. Onboarding: welcome step -> bank account step -> finished step
        browser.visible(ONBOARDING_DIALOG);
        browser.click(ONBOARDING_NEXT);
        browser.textContains(ONBOARDING_TITLE, "Create Bank Account");
        browser.fill(
                field(BANK_NAME, bankName),
                field(ROUTING_NUMBER, "123456789"),
                field(ACCOUNT_NUMBER, "987654321"));
        browser.click(BANK_SUBMIT);
        browser.textContains(ONBOARDING_TITLE, "Finished");
        browser.click(ONBOARDING_NEXT);
        browser.invisible(ONBOARDING_DIALOG);

        // 4. Logged in as the new user
        assertEquals("Logged-in user", "@" + username, browser.textContains(SIDENAV_USERNAME, username));

        // 5. The bank account is listed
        browser.click(SIDENAV_BANK_ACCOUNTS);
        browser.urlContains("/bankaccounts");
        String accounts = browser.textContains(BANK_ACCOUNT_LIST, bankName);
        assertTrue("Bank account '" + bankName + "' not listed. Listed: " + accounts, accounts.contains(bankName));
    }
}
