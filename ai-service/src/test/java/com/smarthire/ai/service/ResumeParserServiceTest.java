package com.smarthire.ai.service;

import com.smarthire.ai.dto.ResumeParseResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class ResumeParserServiceTest {

    @Mock
    private ChatClient chatClient;

    @InjectMocks
    private ResumeParserService resumeParserService;

    @Test
    @DisplayName("Should parse resume text and return structured candidate skills and experience")
    void testParseResumeTextFallback() {
        String sampleResumeText = """
                Alex Muller
                Email: alex.muller@example.de
                Phone: +49 176 1234567
                Senior Backend Engineer with 6 years experience in Java, Spring Boot,
                Apache Kafka, Microservices, and Elasticsearch.
                """;

        ResumeParseResult result = resumeParserService.parseResumeText(sampleResumeText);

        assertNotNull(result);
        assertNotNull(result.skills());
        assertTrue(result.skills().contains("Java"));
        assertTrue(result.skills().contains("Kafka"));
        assertTrue(result.experienceYears() >= 5);
    }

    @Test
    @DisplayName("Should parse resume file from MockMultipartFile via Apache Tika")
    void testParseResumeMultipartFile() {
        org.springframework.mock.web.MockMultipartFile file = new org.springframework.mock.web.MockMultipartFile(
                "file",
                "cv.txt",
                "text/plain",
                "Jane Doe. Senior Java Engineer with 7 years experience in Spring Boot and Kafka.".getBytes()
        );

        ResumeParseResult result = resumeParserService.parseResume(file);

        assertNotNull(result);
        assertNotNull(result.skills());
        assertTrue(result.skills().contains("Java"));
    }

    @Test
    @DisplayName("Should extract real text from PDF bytes using Apache PDFBox")
    void testExtractTextFromRealPdf() throws Exception {
        byte[] pdfBytes;
        try (org.apache.pdfbox.pdmodel.PDDocument doc = new org.apache.pdfbox.pdmodel.PDDocument()) {
            org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage();
            doc.addPage(page);
            try (org.apache.pdfbox.pdmodel.PDPageContentStream cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(
                        org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Alex Engineer - 7 years Java Spring Boot Kafka Kubernetes");
                cs.endText();
            }
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            doc.save(baos);
            pdfBytes = baos.toByteArray();
        }

        String extracted = resumeParserService.extractTextFromBytes(pdfBytes, "alex_cv.pdf");
        assertTrue(extracted.contains("Alex Engineer"));
        assertTrue(extracted.contains("Kafka Kubernetes"));
    }

    @Test
    @DisplayName("AI Integration: Truncate oversized resume text and parse structured LLM result when available")
    void testParseResumeTextTruncatedAndAiHappyPath() {
        var reqSpec = org.mockito.Mockito.mock(ChatClient.ChatClientRequestSpec.class);
        var callSpec = org.mockito.Mockito.mock(ChatClient.CallResponseSpec.class);
        ResumeParseResult aiParsed = new ResumeParseResult(
                "Elena", "elena@dev.io", null, "Staff Engineer", "Cloud", java.util.List.of("Java", "Redis"), 9, java.util.List.of(), java.util.List.of());

        org.mockito.Mockito.when(chatClient.prompt()).thenReturn(reqSpec);
        org.mockito.Mockito.when(reqSpec.user(org.mockito.ArgumentMatchers.anyString())).thenReturn(reqSpec);
        org.mockito.Mockito.when(reqSpec.call()).thenReturn(callSpec);
        org.mockito.Mockito.when(callSpec.entity(ResumeParseResult.class)).thenReturn(aiParsed);

        ResumeParseResult result = resumeParserService.parseResumeText("R".repeat(13000));
        assertEquals("Elena", result.fullName());
        assertEquals(9, result.experienceYears());
    }

    @Test
    @DisplayName("CR-007: Extract text from real OOXML .docx ZIP archive using XXE-hardened StAX reader")
    void testExtractTextFromRealDocx() throws Exception {
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(baos)) {
            zos.putNextEntry(new java.util.zip.ZipEntry("word/document.xml"));
            String xml = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p><w:r><w:t>Priya Nair - Staff Platform Engineer</w:t></w:r></w:p>
                        <w:p><w:r><w:t>10 years Java Kafka Kubernetes</w:t></w:r></w:p>
                      </w:body>
                    </w:document>
                    """;
            zos.write(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        String extracted = resumeParserService.extractTextFromBytes(baos.toByteArray(), "priya.docx");
        assertTrue(extracted.contains("Priya Nair"));
        assertTrue(extracted.contains("Kafka Kubernetes"));

        java.nio.file.Path tmpDocx = java.nio.file.Files.createTempFile("resume-", ".docx");
        try {
            java.nio.file.Files.write(tmpDocx, baos.toByteArray());
            assertTrue(resumeParserService.extractTextFromFile(tmpDocx.toFile()).contains("Staff Platform Engineer"));
        } finally {
            java.nio.file.Files.deleteIfExists(tmpDocx);
        }
    }

    @Test
    @DisplayName("Should handle empty bytes and non-PDF fallback cleanly")
    void testExtractTextEdgeCases() {
        assertEquals("", resumeParserService.extractTextFromBytes(new byte[0], "empty.pdf"));
        assertEquals("", resumeParserService.extractTextFromBytes(null, "null.pdf"));
        assertEquals("Plain text CV", resumeParserService.extractTextFromBytes("Plain text CV".getBytes(), "cv.md"));
        assertDoesNotThrow(() -> resumeParserService.extractTextFromBytes("bad zip".getBytes(), "broken.docx"));
    }
}
