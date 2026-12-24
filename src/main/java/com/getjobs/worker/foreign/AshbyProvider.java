package com.getjobs.worker.foreign;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Ashby 公开 Job Board API：
 * GET https://api.ashbyhq.com/posting-api/job-board/{board}?includeCompensation=true
 * 有现成的 descriptionPlain / jobUrl / applyUrl，secondaryLocations 也要算进地点。
 */
@Component
public class AshbyProvider implements ForeignBoardProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String providerName() {
        return "ashby";
    }

    @Override
    public List<ForeignJobPosting> fetchJobs(String boardToken, String companyName) throws Exception {
        String token = AtsHttp.requireSafeToken(boardToken);
        String json = AtsHttp.get("https://api.ashbyhq.com/posting-api/job-board/" + token
                + "?includeCompensation=true");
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
            if (id.isBlank() || !job.path("isListed").asBoolean(true)) {
                continue;
            }
            StringJoiner location = new StringJoiner("; ");
            String main = job.path("location").asText("");
            if (!main.isBlank()) {
                location.add(main);
            }
            for (JsonNode secondary : job.path("secondaryLocations")) {
                String name = secondary.isObject()
                        ? secondary.path("location").asText("")
                        : secondary.asText("");
                if (!name.isBlank()) {
                    location.add(name);
                }
            }
            if (job.path("isRemote").asBoolean(false)
                    && !location.toString().toLowerCase().contains("remote")) {
                location.add("Remote");
            }
            String description = job.path("descriptionPlain").asText("");
            if (description.isBlank()) {
                description = HtmlText.toPlainText(job.path("descriptionHtml").asText(""));
            }
            result.add(new ForeignJobPosting(
                    id,
                    companyName,
                    job.path("title").asText(""),
                    location.toString(),
                    job.path("department").asText(job.path("team").asText("")),
                    job.path("jobUrl").asText(""),
                    job.path("applyUrl").asText(""),
                    description.strip(),
                    job.path("publishedAt").asText("")));
        }
        return result;
    }
}
