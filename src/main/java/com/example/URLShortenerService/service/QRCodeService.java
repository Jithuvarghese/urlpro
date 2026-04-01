package com.example.URLShortenerService.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;

@Service
public class QRCodeService {

    private static final int QR_CODE_SIZE = 200;

    /**
     * Generates a QR code for the given text and returns it as a base64 encoded string.
     * 
     * @param text The text to encode in the QR code
     * @return Base64 encoded PNG image of the QR code
     */
    public String generateQRCode(String text) {
        try {
            QRCodeWriter qrCodeWriter = new QRCodeWriter();
            BitMatrix bitMatrix = qrCodeWriter.encode(text, BarcodeFormat.QR_CODE, QR_CODE_SIZE, QR_CODE_SIZE);

            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(bitMatrix, "PNG", outputStream);

            byte[] qrCodeBytes = outputStream.toByteArray();
            return Base64.getEncoder().encodeToString(qrCodeBytes);

        } catch (WriterException | IOException e) {
            throw new RuntimeException("Failed to generate QR code", e);
        }
    }

    /**
     * Generates a QR code and returns the data URL for direct embedding in HTML.
     * 
     * @param text The text to encode in the QR code
     * @return Data URL string that can be used directly in img src attribute
     */
    public String generateQRCodeDataUrl(String text) {
        String base64QRCode = generateQRCode(text);
        return "data:image/png;base64," + base64QRCode;
    }
}
