package com.getjobs.worker.foreign;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Lever 公开 Postings API：
 * GET https://api.lever.co/v0/postings/{company}?mode=json
 * 响应是岗位数组；描述拆在 opening/descriptionBody/lists/additional 几段，
 * 优先拼 Plain 版本，lists 只有 HTML 需要清洗。
 */
@Component
public class LeverProvider implements ForeignBoardProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String providerName() {
        return "lever";
    }

    @Override
    public List<ForeignJobPosting> fetchJobs(String boardToken, String companyName) throws Exception {
        String token = AtsHttp.requireSafeToken(boardToken);
        String json = AtsHttp.get("https://api.lever.co/v0/postings/" + token + "?mode=json");
        return parse(json, companyName);
    }

    static List<ForeignJobPosting> parse(String json, String companyName) throws Exception {
        JsonNode jobs = MAPPER.readTree(json);
        List<ForeignJobPosting> result = new ArrayList<>();
        if (!jobs.isArray()) {
            return result;
        }
        for (JsonNode job : jobs) {
            String id = job.path("id").asText("");
            if (id.isBlank()) {
                continue;
            }
            JsonNode categories = job.path("categories");
            StringJoiner location = new StringJoiner("; ");
            for (JsonNode loc : categories.path("allLocations")) {
                if (!loc.asText("").isBlank()) {
                    location.add(loc.asText());
                }
            }
            if (location.length() == 0) {
                location.add(categories.path("location").asText(""));
            }
            String workplace = job.path("workplaceType").asText("");
            if ("remote".equalsIgnoreCase(workplace)
                    && !location.toString().toLowerCase().contains("remote")) {
                location.add("Remote");
            }
            long createdAt = job.path("createdAt").asLong(0);
            result.add(new ForeignJobPosting(
                    id,
                    companyName,
                    job.path("text").asText(""),
                    location.toString(),
                    categories.path("team").asText(categories.path("department").asText("")),
                    job.path("hostedUrl").asText(""),
                    job.path("applyUrl").asText(""),
                    description(job),
                    createdAt > 0 ? Instant.ofEpochMilli(createdAt).toString() : ""));
        }
        return result;
    }

    private static String description(JsonNode job) {
        StringBuilder sb = new StringBuilder();
        append(sb, job.path("openingPlain").asText(""));
        append(sb, job.path("descriptionBodyPlain").asText(""));
        if (sb.length() == 0) {
            append(sb, job.path("descriptionPlain").asText(""));
        }
        for (JsonNode list : job.path("lists")) {
            String heading = list.path("text").asText("");
            if (!heading.isBlank()) {
                append(sb, heading);
            }
            append(sb, HtmlText.toPlainText(list.path("content").asText("")));
        }
        append(sb, job.path("additionalPlain").asText(""));
        return sb.toString().strip();
    }

    private static void append(StringBuilder sb, String part) {
        if (part == null || part.isBlank()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append("\n\n");
        }
        sb.append(part.strip());
    }
}
