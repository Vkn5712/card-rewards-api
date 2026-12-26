package com.cardrewards.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;

/** Each person gets a browser context of their own, so their cookies never mix. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class BrowserTest {

    private Playwright playwright;
    private Browser browser;

    @BeforeAll
    void openBrowser() {
        playwright = Playwright.create();
        BrowserType.LaunchOptions options = new BrowserType.LaunchOptions();
        String channel = Stack.env("BROWSER_CHANNEL", ""); // e.g. msedge, to use an installed browser
        if (!channel.isEmpty()) {
            options.setChannel(channel);
        }
        browser = playwright.chromium().launch(options);
    }

    @AfterAll
    void closeBrowser() {
        browser.close();
        playwright.close();
    }

    BrowserContext newBrowser() {
        return browser.newContext(new Browser.NewContextOptions().setViewportSize(1100, 900));
    }

    /** Logs in through the real login page of auth-server and lands on the list of cards. */
    Page loginAs(String user) {
        Page page = newBrowser().newPage();
        page.navigate(Stack.PORTAL);
        fillLogin(page, user);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("cards"))).isVisible();
        return page;
    }

    static void fillLogin(Page page, String user) {
        page.locator("input[name=username]").fill(user);
        page.locator("input[name=password]").fill("password");
        page.locator("button[type=submit]").click();
    }

    /** Issues a card through the staff page and returns its id. */
    static long issueCard(Page staff, String owner, String name, String limit) {
        staff.navigate(Stack.PORTAL);
        staff.getByLabel("Customer's user id").fill(owner);
        staff.getByLabel("Name on card").fill(name);
        staff.getByLabel("Card number").fill("3782 822463 10005");
        staff.getByLabel("Credit limit").fill(limit);
        staff.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Issue card")).click();
        staff.waitForURL("**/cards/*");
        return Long.parseLong(staff.url().substring(staff.url().lastIndexOf('/') + 1));
    }

    static Page openCard(Page page, long card) {
        page.navigate(Stack.PORTAL + "/cards/" + card);
        return page;
    }

    static void screenshot(Page page, String name) {
        page.screenshot(new Page.ScreenshotOptions().setFullPage(true).setPath(Path.of("target/screenshots", name + ".png")));
    }
}
