package com.cardrewards.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.Cookie;
import com.microsoft.playwright.options.RequestOptions;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class PortalTest extends BrowserTest {

    private Page staff;
    private Page asha;
    private Page rohan;

    @BeforeAll
    void everyoneLogsIn() {
        staff = loginAs("priya");
        asha = loginAs("asha");
        rohan = loginAs("rohan");
    }

    @Test
    void aCardFromIssueToPurchaseRedemptionBlockAndReversal() {
        long card = issueCard(staff, "asha", "Asha Verma", "150000");
        assertThat(staff.locator("#message")).hasText("Card issued.");

        String gateway = Stack.gatewayToken();
        assertThat(Stack.buy(gateway, card, "12000.00", "IndiGo Airlines", "TRAVEL").statusCode()).isEqualTo(201);
        Stack.buy(gateway, card, "2450.50", "Saravana Bhavan", "DINING");
        Stack.buy(gateway, card, "500000.00", "Tanishq", "SHOPPING"); // above the limit

        openCard(asha, card);
        assertThat(asha.locator("#available")).hasText("₹1,35,549.50");
        assertThat(asha.locator("#points")).hasText("408"); // 120 x 3 + 24 x 2
        assertThat(asha.locator("#spending .total")).hasText("₹14,450.50"); // the declined purchase is not spending
        assertThat(asha.locator("#transactions tr")).hasCount(3);
        assertThat(asha.locator("#transactions tr").first()).containsText("The amount is more than the card's available credit.");
        screenshot(asha, "card");

        asha.getByLabel("Points to redeem").fill("5000");
        button(asha, "Redeem").click();
        assertThat(asha.locator("#message")).hasText("Cannot redeem 5000 points; the balance is 408");
        asha.getByLabel("Points to redeem").fill("200");
        button(asha, "Redeem").click();
        assertThat(asha.locator("#message")).hasText("200 points redeemed.");
        assertThat(asha.locator("#points")).hasText("208");

        asha.onceDialog(Dialog::accept);
        button(asha, "Block card").click();
        assertThat(asha.locator("#message")).hasText("Card blocked.");
        assertThat(asha.getByText("To unblock this card, call customer care.")).isVisible();
        assertThat(Stack.buy(gateway, card, "10.00", "Cafe", "DINING").body()).contains("CARD_BLOCKED");

        openCard(staff, card);
        button(staff, "Unblock card").click();
        assertThat(staff.locator("#message")).hasText("Card unblocked.");
        Locator flight = staff.locator("#transactions tr").filter(new Locator.FilterOptions().setHasText("IndiGo"));
        flight.getByRole(AriaRole.BUTTON).click();
        assertThat(staff.locator("#message")).hasText("Purchase reversed.");
        assertThat(flight).containsText("Reversed");
        assertThat(flight.locator(".points")).isEmpty(); // taken back
        assertThat(staff.locator("#spending .total")).hasText("₹2,450.50");
        screenshot(staff, "staff");
    }

    @Test
    void someoneElsesCardCannotBeOpenedOrChanged() {
        long card = issueCard(staff, "asha", "Asha Verma", "50000");

        assertThat(openCard(rohan, card).getByRole(AriaRole.HEADING)).hasText("We could not find that card");
        for (String action : List.of("block", "unblock", "redemptions")) {
            APIResponse response = post(rohan, "/ajax/cards/" + card + "/" + action, "{\"points\": 100}");
            assertThat(response.status()).as(action).isEqualTo(404);
        }
        assertThat(openCard(asha, card).locator(".tag.bad")).hasCount(0); // not blocked
    }

    @Test
    void aCustomerCannotIssueACardByCallingTheStaffAddress() {
        rohan.navigate(Stack.PORTAL);
        assertThat(rohan.locator("#issue")).hasCount(0);

        APIResponse response = post(rohan, "/ajax/cards", """
                {"ownerId": "rohan", "holderName": "Rohan Iyer", "cardNumber": "378282246310005", "creditLimit": 9000000}""");
        assertThat(response.status()).isEqualTo(403);
    }

    @Test
    void changesFromAnotherSiteAreRefused() {
        long card = issueCard(staff, "asha", "Asha Verma", "50000");

        // Asha's cookie goes along, but another site cannot read her page to learn the CSRF token.
        APIResponse response = asha.request().post(Stack.PORTAL + "/ajax/cards/" + card + "/block");
        assertThat(response.status()).isEqualTo(403);
    }

    @Test
    void textFromOutsideIsShownAndNeverRun() {
        List<String> dialogs = new ArrayList<>();
        Page page = loginAs("asha");
        page.onDialog(dialog -> {
            dialogs.add(dialog.message());
            dialog.dismiss();
        });
        long card = issueCard(staff, "asha", "<img src=x onerror=alert(1)>", "50000");
        Stack.buy(Stack.gatewayToken(), card, "100.00", "<script>alert(2)</script>", "OTHER");

        openCard(page, card);
        assertThat(page.locator("p.holder")).containsText("<img src=x onerror=alert(1)>");
        assertThat(page.locator("#transactions")).containsText("<script>alert(2)</script>");
        assertThat(page.locator("main img, main script")).hasCount(0);
        assertThat(dialogs).isEmpty();
    }

    @Test
    void theBrowserNeverHoldsAToken() {
        long card = issueCard(staff, "asha", "Asha Verma", "50000");
        openCard(asha, card);

        assertThat(asha.content()).doesNotContain("eyJ"); // how every JWT starts
        assertThat(asha.evaluate("JSON.stringify([{...localStorage}, {...sessionStorage}, document.cookie])").toString())
                .doesNotContain("eyJ").doesNotContain("SESSION");
        List<Cookie> cookies = asha.context().cookies();
        assertThat(cookies).extracting(cookie -> cookie.name).contains("PORTAL_SESSION", "AUTH_SESSION");
        assertThat(cookies).allSatisfy(cookie -> {
            assertThat(cookie.httpOnly).isTrue();
            assertThat(cookie.value).doesNotContain("eyJ");
        });
    }

    @Test
    void loggingOutEndsTheSessionInBothPlaces() {
        Page page = loginAs("rohan");
        assertThat(button(page, "Log out")).hasCSS("color", "rgb(255, 255, 255)"); // it was once green on green
        List<Cookie> stolen = page.context().cookies().stream().filter(cookie -> cookie.name.equals("PORTAL_SESSION")).toList();
        button(page, "Log out").click();
        assertThat(page.locator("input[name=password]")).isVisible(); // not signed straight back in

        page.context().addCookies(stolen.stream().map(cookie -> cookie.setUrl(null)).toList());
        assertThat(page.request().get(Stack.PORTAL + "/ajax/cards/1/transactions").status()).isEqualTo(401);
    }

    @Test
    void transactionsCanBePagedAndFiltered() {
        long card = issueCard(staff, "asha", "Asha Verma", "50000");
        String gateway = Stack.gatewayToken();
        for (int i = 1; i <= 12; i++) { // five approved, then the velocity rule declines the rest
            Stack.buy(gateway, card, "10.00", "Metro ride " + i, "OTHER");
        }
        openCard(asha, card);
        assertThat(asha.locator("#transactions tr")).hasCount(10);
        assertThat(asha.locator("#page")).hasText("Page 1 of 2");
        button(asha, "Older").click();
        assertThat(asha.locator("#transactions tr")).hasCount(2);
        assertThat(button(asha, "Older")).isDisabled();

        asha.getByLabel("Show").selectOption("APPROVED");
        assertThat(asha.locator("#transactions tr")).hasCount(5);
        assertThat(asha.locator("#page")).hasText("Page 1 of 1");
    }

    @Test
    void pagesFitAPhone() {
        long card = issueCard(staff, "asha", "Asha Verma", "50000");
        Stack.buy(Stack.gatewayToken(), card, "12000.00", "IndiGo Airlines", "TRAVEL");
        Page phone = loginAs("asha");
        phone.setViewportSize(360, 740);
        for (String path : List.of("/", "/cards/" + card)) {
            phone.navigate(Stack.PORTAL + path);
            phone.waitForLoadState(com.microsoft.playwright.options.LoadState.NETWORKIDLE);
            assertThat(phone.evaluate("document.documentElement.scrollWidth <= innerWidth")).as(path).isEqualTo(true);
        }
        screenshot(phone, "phone");
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    /** A request the page's own buttons would not make, with the person's cookies and CSRF token. */
    private static APIResponse post(Page page, String path, String json) {
        page.navigate(Stack.PORTAL);
        return page.request().post(Stack.PORTAL + path, RequestOptions.create()
                .setHeader("X-CSRF-TOKEN", page.locator("meta[name=csrf-token]").getAttribute("content"))
                .setHeader("Content-Type", "application/json").setData(json));
    }
}
