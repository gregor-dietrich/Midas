package de.vptr.midas.gui;

import java.util.regex.Pattern;

import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.core.MultiMap;

/**
 * Gives the servlet container's session cookie {@code HttpOnly}, {@code SameSite=Lax} and, over HTTPS, {@code Secure}.
 *
 * <p>
 * No setting does all of this. {@code quarkus.http.same-site-cookie} reaches only cookies added through the Vert.x
 * response, while the servlet container writes its session cookie as a raw {@code Set-Cookie} header. The container's
 * own session cookie configuration leaves {@code HttpOnly} and {@code Secure} off by default, cannot decide
 * {@code Secure} per request, and accepts a {@code SameSite} attribute without ever sending it. This filter therefore
 * sets all three on the header, just before the response head is sent.
 *
 * <p>
 * A request counts as HTTPS when the connection itself is TLS, or when the first element of its
 * {@code X-Forwarded-Proto} header is {@code https}, or {@code wss}, which a proxy may send for a WebSocket upgrade.
 * Only the first element counts because it names the protocol the client used: a client on plain HTTP behind a proxy
 * that appends to the header must not get a cookie its browser would refuse. The header is trusted from any sender,
 * since a client that forges it changes only its own cookie.
 */
@ApplicationScoped
public class SessionCookieHardening {

    private static final String SET_COOKIE = "Set-Cookie";
    private static final String SESSION_COOKIE_PREFIX = "JSESSIONID=";
    private static final Pattern HTTPS_FIRST = Pattern.compile("(?i)\\s*(https|wss)\\s*(,.*)?");

    /**
     * Registers the filter. Its priority only has to put it ahead of the servlet container's route: the headers-end
     * handler runs when the response head is written, after the container has set its headers.
     */
    void register(@Observes final Filters filters) {
        filters.register(rc -> {
            rc.addHeadersEndHandler(ignored -> hardenSetCookies(rc.response().headers(),
                    overTls(rc.request().isSSL(), rc.request().getHeader("X-Forwarded-Proto"))));
            rc.next();
        }, 100);
    }

    /** Tells whether the client reached the application over HTTPS, directly or through a proxy. */
    static boolean overTls(final boolean ssl, @Nullable final String forwardedProto) {
        return ssl || (forwardedProto != null && HTTPS_FIRST.matcher(forwardedProto).matches());
    }

    /** Hardens the session cookie among a response's cookies, keeping the others and the order of all. */
    static void hardenSetCookies(final MultiMap headers, final boolean secure) {
        final var values = headers.getAll(SET_COOKIE);
        final var hardened = values.stream().map(value -> harden(value, secure)).toList();
        if (!hardened.equals(values)) {
            headers.set(SET_COOKIE, hardened);
        }
    }

    /** Appends the attributes to a session cookie's {@code Set-Cookie} value; returns any other cookie as it is. */
    static String harden(final String setCookie, final boolean secure) {
        return setCookie.startsWith(SESSION_COOKIE_PREFIX)
                ? setCookie + "; HttpOnly; SameSite=Lax" + (secure ? "; Secure" : "") : setCookie;
    }
}
