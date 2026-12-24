package com.getjobs.application.controller;

import com.getjobs.application.entity.ForeignBoardEntity;
import com.getjobs.application.entity.ForeignConfigEntity;
import com.getjobs.application.entity.ForeignJobEntity;
import com.getjobs.application.entity.ForeignProfileEntity;
import com.getjobs.application.service.ForeignJobService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 外资企业岗位接口：渠道管理、同步、岗位列表/状态、AI 匹配、cover letter、投递、档案与配置。
 * 路由前缀 /api/foreign，响应风格与现有 controller 一致（success/message/data）。
 */
@Slf4j
@RestController
@RequestMapping("/api/foreign")
@RequiredArgsConstructor
public class ForeignController {

    private final ForeignJobService foreignJobService;

    // ==================== 渠道 ====================

    @GetMapping("/boards")
    public ResponseEntity<Map<String, Object>> listBoards() {
        return ok(foreignJobService.listBoards());
    }

    @PostMapping("/boards")
    public ResponseEntity<Map<String, Object>> createBoard(@RequestBody ForeignBoardEntity board) {
        try {
            return ok(foreignJobService.createBoard(board));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @PutMapping("/boards/{id}")
    public ResponseEntity<Map<String, Object>> updateBoard(@PathVariable("id") Long id,
                                                           @RequestBody ForeignBoardEntity patch) {
        try {
            return ok(foreignJobService.updateBoard(id, patch));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @DeleteMapping("/boards/{id}")
    public ResponseEntity<Map<String, Object>> deleteBoard(@PathVariable("id") Long id) {
        try {
            foreignJobService.deleteBoard(id);
            return ok(Map.of("deleted", id));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    /** 同步全部启用渠道；传 boardId 只同步一家（验证/补拉用） */
    @PostMapping("/sync")
    public ResponseEntity<Map<String, Object>> sync(
            @RequestParam(value = "boardId", required = false) Long boardId) {
        try {
            return ok(foreignJobService.sync(boardId));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    // ==================== 岗位 ====================

    @GetMapping("/jobs")
    public ResponseEntity<Map<String, Object>> listJobs(
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "company", required = false) String company,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return ok(foreignJobService.listJobs(status, company, keyword, page, size));
    }

    @GetMapping("/jobs/stats")
    public ResponseEntity<Map<String, Object>> stats() {
        return ok(foreignJobService.statusCounts());
    }

    @GetMapping("/jobs/{id}")
    public ResponseEntity<Map<String, Object>> getJob(@PathVariable("id") Long id) {
        try {
            return ok(foreignJobService.getJob(id));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @PatchMapping("/jobs/{id}/status")
    public ResponseEntity<Map<String, Object>> transition(@PathVariable("id") Long id,
                                                          @RequestBody Map<String, String> body) {
        try {
            ForeignJobEntity job = foreignJobService.transition(id, body.get("status"));
            return ok(job);
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @PostMapping("/jobs/{id}/match")
    public ResponseEntity<Map<String, Object>> match(@PathVariable("id") Long id) {
        try {
            return ok(foreignJobService.match(id));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return badRequest(e);
        }
    }

    @PostMapping("/jobs/{id}/cover-letter")
    public ResponseEntity<Map<String, Object>> coverLetter(@PathVariable("id") Long id) {
        try {
            return ok(foreignJobService.coverLetter(id));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return badRequest(e);
        }
    }

    @PostMapping("/jobs/{id}/apply")
    public ResponseEntity<Map<String, Object>> apply(@PathVariable("id") Long id) {
        try {
            ForeignJobService.ApplyResult result = foreignJobService.apply(id);
            // 预填失败也返回 200 + status=FAILED，前端按状态展示并给出手动投递入口
            return ResponseEntity.ok(Map.of(
                    "success", !"FAILED".equals(result.status()),
                    "message", result.message(),
                    "data", result));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return badRequest(e);
        }
    }

    // ==================== 档案与配置 ====================

    @GetMapping("/profile")
    public ResponseEntity<Map<String, Object>> getProfile() {
        return ok(foreignJobService.getProfile());
    }

    @PutMapping("/profile")
    public ResponseEntity<Map<String, Object>> saveProfile(@RequestBody ForeignProfileEntity profile) {
        return ok(foreignJobService.saveProfile(profile));
    }

    @GetMapping("/config")
    public ResponseEntity<Map<String, Object>> getConfig() {
        return ok(foreignJobService.getConfig());
    }

    @PutMapping("/config")
    public ResponseEntity<Map<String, Object>> saveConfig(@RequestBody ForeignConfigEntity config) {
        return ok(foreignJobService.saveConfig(config));
    }

    private ResponseEntity<Map<String, Object>> ok(Object data) {
        return ResponseEntity.ok(Map.of("success", true, "data", data));
    }

    private ResponseEntity<Map<String, Object>> badRequest(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("success", false, "message", e.getMessage()));
    }
}
