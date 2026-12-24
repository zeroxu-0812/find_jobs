package com.getjobs.worker.foreign;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 三个 ATS provider 的 fixture 解析测试，不依赖网络 */
class ForeignProviderParseTest {

    private String fixture(String name) throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/foreign/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void greenhouseParsesLocationOfficesAndEncodedContent() throws Exception {
        List<ForeignJobPosting> jobs = GreenhouseProvider.parse(fixture("greenhouse.json"), "Cloudflare");
        assertEquals(2, jobs.size());
        ForeignJobPosting first = jobs.get(0);
        assertEquals("8420352", first.externalId());
        assertEquals("Cloudflare", first.company());
        // location 只有 Hybrid 时，offices 里的真实地点要拼进来（去重）
        assertEquals("Hybrid; Singapore", first.location());
        assertEquals("Engineering", first.department());
        assertTrue(first.applyUrl().endsWith("#app"));
        // content 是实体编码的 HTML，清洗后是纯文本
        assertTrue(first.description().contains("Build & ship"), first.description());
        assertTrue(first.description().contains("Java"));
        assertFalse(first.description().contains("<"));
        // company_name 缺失时用 board 的公司名兜底
        assertEquals("Cloudflare", jobs.get(1).company());
    }

    @Test
    void leverParsesCategoriesAndPlainDescription() throws Exception {
        List<ForeignJobPosting> jobs = LeverProvider.parse(fixture("lever.json"), "Ro");
        assertEquals(1, jobs.size());
        ForeignJobPosting job = jobs.get(0);
        assertEquals("3910baa9-f961-4380-ad0a-01deec07f7a2", job.externalId());
        assertEquals("Ro", job.company());
        assertEquals("Singapore; Remote - APAC", job.location());
        assertEquals("Data", job.department());
        assertEquals("https://jobs.lever.co/ro/3910baa9-f961-4380-ad0a-01deec07f7a2/apply", job.applyUrl());
        assertTrue(job.description().contains("Join us"));
        assertTrue(job.description().contains("What You'll Do"));
        assertTrue(job.description().contains("SQL"));
        assertFalse(job.description().contains("<li>"));
        assertFalse(job.postedAt().isBlank());
    }

    @Test
    void ashbyParsesAndSkipsUnlisted() throws Exception {
        List<ForeignJobPosting> jobs = AshbyProvider.parse(fixture("ashby.json"), "Miro");
        assertEquals(1, jobs.size(), "isListed=false 的岗位应跳过");
        ForeignJobPosting job = jobs.get(0);
        assertEquals("Tokyo; Singapore", job.location());
        assertEquals("Miro", job.department());
        assertTrue(job.applyUrl().endsWith("/application"));
        assertEquals("About\nSell and grow", job.description());
    }

    @Test
    void htmlTextDecodesEntitiesAndStripsTags() {
        assertEquals("Hello & welcome\nWorld",
                HtmlText.toPlainText("&lt;p&gt;Hello &amp;amp; welcome&lt;/p&gt;&lt;p&gt;World&lt;/p&gt;"));
        assertEquals("", HtmlText.toPlainText(null));
        assertEquals("a b", HtmlText.toPlainText("<script>evil()</script>a&nbsp;b"));
    }
}
