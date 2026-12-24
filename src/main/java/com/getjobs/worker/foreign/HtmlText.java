package com.getjobs.worker.foreign;

import java.util.regex.Pattern;

/**
 * 把 ATS 返回的 HTML 岗位描述清洗成纯文本。
 * Greenhouse 的 content 是 HTML 实体编码过的（&lt;div&gt;），要先解实体再去标签；
 * Lever/Ashby 有现成的 Plain 字段时优先用 Plain，这里做兜底。
 */
public final class HtmlText {

    private static final Pattern SCRIPT_STYLE = Pattern.compile(
            "(?is)<(script|style)[^>]*>.*?</\\1>");
    private static final Pattern BLOCK_BREAK = Pattern.compile(
            "(?i)</(p|div|li|h[1-6]|tr|section|article)>|<br\\s*/?>");
    private static final Pattern ANY_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern MANY_BLANKS = Pattern.compile("\\n{3,}");
    private static final Pattern TRAILING_SPACES = Pattern.compile("[ \\t]+\\n");
    private static final Pattern LEADING_SPACES = Pattern.compile("(?m)^[ \\t]+");

    private HtmlText() {
    }

    public static String toPlainText(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        String text = decodeEntities(html);
        // 解完实体后可能露出真正的标签（Greenhouse），再走一遍去标签
        text = SCRIPT_STYLE.matcher(text).replaceAll(" ");
        text = BLOCK_BREAK.matcher(text).replaceAll("\n");
        text = ANY_TAG.matcher(text).replaceAll(" ");
        text = decodeEntities(text);
        text = text.replace('\u00A0', ' ');
        text = TRAILING_SPACES.matcher(text).replaceAll("\n");
        text = LEADING_SPACES.matcher(text).replaceAll("");
        text = MANY_BLANKS.matcher(text).replaceAll("\n\n");
        return text.strip();
    }

    /** 只解 ATS 响应里常见的实体，不引入额外依赖 */
    static String decodeEntities(String text) {
        if (text == null) {
            return "";
        }
        String out = text
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ");
        // 数字实体 &#123; / &#x1F600;
        StringBuilder sb = new StringBuilder(out.length());
        int i = 0;
        while (i < out.length()) {
            if (out.startsWith("&#", i)) {
                int semi = out.indexOf(';', i);
                if (semi > i && semi - i <= 10) {
                    String code = out.substring(i + 2, semi);
                    try {
                        int cp = code.startsWith("x") || code.startsWith("X")
                                ? Integer.parseInt(code.substring(1), 16)
                                : Integer.parseInt(code);
                        sb.appendCodePoint(cp);
                        i = semi + 1;
                        continue;
                    } catch (NumberFormatException ignored) {
                        // 不是合法数字实体，原样保留
                    }
                }
            }
            sb.append(out.charAt(i));
            i++;
        }
        // &amp; 最后解，避免把 &amp;lt; 误解成 <
        return sb.toString().replace("&amp;", "&");
    }
}
