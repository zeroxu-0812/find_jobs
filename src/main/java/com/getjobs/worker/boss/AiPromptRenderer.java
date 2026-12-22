package com.getjobs.worker.boss;

import java.util.regex.Pattern;

/** Renders the five supported string slots without interpreting arbitrary percent text. */
final class AiPromptRenderer {
    private static final Pattern SLOT = Pattern.compile("%%|%(?:([1-5])\\$)?s");

    private AiPromptRenderer() {}

    static String render(String prompt, String introduce, String keyword, String jobName, String jd, String sayHi) {
        String[] values = {introduce, keyword, jobName, jd, sayHi};
        var matcher = SLOT.matcher(prompt);
        StringBuilder rendered = new StringBuilder();
        boolean[] used = new boolean[values.length];
        int next = 0;
        while (matcher.find()) {
            String replacement = matcher.group();
            if ("%%".equals(replacement)) {
                replacement = "%";
            } else {
                int index = matcher.group(1) == null ? next++ : Integer.parseInt(matcher.group(1)) - 1;
                if (index < values.length) {
                    replacement = String.valueOf(values[index]);
                    used[index] = true;
                }
            }
            matcher.appendReplacement(rendered, java.util.regex.Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(rendered);
        String[] labels = {"个人介绍", "关键词", "职位名称", "职位描述", "参考语"};
        for (int i = 0; i < values.length; i++) {
            if (!used[i]) {
                rendered.append('\n').append(labels[i]).append('：').append(values[i]);
            }
        }
        return rendered.toString();
    }
}
