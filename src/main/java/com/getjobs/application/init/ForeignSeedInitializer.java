package com.getjobs.application.init;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.getjobs.application.entity.ForeignBoardEntity;
import com.getjobs.application.mapper.ForeignBoardMapper;
import com.getjobs.application.service.ForeignJobService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 外资企业渠道种子：预置一批已实测公开 API 能返回岗位的公司 board。
 * 只补缺失的（按 provider+board_token 判重），已有库也能补上，
 * 用户删掉/停用的渠道不会被复活——但如果整张表被清空，种子会重新写入。
 * 档案种子为空、配置种子 auto_submit=false，由 ForeignJobService 首次读取时创建。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class ForeignSeedInitializer implements CommandLineRunner {

    /** provider, board_token, company_name —— 2026-12-24 逐个实测接口返回岗位后写入 */
    static final List<String[]> SEED_BOARDS = List.of(
            new String[]{"greenhouse", "stripe", "Stripe"},
            new String[]{"greenhouse", "gitlab", "GitLab"},
            new String[]{"greenhouse", "cloudflare", "Cloudflare"},
            new String[]{"greenhouse", "airbnb", "Airbnb"},
            new String[]{"lever", "palantir", "Palantir"},
            new String[]{"lever", "ro", "Ro"},
            new String[]{"ashby", "openai", "OpenAI"},
            new String[]{"ashby", "notion", "Notion"},
            new String[]{"ashby", "supabase", "Supabase"});

    private final ForeignBoardMapper boardMapper;
    private final ForeignJobService foreignJobService;

    @Override
    public void run(String... args) {
        try {
            seedBoards();
            // 确保配置/档案单行存在（默认值：地点白名单含中国/APAC/Remote，auto_submit 关闭）
            foreignJobService.getConfig();
            foreignJobService.getProfile();
        } catch (Exception e) {
            // 种子失败不能拖垮应用启动，外资页打开时还会再补
            log.warn("外资渠道种子初始化失败（不影响其他功能）: {}", e.getMessage());
        }
    }

    private void seedBoards() {
        Long total = boardMapper.selectCount(null);
        if (total != null && total > 0) {
            return; // 已有渠道（种子或用户维护），不重复写入、不复活用户删掉的
        }
        for (String[] seed : SEED_BOARDS) {
            Long existing = boardMapper.selectCount(new LambdaQueryWrapper<ForeignBoardEntity>()
                    .eq(ForeignBoardEntity::getProvider, seed[0])
                    .eq(ForeignBoardEntity::getBoardToken, seed[1]));
            if (existing != null && existing > 0) {
                continue;
            }
            ForeignBoardEntity board = new ForeignBoardEntity();
            board.setProvider(seed[0]);
            board.setBoardToken(seed[1]);
            board.setCompanyName(seed[2]);
            board.setEnabled(1);
            board.setCreatedAt(LocalDateTime.now());
            board.setUpdatedAt(LocalDateTime.now());
            boardMapper.insert(board);
        }
        log.info("已写入外资企业渠道种子 {} 家", SEED_BOARDS.size());
    }
}
