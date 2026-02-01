package com.fiveive.vlm;

import com.fiveive.vlm.util.PdfToImageConverter;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Standalone tests for PdfToImageConverter (no Spring context needed).
 */
class PdfConverterStandaloneTest {

    private static final Logger log = LoggerFactory.getLogger(PdfConverterStandaloneTest.class);
    private static final String TEST_PDF_PATH = "/home/jpvel/agent-test/Al_Mazaya_2024.pdf";

    private final PdfToImageConverter converter = new PdfToImageConverter();

    @Test
    void testConvertSinglePage() throws IOException {
        log.info("Testing single page conversion...");

        PdfToImageConverter.PageImage pageImage = converter.convertPage(TEST_PDF_PATH, 1);

        assertNotNull(pageImage);
        assertEquals(1, pageImage.pageNumber());
        assertTrue(pageImage.imageData().length > 0, "Image data should not be empty");
        assertEquals("image/png", pageImage.mediaType());
        assertTrue(pageImage.width() > 0, "Width should be positive");
        assertTrue(pageImage.height() > 0, "Height should be positive");

        log.info("SUCCESS: Page 1 converted to {}x{} PNG ({} bytes)",
            pageImage.width(), pageImage.height(), pageImage.imageData().length);
    }

    @Test
    void testConvertPageRange() throws IOException {
        log.info("Testing page range conversion (pages 1-3)...");

        List<PdfToImageConverter.PageImage> pages = converter.convertPageRange(TEST_PDF_PATH, 1, 3);

        assertEquals(3, pages.size(), "Should have 3 pages");

        for (PdfToImageConverter.PageImage page : pages) {
            assertNotNull(page.imageData());
            assertTrue(page.imageData().length > 0);
            log.info("  Page {}: {}x{}, {} bytes",
                page.pageNumber(), page.width(), page.height(), page.imageData().length);
        }

        log.info("SUCCESS: Converted 3 pages");
    }

    @Test
    void testGetPageCount() throws IOException {
        log.info("Testing page count...");

        int pageCount = converter.getPageCount(TEST_PDF_PATH);

        assertTrue(pageCount > 0, "Should have at least one page");
        log.info("SUCCESS: PDF has {} pages", pageCount);
    }
}
