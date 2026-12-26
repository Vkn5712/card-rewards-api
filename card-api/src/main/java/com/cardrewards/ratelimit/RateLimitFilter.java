package com.cardrewards.ratelimit;

import com.cardrewards.security.ProblemResponses;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Limits each caller, and gives a system calling on its own behalf a larger bucket than a person. */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter limiter;
    private final RateLimitProperties properties;
    private final ProblemResponses problems;

    public RateLimitFilter(RateLimiter limiter, RateLimitProperties properties, ProblemResponses problems) {
        this.limiter = limiter;
        this.properties = properties;
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            // With the client credentials grant there is no user, so the subject is the client itself.
            boolean system = token.getName().equals(token.getToken().getClaimAsString("client_id"));
            long wait = system
                    ? limiter.take("client:" + token.getName(), properties.client())
                    : limiter.take("user:" + token.getName(), properties.user());
            if (wait > 0) {
                response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(wait));
                problems.write(response, HttpStatus.TOO_MANY_REQUESTS, "Too many requests",
                        "Request limit reached. Try again in " + wait + " s");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
