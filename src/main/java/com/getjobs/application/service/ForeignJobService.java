package com.getjobs.application.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.getjobs.application.entity.ForeignBoardEntity;
import com.getjobs.application.entity.ForeignConfigEntity;
import com.getjobs.application.entity.ForeignJobEntity;
import com.getjobs.application.entity.ForeignProfileEntity;
import com.getjobs.application.mapper.ForeignBoardMapper;
import com.getjobs.application.mapper.ForeignConfigMapper;
import com.getjobs.application.mapper.ForeignJobMapper;
import com.getjobs.application.mapper.ForeignProfileMapper;
import com.getjobs.worker.foreign.ForeignApplyService;
import com.getjobs.worker.foreign.ForeignBoardProvider;
import com.getjobs.worker.foreign.ForeignJobFilter;
import com.getjobs.worker.foreign.ForeignJobPosting;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 外资企业岗位全流程：渠道同步 -> 过滤去重 -> AI 匹配 -> cover letter -> 投递。
 * 渠道是公开 ATS Job Board API（Greenhouse/Lever/Ashby），无需登录。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ForeignJobService {

    public static final Set<String> PROVIDERS = Set.of("greenhouse", "lever", "ashby");

    /** 允许的状态流转；APPLIED 之后只能往 INTERVIEW/REJECTED 走，避免误操作覆盖投递记录 */
    static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "NEW", Set.of("FILTERED", "SHORTLISTED", "APPLYING", "REJECTED"),
            "FILTERED", Set.of("NEW", "SHORTLISTED", "REJECTED"),
            "SHORTLISTED", Set.of("NEW", "APPLYING", "REJECTED"),
            "APPLYING", Set.of("APPLIED", "FAILED", "SHORTLISTED"),
            "APPLIED", Set.of("INTERVIEW", "REJECTED"),
            "FAILED", Set.of("APPLYING", "SHORTLISTED", "REJECTED"),
            "INTERVIEW", Set.of("APPLIED", "REJECTED"),
            "REJECTED", Set.of("NEW", "SHORTLISTED"));

    private static final Pattern SCORE_PATTERN = Pattern.compile("\"score\"\\s*:\\s*(\\d{1,3})");
    private static final Pattern REASON_PATTERN = Pattern.compile("\"reason\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private final ForeignBoardMapper boardMapper;
    private final ForeignJobMapper jobMapper;
    private final ForeignProfileMapper profileMapper;
    private final ForeignConfigMapper configMapper;
    private final List<ForeignBoardProvider> providers;
    private final AiService aiService;
    private final ForeignApplyService applyService;

    // ==================== 渠道（boards） ====================

    public List<ForeignBoardEntity> listBoards() {
        return boardMapper.selectList(new LambdaQueryWrapper<ForeignBoardEntity>()
                .orderByAsc(ForeignBoardEntity::getProvider)
                .orderByAsc(ForeignBoardEntity::getCompanyName));
    }

    public ForeignBoardEntity createBoard(ForeignBoardEntity board) {
        validateBoard(board);
        Long existing = boardMapper.selectCount(new LambdaQueryWrapper<ForeignBoardEntity>()
                .eq(ForeignBoardEntity::getProvider, board.getProvider())
                .eq(ForeignBoardEntity::getBoardToken, board.getBoardToken()));
        if (existing != null && existing > 0) {
            throw new IllegalArgumentException("该渠道已存在: " + board.getProvider() + "/" + board.getBoardToken());
        }
        board.setId(null);
        if (board.getEnabled() == null) {
            board.setEnabled(1);
        }
        board.setLastSyncAt(null);
        board.setLastError(null);
        board.setCreatedAt(LocalDateTime.now());
        board.setUpdatedAt(LocalDateTime.now());
        boardMapper.insert(board);
        return board;
    }

    public ForeignBoardEntity updateBoard(Long id, ForeignBoardEntity patch) {
        ForeignBoardEntity board = requireBoard(id);
        if (patch.getCompanyName() != null && !patch.getCompanyName().isBlank()) {
            board.setCompanyName(patch.getCompanyName().strip());
        }
        if (patch.getBoardToken() != null && !patch.getBoardToken().isBlank()) {
            board.setBoardToken(patch.getBoardToken().strip());
        }
        if (patch.getProvider() != null && !patch.getProvider().isBlank()) {
            board.setProvider(patch.getProvider().strip().toLowerCase());
        }
        if (patch.getEnabled() != null) {
            board.setEnabled(patch.getEnabled() == 0 ? 0 : 1);
        }
        validateBoard(board);
        board.setUpdatedAt(LocalDateTime.now());
        boardMapper.updateById(board);
        return board;
    }

    public void deleteBoard(Long id) {
        requireBoard(id);
        boardMapper.deleteById(id);
    }

    private void validateBoard(ForeignBoardEntity board) {
        if (board.getProvider() == null || !PROVIDERS.contains(board.getProvider().strip().toLowerCase())) {
            throw new IllegalArgumentException("provider 只能是 greenhouse / lever / ashby");
        }
        board.setProvider(board.getProvider().strip().toLowerCase());
        if (board.getBoardToken() == null || !board.getBoardToken().strip().matches("[A-Za-z0-9._-]{1,100}")) {
            throw new IllegalArgumentException("board token 不合法（只能是字母、数字、点、下划线、连字符）");
        }
        board.setBoardToken(board.getBoardToken().strip());
        if (board.getCompanyName() == null || board.getCompanyName().isBlank()) {
            throw new IllegalArgumentException("公司名不能为空");
        }
        board.setCompanyName(board.getCompanyName().strip());
    }

    private ForeignBoardEntity requireBoard(Long id) {
        ForeignBoardEntity board = boardMapper.selectById(id);
        if (board == null) {
            throw new IllegalArgumentException("渠道不存在: " + id);
        }
        return board;
    }

    // ==================== 同步 ====================

    public record BoardSyncResult(Long boardId, String company, String provider, boolean success,
                                  int fetched, int added, int updated, int filtered, String error) {
    }

    public record SyncResult(int boards, int fetched, int added, int updated, int filtered,
                             List<BoardSyncResult> details) {
    }

    /**
     * 同步所有启用渠道（或指定一个）。单个渠道失败只记录 last_error，不影响其他渠道。
     * 已投递/已收藏的岗位只更新描述等字段，不回退状态；NEW/FILTERED 按最新过滤配置重判。
     */
    public SyncResult sync(Long boardId) {
        List<ForeignBoardEntity> boards = boardId != null
                ? List.of(requireBoard(boardId))
                : boardMapper.selectList(new LambdaQueryWrapper<ForeignBoardEntity>()
                        .eq(ForeignBoardEntity::getEnabled, 1));
        ForeignConfigEntity config = getConfig();
        List<String> locations = ForeignJobFilter.parseList(config.getLocations());
        List<String> include = ForeignJobFilter.parseList(config.getIncludeKeywords());
        List<String> exclude = ForeignJobFilter.parseList(config.getExcludeKeywords());

        List<BoardSyncResult> details = new ArrayList<>();
        int fetched = 0, added = 0, updated = 0, filtered = 0;
        for (ForeignBoardEntity board : boards) {
            try {
                ForeignBoardProvider provider = providers.stream()
                        .filter(p -> p.providerName().equals(board.getProvider()))
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException("未知 provider: " + board.getProvider()));
                List<ForeignJobPosting> postings = provider.fetchJobs(board.getBoardToken(), board.getCompanyName());
                int boardAdded = 0, boardUpdated = 0, boardFiltered = 0;
                for (ForeignJobPosting posting : postings) {
                    String reason = ForeignJobFilter.filterReason(posting, locations, include, exclude);
                    boolean pass = reason == null;
                    if (!pass) {
                        boardFiltered++;
                    }
                    ForeignJobEntity existing = jobMapper.selectOne(new LambdaQueryWrapper<ForeignJobEntity>()
                            .eq(ForeignJobEntity::getProvider, board.getProvider())
                            .eq(ForeignJobEntity::getExternalId, posting.externalId()));
                    if (existing == null) {
                        jobMapper.insert(toEntity(board, posting, pass ? "NEW" : "FILTERED"));
                        boardAdded++;
                    } else {
                        applyPosting(existing, board, posting);
                        if ("NEW".equals(existing.getStatus()) || "FILTERED".equals(existing.getStatus())) {
                            existing.setStatus(pass ? "NEW" : "FILTERED");
                        }
                        existing.setUpdatedAt(LocalDateTime.now());
                        jobMapper.updateById(existing);
                        boardUpdated++;
                    }
                }
                board.setLastSyncAt(LocalDateTime.now());
                board.setLastError(null);
                board.setUpdatedAt(LocalDateTime.now());
                boardMapper.updateById(board);
                details.add(new BoardSyncResult(board.getId(), board.getCompanyName(), board.getProvider(),
                        true, postings.size(), boardAdded, boardUpdated, boardFiltered, null));
                fetched += postings.size();
                added += boardAdded;
                updated += boardUpdated;
                filtered += boardFiltered;
                log.info("外资渠道同步完成 {}({}): 拉取 {} 新增 {} 更新 {} 过滤 {}",
                        board.getCompanyName(), board.getProvider(),
                        postings.size(), boardAdded, boardUpdated, boardFiltered);
            } catch (Exception e) {
                String error = rootMessage(e);
                board.setLastSyncAt(LocalDateTime.now());
                board.setLastError(error);
                board.setUpdatedAt(LocalDateTime.now());
                boardMapper.updateById(board);
                details.add(new BoardSyncResult(board.getId(), board.getCompanyName(), board.getProvider(),
                        false, 0, 0, 0, 0, error));
                log.warn("外资渠道同步失败 {}({}): {}", board.getCompanyName(), board.getProvider(), error);
            }
        }
        return new SyncResult(boards.size(), fetched, added, updated, filtered, details);
    }

    private ForeignJobEntity toEntity(ForeignBoardEntity board, ForeignJobPosting posting, String status) {
        ForeignJobEntity job = new ForeignJobEntity();
        applyPosting(job, board, posting);
        job.setStatus(status);
        job.setCreatedAt(LocalDateTime.now());
        job.setUpdatedAt(LocalDateTime.now());
        return job;
    }

    private void applyPosting(ForeignJobEntity job, ForeignBoardEntity board, ForeignJobPosting posting) {
        job.setProvider(board.getProvider());
        job.setExternalId(posting.externalId());
        job.setBoardToken(board.getBoardToken());
        job.setCompany(posting.company());
        job.setTitle(posting.title());
        job.setLocation(posting.location());
        job.setDepartment(posting.department());
        job.setJobUrl(posting.jobUrl());
        job.setApplyUrl(posting.applyUrl());
        job.setDescription(posting.description());
        job.setPostedAt(posting.postedAt());
    }

    // ==================== 岗位查询与状态 ====================

    public record PagedJobs(long total, int page, int size, List<ForeignJobEntity> items) {
    }

    public PagedJobs listJobs(String status, String company, String keyword, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        LambdaQueryWrapper<ForeignJobEntity> query = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            query.eq(ForeignJobEntity::getStatus, status.strip().toUpperCase());
        }
        if (company != null && !company.isBlank()) {
            query.like(ForeignJobEntity::getCompany, company.strip());
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.strip();
            query.and(q -> q.like(ForeignJobEntity::getTitle, kw)
                    .or().like(ForeignJobEntity::getDescription, kw)
                    .or().like(ForeignJobEntity::getLocation, kw));
        }
        Long total = jobMapper.selectCount(query);
        // 列表不带 description/cover_letter，避免一页几十个岗位把响应撑爆；详情接口再取全文
        query.select(ForeignJobEntity::getId, ForeignJobEntity::getProvider, ForeignJobEntity::getExternalId,
                        ForeignJobEntity::getBoardToken, ForeignJobEntity::getCompany, ForeignJobEntity::getTitle,
                        ForeignJobEntity::getLocation, ForeignJobEntity::getDepartment, ForeignJobEntity::getJobUrl,
                        ForeignJobEntity::getApplyUrl, ForeignJobEntity::getPostedAt, ForeignJobEntity::getMatchScore,
                        ForeignJobEntity::getMatchReason, ForeignJobEntity::getStatus, ForeignJobEntity::getApplyError,
                        ForeignJobEntity::getAppliedAt, ForeignJobEntity::getCreatedAt, ForeignJobEntity::getUpdatedAt)
                .orderByDesc(ForeignJobEntity::getMatchScore)
                .orderByDesc(ForeignJobEntity::getId)
                .last("LIMIT " + safeSize + " OFFSET " + (safePage - 1) * safeSize);
        return new PagedJobs(total == null ? 0 : total, safePage, safeSize, jobMapper.selectList(query));
    }

    public ForeignJobEntity getJob(Long id) {
        ForeignJobEntity job = jobMapper.selectById(id);
        if (job == null) {
            throw new IllegalArgumentException("岗位不存在: " + id);
        }
        return job;
    }

    public Map<String, Long> statusCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String status : TRANSITIONS.keySet()) {
            Long count = jobMapper.selectCount(new LambdaQueryWrapper<ForeignJobEntity>()
                    .eq(ForeignJobEntity::getStatus, status));
            counts.put(status, count == null ? 0 : count);
        }
        return counts;
    }

    public ForeignJobEntity transition(Long id, String targetStatus) {
        ForeignJobEntity job = getJob(id);
        String target = targetStatus == null ? "" : targetStatus.strip().toUpperCase();
        if (!TRANSITIONS.containsKey(target)) {
            throw new IllegalArgumentException("未知状态: " + targetStatus
                    + "（可选 " + String.join("/", TRANSITIONS.keySet()) + "）");
        }
        if (!target.equals(job.getStatus())
                && !TRANSITIONS.getOrDefault(job.getStatus(), Set.of()).contains(target)) {
            throw new IllegalArgumentException(
                    "不允许从 " + job.getStatus() + " 直接流转到 " + target);
        }
        job.setStatus(target);
        if ("APPLIED".equals(target) && job.getAppliedAt() == null) {
            job.setAppliedAt(LocalDateTime.now());
        }
        job.setUpdatedAt(LocalDateTime.now());
        jobMapper.updateById(job);
        return job;
    }

    // ==================== AI 匹配与 cover letter ====================

    public ForeignJobEntity match(Long id) {
        ForeignJobEntity job = getJob(id);
        ForeignProfileEntity profile = getProfile();
        if (profile.getSummary() == null || profile.getSummary().isBlank()) {
            throw new IllegalStateException("请先在申请人档案里填写个人摘要（summary），AI 才能打分");
        }
        String prompt = """
                You are evaluating how well a candidate fits a job opening.
                Reply with ONLY a JSON object, no markdown, in this exact shape:
                {"score": <integer 0-100>, "reason": "<one or two sentences in Chinese explaining the score, mentioning key matches and gaps>"}

                Candidate summary:
                %s

                Job: %s at %s (%s)
                Job description:
                %s
                """.formatted(profile.getSummary(), job.getTitle(), job.getCompany(),
                job.getLocation(), truncate(job.getDescription(), 6000));
        String reply = callAi(prompt);
        Matcher scoreMatcher = SCORE_PATTERN.matcher(reply);
        if (!scoreMatcher.find()) {
            throw new IllegalStateException("AI 返回里没有可解析的分数，原文: " + truncate(reply, 300));
        }
        int score = Math.min(100, Math.max(0, Integer.parseInt(scoreMatcher.group(1))));
        Matcher reasonMatcher = REASON_PATTERN.matcher(reply);
        job.setMatchScore(score);
        job.setMatchReason(reasonMatcher.find()
                ? reasonMatcher.group(1).replace("\\\"", "\"").replace("\\n", "\n")
                : truncate(reply, 500));
        job.setUpdatedAt(LocalDateTime.now());
        jobMapper.updateById(job);
        return job;
    }

    public ForeignJobEntity coverLetter(Long id) {
        ForeignJobEntity job = getJob(id);
        ForeignProfileEntity profile = getProfile();
        if (profile.getSummary() == null || profile.getSummary().isBlank()) {
            throw new IllegalStateException("请先在申请人档案里填写个人摘要（summary），AI 才能写 cover letter");
        }
        String prompt = """
                Write a concise, professional cover letter in English (250-350 words) for the job below.
                Use only facts from the candidate summary, do not invent employers, degrees, or metrics.
                No placeholders like [Your Name]; sign off with the candidate name if provided, otherwise end with "Best regards".
                Output only the cover letter text.

                Candidate name: %s
                Candidate summary:
                %s

                Job: %s at %s (%s)
                Job description:
                %s
                """.formatted(profile.getFullName() == null ? "" : profile.getFullName(),
                profile.getSummary(), job.getTitle(), job.getCompany(),
                job.getLocation(), truncate(job.getDescription(), 6000));
        String letter = callAi(prompt).strip();
        if (letter.isBlank()) {
            throw new IllegalStateException("AI 返回了空的 cover letter，请重试");
        }
        job.setCoverLetter(letter);
        job.setUpdatedAt(LocalDateTime.now());
        jobMapper.updateById(job);
        return job;
    }

    private String callAi(String prompt) {
        try {
            return aiService.sendRequest(prompt);
        } catch (IllegalStateException e) {
            // AiService 在 BASE_URL/API_KEY/MODEL 缺失时抛这个，给用户可操作的提示
            throw new IllegalStateException("AI 未配置（" + e.getMessage()
                    + "），请先在「连接设置」填写模型接口地址、密钥和模型名", e);
        }
    }

    // ==================== 投递 ====================

    public record ApplyResult(String status, boolean submitted, boolean autoSubmit,
                              List<String> filledFields, List<String> warnings,
                              String applyUrl, String message) {
    }

    /**
     * 投递：打开申请页预填。auto_submit=false 停在提交前（APPLYING，等用户确认后
     * 手动提交并在页面上标 APPLIED）；=true 点击提交成功才置 APPLIED。
     * 预填/提交失败落 FAILED + 原因；浏览器不可用同样落 FAILED 并在消息里给出手动路径。
     */
    public ApplyResult apply(Long id) {
        ForeignJobEntity job = getJob(id);
        ForeignProfileEntity profile = getProfile();
        if (profile.getFullName() == null || profile.getFullName().isBlank()
                || profile.getEmail() == null || profile.getEmail().isBlank()) {
            throw new IllegalStateException("请先在申请人档案里填写姓名和邮箱，再投递");
        }
        boolean autoSubmit = getConfig().getAutoSubmit() != null && getConfig().getAutoSubmit() == 1;
        try {
            ForeignApplyService.ApplyOutcome outcome = applyService.apply(job, profile, autoSubmit);
            job.setStatus(outcome.submitted() ? "APPLIED" : "APPLYING");
            job.setApplyError(null);
            if (outcome.submitted()) {
                job.setAppliedAt(LocalDateTime.now());
            }
            job.setUpdatedAt(LocalDateTime.now());
            jobMapper.updateById(job);
            String message = outcome.submitted()
                    ? "已自动提交申请"
                    : "表单已预填并停在提交前，请在打开的浏览器标签页检查（验证码/自定义问题需手动完成），确认无误后手动提交，再回来把状态标为已投递";
            return new ApplyResult(job.getStatus(), outcome.submitted(), autoSubmit,
                    outcome.filledFields(), outcome.warnings(), job.getApplyUrl(), message);
        } catch (Exception e) {
            String error = rootMessage(e);
            job.setStatus("FAILED");
            job.setApplyError(error);
            job.setUpdatedAt(LocalDateTime.now());
            jobMapper.updateById(job);
            log.warn("外资岗位投递失败 job={} {}: {}", job.getId(), job.getTitle(), error);
            return new ApplyResult("FAILED", false, autoSubmit, List.of(), List.of(), job.getApplyUrl(),
                    "投递预填失败: " + error + "。可打开申请页手动投递，cover letter 已保存在岗位详情里可复制");
        }
    }

    // ==================== 档案与配置（单行） ====================

    public ForeignProfileEntity getProfile() {
        List<ForeignProfileEntity> rows = profileMapper.selectList(null);
        if (rows == null || rows.isEmpty()) {
            ForeignProfileEntity profile = new ForeignProfileEntity();
            profile.setCreatedAt(LocalDateTime.now());
            profile.setUpdatedAt(LocalDateTime.now());
            profileMapper.insert(profile);
            return profile;
        }
        return rows.get(0);
    }

    public ForeignProfileEntity saveProfile(ForeignProfileEntity patch) {
        ForeignProfileEntity profile = getProfile();
        profile.setFullName(trim(patch.getFullName()));
        profile.setEmail(trim(patch.getEmail()));
        profile.setPhone(trim(patch.getPhone()));
        profile.setLinkedin(trim(patch.getLinkedin()));
        profile.setGithub(trim(patch.getGithub()));
        profile.setResumePath(trim(patch.getResumePath()));
        profile.setLocation(trim(patch.getLocation()));
        profile.setWorkAuthorization(trim(patch.getWorkAuthorization()));
        profile.setNoticePeriod(trim(patch.getNoticePeriod()));
        profile.setSalaryExpectation(trim(patch.getSalaryExpectation()));
        profile.setSummary(trim(patch.getSummary()));
        profile.setUpdatedAt(LocalDateTime.now());
        profileMapper.updateById(profile);
        return profile;
    }

    public ForeignConfigEntity getConfig() {
        List<ForeignConfigEntity> rows = configMapper.selectList(null);
        if (rows == null || rows.isEmpty()) {
            ForeignConfigEntity config = new ForeignConfigEntity();
            config.setIncludeKeywords("");
            config.setExcludeKeywords("");
            config.setLocations(DEFAULT_LOCATIONS);
            config.setAutoSubmit(0);
            config.setCreatedAt(LocalDateTime.now());
            config.setUpdatedAt(LocalDateTime.now());
            configMapper.insert(config);
            return config;
        }
        return rows.get(0);
    }

    public ForeignConfigEntity saveConfig(ForeignConfigEntity patch) {
        ForeignConfigEntity config = getConfig();
        if (patch.getIncludeKeywords() != null) {
            config.setIncludeKeywords(patch.getIncludeKeywords().strip());
        }
        if (patch.getExcludeKeywords() != null) {
            config.setExcludeKeywords(patch.getExcludeKeywords().strip());
        }
        if (patch.getLocations() != null) {
            config.setLocations(patch.getLocations().strip());
        }
        if (patch.getAutoSubmit() != null) {
            config.setAutoSubmit(patch.getAutoSubmit() == 0 ? 0 : 1);
        }
        config.setUpdatedAt(LocalDateTime.now());
        configMapper.updateById(config);
        return config;
    }

    public static final String DEFAULT_LOCATIONS =
            "China, Shanghai, Beijing, Shenzhen, Guangzhou, Hangzhou, Hong Kong, Remote, APAC, Singapore";

    private static String trim(String text) {
        return text == null ? null : text.strip();
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    private static String rootMessage(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        if (message == null || message.isBlank()) {
            return cause.getClass().getSimpleName();
        }
        // Playwright 异常带整段堆栈，落库/展示只保留前几行
        String trimmed = message.strip();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }
}
