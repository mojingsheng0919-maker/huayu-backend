package com.huayu.flowerisle.b.common;

import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Component;

/** 富文本白名单清洗；在入库前执行，公开快照只来自清洗后的编辑快照。 */
@Component
public class HtmlSanitizer {

    private final Safelist safelist = buildSafelist();

    public String clean(String raw) {
        if (raw == null) {
            return null;
        }
        return Jsoup.clean(raw, "", safelist);
    }

    private static Safelist buildSafelist() {
        return Safelist.relaxed()
                .addTags("figure", "figcaption")
                .addAttributes("img", "alt", "title")
                .addProtocols("img", "src", "http", "https");
    }
}

