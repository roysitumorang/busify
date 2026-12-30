package com.roysitumorang.busify.config;

/** Sending emails through kirim.email. Without a token no email is sent. */
public record KirimEmailConfig(String baseUrl, String username, String token, String domain, String from) {
    static KirimEmailConfig from(Environment environment) {
        String token = environment.optional("KIRIM_EMAIL_TOKEN", "");
        String baseUrl = environment.optional("KIRIM_EMAIL_BASE_URL", "https://smtp-app.kirim.email");
        return token.isEmpty()
                ? new KirimEmailConfig(baseUrl, "", "", "", "")
                : new KirimEmailConfig(
                        baseUrl,
                        environment.required("KIRIM_EMAIL_USERNAME"),
                        token,
                        environment.required("KIRIM_EMAIL_DOMAIN"),
                        environment.required("KIRIM_EMAIL_FROM"));
    }

    public boolean isOn() {
        return !token.isEmpty();
    }
}
