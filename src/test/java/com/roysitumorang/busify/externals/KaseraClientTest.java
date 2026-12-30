package com.roysitumorang.busify.externals;

import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.models.PaymentRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KaseraClientTest {
    private static final byte[] BODY = "{\"type\":\"payment.paid\"}".getBytes(StandardCharsets.UTF_8);
    private static final Instant NOW = Instant.ofEpochSecond(1_800_000_000);

    private static boolean isSigned(String signature, Instant now) {
        return KaseraClient.isSigned("secret", BODY, signature, now);
    }

    @Test
    @DisplayName("PMT-04: a signature counts for its body, its secret and five minutes")
    void signatures() {
        String right = KaseraClient.sign("secret", "1800000000", BODY);
        assertTrue(isSigned("t=1800000000,v1=" + right, NOW));
        assertTrue(isSigned("t=1800000000,v1=" + right, NOW.plusSeconds(300)));
        assertFalse(isSigned("t=1800000000,v1=" + right, NOW.plusSeconds(301)));
        // another time than the signed one
        assertFalse(isSigned("t=1800000001,v1=" + right, NOW));
        // while the secret is changed there are two
        assertTrue(isSigned("t=1800000000, v1=00, v1=" + right, NOW));
        assertFalse(isSigned("t=1800000000,v1=" + KaseraClient.sign("other", "1800000000", BODY), NOW));
        for (String nonsense : List.of("", "v1=" + right, "t=x,v1=" + right, "t=1800000000")) {
            assertFalse(isSigned(nonsense, NOW), nonsense);
        }
        assertFalse(isSigned(null, NOW));
        assertFalse(KaseraClient.isSigned("", BODY, "t=1800000000,v1=" + KaseraClient.sign("x", "1", BODY), NOW));
    }

    @Test
    @DisplayName("reads a virtual account, and a page when there is nothing else to pay with")
    void transactions() throws IOException {
        KaseraClient.Transaction account = KaseraClient.readTransaction(Json.MAPPER.readTree("""
                {"id": "payreq_1", "status": "pending", "checkout_url": "https://pay/p/1",
                 "payment": {"type": "payment_code", "payment_code": "7007123", "bank": "BCA"}}"""));
        assertEquals(PaymentRequest.Type.PAYMENT_CODE, account.paymentType());
        assertEquals("7007123", account.paymentCode());
        assertEquals("BCA", account.bank());
        KaseraClient.Transaction page = KaseraClient.readTransaction(Json.MAPPER.readTree("""
                {"id": "payreq_2", "status": "pending", "checkout_url": "https://pay/p/2", "payment": null}"""));
        assertEquals(PaymentRequest.Type.REDIRECT, page.paymentType());
        assertEquals("https://pay/p/2", page.checkoutUrl());
        assertNull(page.bank());
    }

    @Test
    @DisplayName("an email is sent as form data")
    void multipart() {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("to", "siti@example.com");
        fields.put("text", "Halo\nSiti");
        assertEquals(
                "--b\r\nContent-Disposition: form-data; name=\"to\"\r\n\r\nsiti@example.com\r\n"
                        + "--b\r\nContent-Disposition: form-data; name=\"text\"\r\n\r\nHalo\nSiti\r\n--b--\r\n",
                new String(KirimEmailClient.toMultipart("b", fields), StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("EML-02: no answer, a limit and their trouble are worth another try; a refusal isn't")
    void retries() {
        for (int status : List.of(0, 429, 500, 503)) {
            assertTrue(new ExternalServiceException(status, "", null).isWorthRetrying());
        }
        for (int status : List.of(400, 401, 404, 422)) {
            assertFalse(new ExternalServiceException(status, "", null).isWorthRetrying());
        }
    }
}
