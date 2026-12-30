package com.roysitumorang.busify.config;

/** The payment gateway Kasera Pay. Without a key online payments are off. */
public record KaseraConfig(String baseUrl, String apiKey, String webhookSecret) {
    static KaseraConfig from(Environment environment) {
        KaseraConfig config = new KaseraConfig(
                environment.optional("KASERA_PAY_BASE_URL", "https://pay.kasera.id"),
                environment.optional("KASERA_PAY_KEY", ""),
                environment.optional("KASERA_PAY_WEBHOOK_SECRET", ""));
        // without the secret customers could pay, and we would never hear of it
        if (config.isOn() && config.webhookSecret().isEmpty()) {
            throw new IllegalStateException("env KASERA_PAY_WEBHOOK_SECRET is required with KASERA_PAY_KEY");
        }
        return config;
    }

    public boolean isOn() {
        return !apiKey.isEmpty();
    }
}
