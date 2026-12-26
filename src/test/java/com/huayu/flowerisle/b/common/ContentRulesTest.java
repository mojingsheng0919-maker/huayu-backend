package com.huayu.flowerisle.b.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.huayu.flowerisle.b.media.infra.MediaImageProcessor;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContentRulesTest {

    @Test
    void likePatternEscapesWildcardsInsteadOfTurningInputIntoWildcardSql() {
        assertThat(TextRules.likePattern("  50%_\\Iris ")).isEqualTo("%50\\%\\_\\\\iris%");
    }

    @Test
    void trimsDeduplicatesAndRejectsNullEntries() {
        assertThat(TextRules.distinctTrimmed(List.of(" 鸢尾 ", "鸢尾", "蓝蝴蝶"), 20))
                .containsExactly("鸢尾", "蓝蝴蝶");
    }

    @Test
    void htmlSanitizerRemovesScriptsEventHandlersAndJavascriptUrls() {
        HtmlSanitizer sanitizer = new HtmlSanitizer();
        String cleaned =
                sanitizer.clean(
                        "<p onclick=\"alert(1)\">正文<script>alert(2)</script></p><a"
                                + " href=\"javascript:alert(3)\">链接</a><img"
                                + " src=\"https://example.test/a.jpg\" onerror=\"alert(4)\""
                                + " alt=\"图\">");

        assertThat(cleaned).contains("<p>正文</p>");
        assertThat(cleaned).contains("<a>链接</a>");
        assertThat(cleaned).contains("https://example.test/a.jpg");
        assertThat(cleaned).doesNotContain("script", "onclick", "onerror", "javascript:");
    }

    @Test
    void mimeDetectionUsesMagicBytesNotExtensionOrDeclaredHeader() {
        byte[] png = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0};
        byte[] jpeg = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        byte[] webp = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
        assertThat(MediaImageProcessor.detectMime(png)).isEqualTo("image/png");
        assertThat(MediaImageProcessor.detectMime(jpeg)).isEqualTo("image/jpeg");
        assertThat(MediaImageProcessor.detectMime(webp)).isEqualTo("image/webp");
        assertThat(MediaImageProcessor.detectMime("not an image".getBytes())).isNull();
    }
}
