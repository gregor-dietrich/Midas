package de.vptr.midas.gui;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.vertx.core.MultiMap;

/** Pins which {@code Set-Cookie} headers {@link SessionCookieHardening} changes, and how. */
class SessionCookieHardeningTest {

    private static final String SET_COOKIE = "Set-Cookie";

    @Test
    void harden_addsHttpOnlyAndSameSite_toBareSessionCookie() {
        assertThat(SessionCookieHardening.harden("JSESSIONID=abc; path=/", false))
                .isEqualTo("JSESSIONID=abc; path=/; HttpOnly; SameSite=Lax");
    }

    @Test
    void harden_addsSecureToo_whenSecure() {
        assertThat(SessionCookieHardening.harden("JSESSIONID=abc; path=/", true))
                .isEqualTo("JSESSIONID=abc; path=/; HttpOnly; SameSite=Lax; Secure");
    }

    /** The header that deletes the session cookie is hardened like the one that sets it. */
    @Test
    void harden_coversTheDeletionCookie() {
        assertThat(SessionCookieHardening.harden("JSESSIONID=; Max-Age=0; path=/", true))
                .isEqualTo("JSESSIONID=; Max-Age=0; path=/; HttpOnly; SameSite=Lax; Secure");
    }

    @ParameterizedTest
    @ValueSource(strings = { "theme=dark; path=/", "XJSESSIONID=abc", "JSESSIONIDSSO=abc; path=/", "JSESSIONID",
            "theme=JSESSIONID=abc" })
    void harden_leavesOtherCookiesAlone(final String value) {
        assertThat(SessionCookieHardening.harden(value, true)).isEqualTo(value);
    }

    @Test
    void hardenSetCookies_changesOnlyTheSessionCookie_andKeepsTheOrder() {
        final var headers = MultiMap.caseInsensitiveMultiMap().add(SET_COOKIE, "theme=dark")
                .add(SET_COOKIE, "JSESSIONID=abc").add(SET_COOKIE, "lang=de");

        SessionCookieHardening.hardenSetCookies(headers, false);

        assertThat(headers.getAll(SET_COOKIE)).containsExactly("theme=dark", "JSESSIONID=abc; HttpOnly; SameSite=Lax",
                "lang=de");
    }

    @Test
    void hardenSetCookies_addsNoHeader_withoutSetCookie() {
        final var headers = MultiMap.caseInsensitiveMultiMap().add("X-Other", "1");

        SessionCookieHardening.hardenSetCookies(headers, true);

        assertThat(headers.names()).containsExactly("X-Other");
    }

    @ParameterizedTest
    @ValueSource(strings = { "https", "HTTPS", " https ", "https, http", "https,http", "wss", "WSS, ws" })
    void overTls_isTrue_whenTheClientCameOverHttps(final String forwardedProto) {
        assertThat(SessionCookieHardening.overTls(false, forwardedProto)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "http", "http, https", "ws", "httpsx", "wss2", "", " ", ", https" })
    void overTls_isFalse_otherwise(final String forwardedProto) {
        assertThat(SessionCookieHardening.overTls(false, forwardedProto)).isFalse();
    }

    @Test
    void overTls_isTrue_onTlsConnection_whateverTheHeaderSays() {
        assertThat(SessionCookieHardening.overTls(true, null)).isTrue();
        assertThat(SessionCookieHardening.overTls(true, "http")).isTrue();
    }
}
