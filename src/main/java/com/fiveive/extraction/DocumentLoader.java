package com.fiveive.extraction;

import com.fiveive.domain.PageContent;

import java.util.List;

/**
 * Interface for loading and parsing PDF documents.
 * Single Responsibility: Load documents and extract raw page content.
 */
public interface DocumentLoader {

    /**
     * Load a PDF document and extract content from all pages.
     *
     * @param pdfPath Path to the PDF file
     * @return List of page contents
     * @throws DocumentLoadException if loading fails
     */
    List<PageContent> loadDocument(String pdfPath);

    /**
     * Get the total number of pages in a document.
     *
     * @param pdfPath Path to the PDF file
     * @return Total page count
     */
    int getPageCount(String pdfPath);

    /**
     * Exception thrown when document loading fails.
     */
    class DocumentLoadException extends RuntimeException {
        public DocumentLoadException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
