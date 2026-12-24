package com.getjobs.application.controller;

import com.getjobs.application.service.ConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 配置控制器
 * 提供配置管理的REST API接口
 */
@Slf4j
@RestController
@RequestMapping("/api/config")
public class ConfigController {

    @Autowired
    private ConfigService configService;

    /** Keys whose values must never be returned by the API. */
    static final Set<String> SECRET_KEYS = Set.of("API_KEY", "HOOK_URL");

    /** Returned instead of a stored secret; sending it back means "unchanged". */
    static final String SECRET_MASK = "********";

    static boolean isSecretKey(String key) {
        return key != null && SECRET_KEYS.contains(key.toUpperCase());
    }

    static Map<String, String> maskSecrets(Map<String, String> configs) {
        Map<String, String> masked = new HashMap<>(configs);
        masked.replaceAll((key, value) ->
                isSecretKey(key) && value != null && !value.isBlank() ? SECRET_MASK : value);
        return masked;
    }

    /** Drop masked secrets from an update so saving the form keeps the stored value. */
    static Map<String, String> withoutMaskedSecrets(Map<String, String> configs) {
        Map<String, String> filtered = new HashMap<>(configs);
        filtered.entrySet().removeIf(e -> isSecretKey(e.getKey()) && SECRET_MASK.equals(e.getValue()));
        return filtered;
    }

    /**
     * 获取所有配置
     * @return 配置Map
     */
    @GetMapping
    public ResponseEntity<Map<String, Object>> getAllConfigs() {
        Map<String, Object> response = new HashMap<>();

        try {
            Map<String, String> configs = configService.getAllConfigsAsMap();

            response.put("success", true);
            response.put("data", maskSecrets(configs));
            response.put("message", "获取配置成功");

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取配置失败", e);
            response.put("success", false);
            response.put("message", "获取配置失败: " + e.getMessage());
            return ResponseEntity.internalServerError().body(response);
        }
    }

    /**
     * 根据配置键获取单个配置
     * @param key 配置键
     * @return 配置值
     */
    @GetMapping("/{key}")
    public ResponseEntity<Map<String, Object>> getConfigByKey(@PathVariable String key) {
        Map<String, Object> response = new HashMap<>();

        try {
            var config = configService.getConfigByKey(key);

            if (config != null) {
                response.put("success", true);
                if (isSecretKey(key) && config.getConfigValue() != null
                        && !config.getConfigValue().isBlank()) {
                    config.setConfigValue(SECRET_MASK);
                }
                response.put("data", config);
                response.put("message", "获取配置成功");
                return ResponseEntity.ok(response);
            } else {
                response.put("success", false);
                response.put("message", "配置不存在");
                return ResponseEntity.notFound().build();
            }

        } catch (Exception e) {
            log.error("获取配置失败: {}", key, e);
            response.put("success", false);
            response.put("message", "获取配置失败: " + e.getMessage());
            return ResponseEntity.internalServerError().body(response);
        }
    }

    /**
     * 批量更新配置
     * @param configMap 配置Map，key为config_key，value为config_value
     * @return 更新结果
     */
    @PostMapping
    public ResponseEntity<Map<String, Object>> batchUpdateConfigs(@RequestBody Map<String, String> configMap) {
        Map<String, Object> response = new HashMap<>();

        try {
            if (configMap == null || configMap.isEmpty()) {
                response.put("success", false);
                response.put("message", "配置数据不能为空");
                return ResponseEntity.badRequest().body(response);
            }

            int updateCount = configService.batchUpdateConfigs(withoutMaskedSecrets(configMap));

            response.put("success", true);
            response.put("message", "配置更新成功");
            response.put("updateCount", updateCount);

            log.info("批量更新配置成功，共更新 {} 项", updateCount);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("批量更新配置失败", e);
            response.put("success", false);
            response.put("message", "配置更新失败: " + e.getMessage());
            return ResponseEntity.internalServerError().body(response);
        }
    }

    /**
     * 更新单个配置
     * @param key 配置键
     * @param requestBody 请求体包含value
     * @return 更新结果
     */
    @PutMapping("/{key}")
    public ResponseEntity<Map<String, Object>> updateConfig(
            @PathVariable String key,
            @RequestBody Map<String, String> requestBody) {

        Map<String, Object> response = new HashMap<>();

        try {
            String value = requestBody.get("value");

            if (isSecretKey(key) && SECRET_MASK.equals(value)) {
                response.put("success", true);
                response.put("message", "配置未变更");
                return ResponseEntity.ok(response);
            }

            if (value == null) {
                response.put("success", false);
                response.put("message", "配置值不能为空");
                return ResponseEntity.badRequest().body(response);
            }

            boolean success = configService.updateConfig(key, value);

            if (success) {
                response.put("success", true);
                response.put("message", "配置更新成功");
                return ResponseEntity.ok(response);
            } else {
                response.put("success", false);
                response.put("message", "配置更新失败，配置键可能不存在");
                return ResponseEntity.badRequest().body(response);
            }

        } catch (Exception e) {
            log.error("更新配置失败: {}", key, e);
            response.put("success", false);
            response.put("message", "配置更新失败: " + e.getMessage());
            return ResponseEntity.internalServerError().body(response);
        }
    }

    /**
     * 健康检查接口
     * @return 服务状态
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> healthCheck() {
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("service", "ConfigController");
        response.put("status", "healthy");
        response.put("timestamp", System.currentTimeMillis());

        return ResponseEntity.ok(response);
    }
}
