package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.IndonesianText;
import com.roysitumorang.busify.models.Booking;
import com.roysitumorang.busify.models.Email;
import com.roysitumorang.busify.models.Ticket;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Writes the emails, in Indonesian, as plain text and as HTML. */
public final class EmailContent {
    private EmailContent() {
    }

    /** What the emails say about a booking. */
    public record Journey(
            String companyName,
            Booking booking,
            List<Ticket> tickets,
            String fromTerminal,
            String toTerminal,
            String departure,
            String registrationNumber) {
    }

    public static Email.Content paymentLink(Journey journey, String checkoutUrl, String payBefore) {
        String code = journey.booking().code();
        String amount = IndonesianText.rupiah(journey.booking().totalAmount());
        return write(
                "Bayar tiket bus Anda, booking " + code,
                journey,
                "Kursi Anda kami simpan. Silakan bayar " + amount + " sebelum " + payBefore
                        + ", setelah itu kursi dijual kembali.",
                checkoutUrl,
                "Setelah pembayaran masuk, kami kirim tiketnya ke email ini.");
    }

    public static Email.Content ticket(Journey journey) {
        return write(
                "Tiket bus Anda, booking " + journey.booking().code(),
                journey,
                "Pembayaran sudah kami terima. Tunjukkan email ini atau sebutkan kode booking saat naik bus.",
                null,
                "Mohon datang paling lambat 30 menit sebelum berangkat.");
    }

    public static Email.Content cancellation(Journey journey) {
        long refund = journey.booking().refundAmount();
        return write(
                "Booking " + journey.booking().code() + " dibatalkan",
                journey,
                "Booking Anda sudah dibatalkan. Alasan: " + journey.booking().cancellationReason() + ".",
                null,
                refund > 0
                        ? "Uang yang dikembalikan: " + IndonesianText.rupiah(refund) + "."
                        : "Tidak ada uang yang dikembalikan.");
    }

    private static Email.Content write(
            String subject, Journey journey, String opening, String link, String closing) {
        Booking booking = journey.booking();
        Map<String, String> facts = new LinkedHashMap<>();
        facts.put("Kode booking", booking.code());
        facts.put("Perjalanan", journey.fromTerminal() + " ke " + journey.toTerminal());
        facts.put("Berangkat", journey.departure());
        facts.put("Bus", journey.registrationNumber());
        facts.put("Penumpang", journey.tickets().stream()
                .map(ticket -> ticket.passengerName() + " (kursi " + ticket.seatNumber() + ")")
                .collect(Collectors.joining(", ")));
        facts.put("Total", IndonesianText.rupiah(booking.totalAmount()));

        StringBuilder text = new StringBuilder("Halo ").append(booking.contactName()).append(",\n\n")
                .append(opening).append("\n\n");
        facts.forEach((name, value) -> text.append(name).append(": ").append(value).append('\n'));
        if (link != null) {
            text.append("\nBayar di sini: ").append(link).append('\n');
        }
        text.append('\n').append(closing).append("\n\n").append(journey.companyName()).append('\n');

        StringBuilder html = new StringBuilder("""
                <!DOCTYPE html><html lang="id"><body style="margin:0;padding:24px;background:#f4f5f2;\
                font-family:Arial,sans-serif;color:#1d2a26;line-height:1.5">\
                <div style="max-width:560px;margin:auto;padding:24px;background:#ffffff;border-radius:8px">""");
        html.append("<p>Halo ").append(escape(booking.contactName())).append(",</p><p>")
                .append(escape(opening)).append("</p><table style=\"width:100%;border-collapse:collapse\">");
        facts.forEach((name, value) -> html
                .append("<tr><td style=\"padding:6px 12px 6px 0;color:#5a6b65;vertical-align:top\">")
                .append(escape(name)).append("</td><td style=\"padding:6px 0;font-weight:bold\">")
                .append(escape(value)).append("</td></tr>"));
        html.append("</table>");
        if (link != null) {
            html.append("<p style=\"margin:24px 0\"><a href=\"").append(escape(link))
                    .append("\" style=\"display:inline-block;padding:12px 20px;background:#0f5c4a;color:#ffffff;"
                            + "text-decoration:none;border-radius:6px\">Bayar sekarang</a></p>");
        }
        html.append("<p>").append(escape(closing)).append("</p><p style=\"color:#5a6b65\">")
                .append(escape(journey.companyName())).append("</p></div></body></html>");
        return new Email.Content(subject, text.toString(), html.toString());
    }

    /** Names and reasons are typed by people: nothing in them may become HTML. */
    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
