package com.cardrewards.portal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.ModelAndView;

/** Failures of card-api and of the login, as a page for a person or as problem+json for portal.js. */
@ControllerAdvice
class ErrorAdvice {

    private static final Logger log = LoggerFactory.getLogger(ErrorAdvice.class);

    /** The refresh token has expired or was refused: start again with a clean session, which leads to the login page. */
    @ExceptionHandler({OAuth2AuthorizationException.class, HttpClientErrorException.Unauthorized.class})
    Object loginExpired(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return isAjax(request) ? ResponseEntity.status(HttpStatus.UNAUTHORIZED).build() : new ModelAndView("redirect:/");
    }

    /** The API said no and why, in words meant for people. Pass that on. */
    @ExceptionHandler(HttpClientErrorException.class)
    Object refused(HttpClientErrorException ex, HttpServletRequest request) {
        if (isAjax(request)) {
            return ResponseEntity.status(ex.getStatusCode()).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .body(ex.getResponseBodyAsByteArray());
        }
        boolean missing = ex.getStatusCode().value() == 404;
        return errorPage(HttpStatus.valueOf(ex.getStatusCode().value()),
                missing ? "We could not find that card" : "That did not work",
                missing ? "Check the address, or pick a card from your list." : "Please try again in a moment.");
    }

    @ExceptionHandler(RestClientException.class)
    Object unavailable(RestClientException ex, HttpServletRequest request) {
        log.error("card-api call failed", ex);
        String detail = "The card service is not responding. Please try again in a few minutes.";
        return isAjax(request)
                ? ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(java.util.Map.of("detail", detail))
                : errorPage(HttpStatus.BAD_GATEWAY, "Your cards are not available right now", detail);
    }

    private static ModelAndView errorPage(HttpStatus status, String heading, String detail) {
        ModelAndView page = new ModelAndView("problem", status);
        page.addObject("heading", heading);
        page.addObject("detail", detail);
        return page;
    }

    private static boolean isAjax(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/ajax/");
    }
}
