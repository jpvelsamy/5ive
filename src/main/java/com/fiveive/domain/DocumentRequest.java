package com.fiveive.domain;

/**
 * Input request for document processing.
 * @param pdfPath Path to the PDF file to process
 */
public record DocumentRequest(String pdfPath) {}
