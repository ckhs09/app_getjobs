package com.getjobs.mobile;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.Html;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;
import javax.xml.parsers.SAXParserFactory;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class ResumeImporter {
    static final int MAX_FILE_BYTES = 20 * 1024 * 1024;
    static final int MAX_TEXT_CHARS = 100_000;
    static final String[] MIME_TYPES = {
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "text/plain",
            "text/markdown",
            "text/x-markdown",
            "text/html",
            "application/xhtml+xml"
    };

    private ResumeImporter() {
    }

    static Result importUri(Context context, Uri uri) {
        if (uri == null) return Result.error("没有选择简历文件");
        String displayName = displayName(context, uri);
        String mime = context.getContentResolver().getType(uri);
        String type = resolveType(displayName, mime);
        if ("unsupported-doc".equals(type)) {
            return Result.error("暂不支持旧版 .doc 文件，请另存为 DOCX 或 PDF 后再导入");
        }
        if (type.isEmpty()) {
            return Result.error("不支持该文件格式，请选择 PDF、DOCX、TXT、Markdown 或 HTML");
        }
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) return Result.error("无法打开简历文件");
            byte[] bytes = readLimited(input);
            if (bytes == null) {
                return Result.error("文件超过 20 MB，请压缩后再导入");
            }
            String text;
            if ("pdf".equals(type)) {
                text = extractPdf(context, bytes);
            } else if ("docx".equals(type)) {
                text = extractDocx(bytes);
            } else if ("html".equals(type)) {
                text = Html.fromHtml(new String(bytes, StandardCharsets.UTF_8),
                        Html.FROM_HTML_MODE_LEGACY).toString();
            } else {
                text = decodeText(bytes);
            }
            Result result = fromExtractedText(text, displayName);
            if (!result.success && "pdf".equals(type)) {
                result = Result.error("这份 PDF 可能是扫描件或没有文字层，暂无法提取文字。请直接粘贴简历内容。");
            }
            return result;
        } catch (SecurityException error) {
            return Result.error("没有读取该文件的权限，请重新选择");
        } catch (Exception error) {
            String message = JobRules.safe(error.getMessage());
            if (message.toLowerCase(Locale.ROOT).contains("password")) {
                return Result.error("PDF 已加密，无法读取。请导出未加密版本后再导入");
            }
            return Result.error("简历解析失败：" + (message.isBlank() ? "文件可能已损坏" : message));
        }
    }

    static Result importPastedText(String raw) {
        return fromExtractedText(raw, "粘贴的简历");
    }

    static String resolveType(String displayName, String mime) {
        String name = JobRules.safe(displayName).toLowerCase(Locale.ROOT);
        String safeMime = JobRules.safe(mime).toLowerCase(Locale.ROOT);
        if (name.endsWith(".doc")) return "unsupported-doc";
        if (name.endsWith(".pdf") || "application/pdf".equals(safeMime)) return "pdf";
        if (name.endsWith(".docx")
                || "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                .equals(safeMime)) return "docx";
        if (name.endsWith(".html") || name.endsWith(".htm")
                || "text/html".equals(safeMime) || "application/xhtml+xml".equals(safeMime)) {
            return "html";
        }
        if (name.endsWith(".md") || name.endsWith(".markdown")
                || "text/markdown".equals(safeMime) || "text/x-markdown".equals(safeMime)
                || name.endsWith(".txt") || "text/plain".equals(safeMime)) return "text";
        return "";
    }

    static String cleanText(String raw) {
        String text = JobRules.safe(raw)
                .replace('\u0000', ' ')
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace('\u000b', '\n')
                .replace('\f', '\n')
                .replaceAll("[\\t\\x0B\\f]+", " ")
                .replaceAll(" *\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
        return text;
    }

    private static Result fromExtractedText(String raw, String displayName) {
        String text = cleanText(raw);
        if (text.isBlank()) return Result.error("未从文件中提取到文字");
        boolean truncated = false;
        if (text.length() > MAX_TEXT_CHARS) {
            text = text.substring(0, MAX_TEXT_CHARS);
            truncated = true;
        }
        Result result = Result.ok(text, displayName);
        result.truncated = truncated;
        if (truncated) result.warning = "简历内容超过 10 万字，已保留前 10 万字";
        return result;
    }

    private static String extractPdf(Context context, byte[] bytes) throws IOException {
        PDFBoxResourceLoader.init(context.getApplicationContext());
        try (PDDocument document = PDDocument.load(new ByteArrayInputStream(bytes))) {
            if (document.isEncrypted()) {
                throw new IOException("PDF password protected");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }

    static String extractDocx(byte[] bytes) throws Exception {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!"word/document.xml".equals(entry.getName())) continue;
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = zip.read(buffer)) >= 0) output.write(buffer, 0, read);
                return parseDocxXml(output.toByteArray());
            }
        }
        throw new IOException("DOCX 中未找到正文");
    }

    private static String parseDocxXml(byte[] xmlBytes) throws Exception {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(false);
        setXmlFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true);
        setXmlFeature(factory, "http://xml.org/sax/features/external-general-entities", false);
        setXmlFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false);
        final StringBuilder text = new StringBuilder();
        DefaultHandler handler = new DefaultHandler() {
            private boolean inText;

            @Override
            public void startElement(String uri, String localName, String qName,
                                     Attributes attributes) {
                String name = localXmlName(localName, qName);
                if ("t".equals(name)) inText = true;
                else if ("tab".equals(name)) text.append('\t');
                else if ("br".equals(name) || "cr".equals(name)) text.append('\n');
            }

            @Override
            public void characters(char[] ch, int start, int length) {
                if (inText) text.append(ch, start, length);
            }

            @Override
            public void endElement(String uri, String localName, String qName) {
                String name = localXmlName(localName, qName);
                if ("t".equals(name)) inText = false;
                else if ("p".equals(name) || "tr".equals(name)) text.append('\n');
            }
        };
        factory.newSAXParser().parse(new InputSource(new ByteArrayInputStream(xmlBytes)), handler);
        return text.toString();
    }

    private static String localXmlName(String localName, String qName) {
        String name = localName == null || localName.isBlank() ? qName : localName;
        int colon = name == null ? -1 : name.indexOf(':');
        return colon >= 0 ? name.substring(colon + 1) : name;
    }

    private static void setXmlFeature(SAXParserFactory factory, String feature,
                                      boolean enabled) {
        try {
            factory.setFeature(feature, enabled);
        } catch (Exception ignored) {
            // 某些 Android 实现不支持所有安全特性；正文解析仍会继续。
        }
    }

    private static String decodeText(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ignored) {
            return new String(bytes, Charset.forName("GB18030"));
        }
    }

    private static byte[] readLimited(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        int total = 0;
        int read;
        while ((read = input.read(buffer)) >= 0) {
            total += read;
            if (total > MAX_FILE_BYTES) return null;
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static String displayName(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    String value = cursor.getString(index);
                    if (value != null && !value.isBlank()) return value;
                }
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null || last.isBlank() ? "简历文件" : last;
    }

    static final class Result {
        final boolean success;
        final String text;
        final String displayName;
        final String error;
        String warning = "";
        boolean truncated;

        private Result(boolean success, String text, String displayName, String error) {
            this.success = success;
            this.text = text;
            this.displayName = displayName;
            this.error = error;
        }

        static Result ok(String text, String displayName) {
            return new Result(true, text, displayName, "");
        }

        static Result error(String error) {
            return new Result(false, "", "", error);
        }
    }
}
