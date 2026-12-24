package com.getjobs.worker.foreign;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Greenhouse 公开 Job Board API：
 * GET https://boards-api.greenhouse.io/v1/boards/{board}/jobs?content=true
 * content 是实体编码的 HTML；location 有时只是 "Hybrid"，真实地点在 offices 里，
 * 所以把两者拼起来再做地点过滤。
 */
@Component
public class GreenhouseProvider implements ForeignBoardProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String providerName() {
        return "greenhouse";
    }

    @Override
    public List<ForeignJobPosting> fetchJobs(String boardToken, String companyName) throws Exception {
        String token = AtsHttp.requireSafeToken(boardToken);
        String json = AtsHttp.get(
                "https://boards-api.greenhouse.io/v1/boards/" + token + "/jobs?content=true");
        return parse(json, companyName);
    }

    static List<ForeignJobPosting> parse(String json, String companyName) throws Exception {
        JsonNode jobs = MAPPER.readTree(json).path("jobs");
        List<ForeignJobPosting> result = new ArrayList<>();
        if (!jobs.isArray()) {
            return result;
        }
        for (JsonNode job : jobs) {
            String id = job.path("id").asText("");
            if (id.isBlank()) {
                continue;
            }
            StringJoiner location = new StringJoiner("; ");
            String locationName = job.path("location").path("name").asText("");
            if (!locationName.isBlank()) {
                location.add(locationName);
            }
            for (JsonNode office : job.path("offices")) {
                String officeName = office.path("name").asText("");
                if (!officeName.isBlank() && !officeName.equals(locationName)) {
                    location.add(officeName);
                }
            }
            StringJoiner department = new StringJoiner(", ");
            for (JsonNode dept : job.path("departments")) {
                String name = dept.path("name").asText("");
                if (!name.isBlank()) {
                    department.add(name);
                }
            }
            String url = job.path("absolute_url").asText("");
            String company = job.path("company_name").asText("");
            result.add(new ForeignJobPosting(
                    id,
                    company.isBlank() ? companyName : company,
                    job.path("title").asText(""),
                    location.toString(),
                    department.toString(),
                    url,
                    // Greenhouse 申请表单就在岗位页下方（#app 锚点）
                    url.isBlank() ? url : url + "#app",
                    HtmlText.toPlainText(job.path("content").asText("")),
                    job.path("first_published").asText(job.path("updated_at").asText(""))));
        }
        return result;
    }
}
