package com.cardrewards.portal;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/** Whole pages, rendered by JSP. The changing parts of a page come from {@link AjaxController}. */
@Controller
class PageController {

    private final CardApi api;

    PageController(CardApi api) {
        this.api = api;
    }

    @ModelAttribute
    void user(@AuthenticationPrincipal OidcUser user, Model model) {
        model.addAttribute("userName", user.getFullName());
        // Only decides which buttons to show. card-api decides what is allowed.
        model.addAttribute("staff", user.getClaimAsStringList("roles").contains("CARD_OPS"));
    }

    @GetMapping("/")
    String cards(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("cards", api.cards(page));
        return "cards";
    }

    @GetMapping("/cards/{id}")
    String card(@PathVariable long id, Model model) {
        model.addAttribute("card", api.card(id));
        return "card";
    }
}
