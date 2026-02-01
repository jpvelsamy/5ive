package com.fiveive.vlm.util;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Utility for converting PDF pages to images for VLM processing.
 * Uses PDFBox for rendering PDF pages as images.
 */
@Component
public class PdfToImageConverter {

    private static final Logger log = LoggerFactory.getLogger(PdfToImageConverter.class);

    /**
     * Default DPI for rendering PDF pages as images.
     * Higher DPI = better quality but larger image size.
     */
    private static final float DEFAULT_DPI = 150f;

    /**
     * Default image format for output.
     */
    private static final String DEFAULT_FORMAT = "PNG";

    /**
     * Represents a converted PDF page.
     */
    public record PageImage(
        int pageNumber,
        byte[] imageData,
        String mediaType,
        int width,
        int height
    ) {}

    /**
     * Convert a specific page of a PDF to an image.
     *
     * @param pdfPath Path to the PDF file
     * @param pageNumber Page number (1-indexed)
     * @return PageImage containing the rendered image
     * @throws IOException if PDF cannot be read or rendered
     */
    public PageImage convertPage(String pdfPath, int pageNumber) throws IOException {
        return convertPage(pdfPath, pageNumber, DEFAULT_DPI, DEFAULT_FORMAT);
    }

    /**
     * Convert a specific page of a PDF to an image with custom settings.
     *
     * @param pdfPath Path to the PDF file
     * @param pageNumber Page number (1-indexed)
     * @param dpi Resolution for rendering
     * @param format Image format (PNG, JPEG, etc.)
     * @return PageImage containing the rendered image
     * @throws IOException if PDF cannot be read or rendered
     */
    public PageImage convertPage(String pdfPath, int pageNumber, float dpi, String format) throws IOException {
        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            throw new IOException("PDF file not found: " + pdfPath);
        }

        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            int totalPages = document.getNumberOfPages();
            if (pageNumber < 1 || pageNumber > totalPages) {
                throw new IllegalArgumentException(
                    String.format("Page number %d out of range (1-%d)", pageNumber, totalPages));
            }

            PDFRenderer renderer = new PDFRenderer(document);
            // PDFBox uses 0-indexed pages
            BufferedImage image = renderer.renderImageWithDPI(pageNumber - 1, dpi, ImageType.RGB);

            byte[] imageData = bufferedImageToBytes(image, format);
            String mediaType = "image/" + format.toLowerCase();

            log.debug("Converted page {} to {} image: {}x{}, {} bytes",
                pageNumber, format, image.getWidth(), image.getHeight(), imageData.length);

            return new PageImage(pageNumber, imageData, mediaType, image.getWidth(), image.getHeight());
        }
    }

    /**
     * Convert all pages of a PDF to images.
     *
     * @param pdfPath Path to the PDF file
     * @return List of PageImage for all pages
     * @throws IOException if PDF cannot be read or rendered
     */
    public List<PageImage> convertAllPages(String pdfPath) throws IOException {
        return convertAllPages(pdfPath, DEFAULT_DPI, DEFAULT_FORMAT);
    }

    /**
     * Convert all pages of a PDF to images with custom settings.
     *
     * @param pdfPath Path to the PDF file
     * @param dpi Resolution for rendering
     * @param format Image format (PNG, JPEG, etc.)
     * @return List of PageImage for all pages
     * @throws IOException if PDF cannot be read or rendered
     */
    public List<PageImage> convertAllPages(String pdfPath, float dpi, String format) throws IOException {
        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            throw new IOException("PDF file not found: " + pdfPath);
        }

        List<PageImage> pages = new ArrayList<>();

        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            PDFRenderer renderer = new PDFRenderer(document);
            int totalPages = document.getNumberOfPages();

            log.info("Converting {} pages from PDF: {}", totalPages, pdfPath);

            for (int i = 0; i < totalPages; i++) {
                BufferedImage image = renderer.renderImageWithDPI(i, dpi, ImageType.RGB);
                byte[] imageData = bufferedImageToBytes(image, format);
                String mediaType = "image/" + format.toLowerCase();

                pages.add(new PageImage(i + 1, imageData, mediaType, image.getWidth(), image.getHeight()));

                if ((i + 1) % 10 == 0) {
                    log.debug("Converted {}/{} pages", i + 1, totalPages);
                }
            }
        }

        log.info("Completed converting {} pages", pages.size());
        return pages;
    }

    /**
     * Convert a range of pages from a PDF to images.
     *
     * @param pdfPath Path to the PDF file
     * @param startPage Start page number (1-indexed, inclusive)
     * @param endPage End page number (1-indexed, inclusive)
     * @return List of PageImage for the range
     * @throws IOException if PDF cannot be read or rendered
     */
    public List<PageImage> convertPageRange(String pdfPath, int startPage, int endPage) throws IOException {
        return convertPageRange(pdfPath, startPage, endPage, DEFAULT_DPI, DEFAULT_FORMAT);
    }

    /**
     * Convert a range of pages from a PDF to images with custom settings.
     *
     * @param pdfPath Path to the PDF file
     * @param startPage Start page number (1-indexed, inclusive)
     * @param endPage End page number (1-indexed, inclusive)
     * @param dpi Resolution for rendering
     * @param format Image format
     * @return List of PageImage for the range
     * @throws IOException if PDF cannot be read or rendered
     */
    public List<PageImage> convertPageRange(String pdfPath, int startPage, int endPage, float dpi, String format)
            throws IOException {
        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            throw new IOException("PDF file not found: " + pdfPath);
        }

        if (startPage < 1 || endPage < startPage) {
            throw new IllegalArgumentException(
                String.format("Invalid page range: %d-%d", startPage, endPage));
        }

        List<PageImage> pages = new ArrayList<>();

        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            PDFRenderer renderer = new PDFRenderer(document);
            int totalPages = document.getNumberOfPages();
            int actualEndPage = Math.min(endPage, totalPages);

            log.info("Converting pages {}-{} from PDF: {}", startPage, actualEndPage, pdfPath);

            for (int i = startPage - 1; i < actualEndPage; i++) {
                BufferedImage image = renderer.renderImageWithDPI(i, dpi, ImageType.RGB);
                byte[] imageData = bufferedImageToBytes(image, format);
                String mediaType = "image/" + format.toLowerCase();

                pages.add(new PageImage(i + 1, imageData, mediaType, image.getWidth(), image.getHeight()));
            }
        }

        return pages;
    }

    /**
     * Get the total number of pages in a PDF.
     *
     * @param pdfPath Path to the PDF file
     * @return Total page count
     * @throws IOException if PDF cannot be read
     */
    public int getPageCount(String pdfPath) throws IOException {
        File pdfFile = new File(pdfPath);
        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            return document.getNumberOfPages();
        }
    }

    private byte[] bufferedImageToBytes(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, format, baos);
        return baos.toByteArray();
    }
}
