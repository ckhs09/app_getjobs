package com.getjobs.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ResumeImporterTest {
    @Test
    public void cleansImportedTextWithoutDroppingParagraphs() {
        String cleaned = ResumeImporter.cleanText("\r\n 项目经历 \t \r\n\r\n\r\n 负责 RAG 服务 \u0000 \r\n");
        assertEquals("项目经历\n\n负责 RAG 服务", cleaned);
    }

    @Test
    public void resolvesCommonResumeFormats() {
        assertEquals("pdf", ResumeImporter.resolveType("简历.PDF", "application/octet-stream"));
        assertEquals("docx", ResumeImporter.resolveType("简历.docx", ""));
        assertEquals("html", ResumeImporter.resolveType("简历.html", "text/html"));
        assertEquals("text", ResumeImporter.resolveType("简历.md", "text/markdown"));
        assertEquals("unsupported-doc", ResumeImporter.resolveType("旧简历.doc", "application/msword"));
        assertTrue(ResumeImporter.resolveType("unknown.bin", "application/octet-stream").isEmpty());
    }

    @Test
    public void extractsReadableTextFromDocxBody() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                + "<w:body><w:p><w:r><w:t>AI 应用工程师</w:t></w:r></w:p>"
                + "<w:p><w:r><w:t>负责 RAG 与 Agent 工作流</w:t></w:r></w:p>"
                + "</w:body></w:document>";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        String text = ResumeImporter.extractDocx(bytes.toByteArray());
        assertTrue(text.contains("AI 应用工程师"));
        assertTrue(text.contains("负责 RAG 与 Agent 工作流"));
        assertFalse(text.contains("<w:t>"));
    }
}
