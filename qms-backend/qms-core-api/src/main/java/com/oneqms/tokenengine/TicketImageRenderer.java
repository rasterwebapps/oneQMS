package com.oneqms.tokenengine;

import com.oneqms.tokenengine.TokenModels.PrintPayload;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * Lightweight headless 1-bit monochrome PNG ticket renderer for Headless Host applications
 * requesting ?includeRenderedTicket=png (GAP-10). Kiosks still render locally on Canvas (GAP-06).
 */
@Component
public class TicketImageRenderer {

    private static final int TICKET_WIDTH = 384;
    private static final int TICKET_HEIGHT = 260;

    static {
        System.setProperty("java.awt.headless", "true");
    }

    public byte[] renderMonochromePng(PrintPayload payload) {
        BufferedImage img = new BufferedImage(TICKET_WIDTH, TICKET_HEIGHT, BufferedImage.TYPE_BYTE_BINARY);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, TICKET_WIDTH, TICKET_HEIGHT);

            g.setColor(Color.BLACK);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
            g.drawString("oneQMS", 145, 30);

            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
            g.drawString(safe(payload.serviceLabel()), 24, 62);

            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 56));
            g.drawString(safe(payload.tokenNumber()), 60, 145);

            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            g.drawString("Waiting ahead: " + payload.waitingAhead(), 24, 190);
            g.drawString("Est. wait: ~" + Math.max(1, payload.estimatedWaitSeconds() / 60) + " min", 24, 214);
            g.drawString("Ref: " + safe(payload.qrPayload()), 24, 238);
        } finally {
            g.dispose();
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(img, "png", out);
        } catch (IOException e) {
            throw new IllegalStateException("PNG ticket rendering failed", e);
        }
        return out.toByteArray();
    }

    public String renderMonochromePngDataUri(PrintPayload payload) {
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(renderMonochromePng(payload));
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
