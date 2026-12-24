package com.getjobs.application.service;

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
import com.getjobs.worker.foreign.ForeignJobPosting;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 同步去重/过滤、状态流转、AI 未配置时的错误路径 */
class ForeignJobServiceTest {

    private ForeignBoardMapper boardMapper;
    private ForeignJobMapper jobMapper;
    private ForeignProfileMapper profileMapper;
    private ForeignConfigMapper configMapper;
    private AiService aiService;
    private ForeignJobService service;

    private static ForeignJobPosting posting(String id, String location) {
        return new ForeignJobPosting(id, "Acme", "Backend Engineer", location, "Eng",
                "https://example.com/" + id, "https://example.com/" + id + "/apply",
                "Java role", "2026-12-01");
    }

    @BeforeEach
    void setUp() {
        boardMapper = mock(ForeignBoardMapper.class);
        jobMapper = mock(ForeignJobMapper.class);
        profileMapper = mock(ForeignProfileMapper.class);
        configMapper = mock(ForeignConfigMapper.class);
        aiService = mock(AiService.class);

        ForeignBoardProvider fakeProvider = new ForeignBoardProvider() {
            @Override
            public String providerName() {
                return "greenhouse";
            }

            @Override
            public List<ForeignJobPosting> fetchJobs(String boardToken, String companyName) {
                return List.of(posting("1", "Singapore"), posting("2", "Austin, TX"));
            }
        };
        service = new ForeignJobService(boardMapper, jobMapper, profileMapper, configMapper,
                List.of(fakeProvider), aiService, mock(ForeignApplyService.class));

        ForeignConfigEntity config = new ForeignConfigEntity();
        config.setId(1L);
        config.setLocations(ForeignJobService.DEFAULT_LOCATIONS);
        config.setIncludeKeywords("");
        config.setExcludeKeywords("");
        config.setAutoSubmit(0);
        when(configMapper.selectList(null)).thenReturn(List.of(config));

        ForeignBoardEntity board = new ForeignBoardEntity();
        board.setId(1L);
        board.setProvider("greenhouse");
        board.setBoardToken("acme");
        board.setCompanyName("Acme");
        board.setEnabled(1);
        when(boardMapper.selectList(any())).thenReturn(List.of(board));
    }

    @Test
    void syncInsertsNewAndMarksFiltered() {
        when(jobMapper.selectOne(any())).thenReturn(null);

        ForeignJobService.SyncResult result = service.sync(null);

        assertEquals(2, result.fetched());
        assertEquals(2, result.added());
        assertEquals(0, result.updated());
        assertEquals(1, result.filtered());
        ArgumentCaptor<ForeignJobEntity> captor = ArgumentCaptor.forClass(ForeignJobEntity.class);
        verify(jobMapper, times(2)).insert(captor.capture());
        assertEquals("NEW", captor.getAllValues().get(0).getStatus());
        assertEquals("FILTERED", captor.getAllValues().get(1).getStatus());
    }

    @Test
    void syncUpdatesExistingWithoutResettingAppliedStatus() {
        ForeignJobEntity existing = new ForeignJobEntity();
        existing.setId(10L);
        existing.setProvider("greenhouse");
        existing.setExternalId("1");
        existing.setStatus("APPLIED");
        ForeignJobEntity existingFiltered = new ForeignJobEntity();
        existingFiltered.setId(11L);
        existingFiltered.setProvider("greenhouse");
        existingFiltered.setExternalId("2");
        existingFiltered.setStatus("NEW");
        when(jobMapper.selectOne(any())).thenReturn(existing, existingFiltered);

        ForeignJobService.SyncResult result = service.sync(null);

        assertEquals(0, result.added());
        assertEquals(2, result.updated());
        // 已投递的不回退；NEW 的按最新过滤结果重判为 FILTERED
        assertEquals("APPLIED", existing.getStatus());
        assertEquals("FILTERED", existingFiltered.getStatus());
        verify(jobMapper, times(2)).updateById(any(ForeignJobEntity.class));
    }

    @Test
    void syncFailureOfOneBoardDoesNotBreakOthers() {
        ForeignBoardEntity broken = new ForeignBoardEntity();
        broken.setId(2L);
        broken.setProvider("lever");
        broken.setBoardToken("nope");
        broken.setCompanyName("Broken Co");
        broken.setEnabled(1);
        ForeignBoardEntity good = new ForeignBoardEntity();
        good.setId(1L);
        good.setProvider("greenhouse");
        good.setBoardToken("acme");
        good.setCompanyName("Acme");
        good.setEnabled(1);
        when(boardMapper.selectList(any())).thenReturn(List.of(broken, good));
        when(jobMapper.selectOne(any())).thenReturn(null);

        ForeignJobService.SyncResult result = service.sync(null);

        assertEquals(2, result.boards());
        assertEquals(2, result.added());
        assertEquals(1, result.details().stream().filter(d -> !d.success()).count());
        assertTrue(broken.getLastError().contains("未知 provider"));
    }

    @Test
    void statusTransitionsAreValidated() {
        ForeignJobEntity job = new ForeignJobEntity();
        job.setId(5L);
        job.setStatus("NEW");
        when(jobMapper.selectById(5L)).thenReturn(job);

        service.transition(5L, "SHORTLISTED");
        assertEquals("SHORTLISTED", job.getStatus());

        // NEW 不能直接跳到 APPLIED（必须经过投递流程或 APPLYING）
        job.setStatus("NEW");
        assertThrows(IllegalArgumentException.class, () -> service.transition(5L, "APPLIED"));
        assertThrows(IllegalArgumentException.class, () -> service.transition(5L, "WHATEVER"));
    }

    @Test
    void matchFailsClearlyWhenAiNotConfigured() {
        ForeignJobEntity job = new ForeignJobEntity();
        job.setId(5L);
        job.setTitle("Backend Engineer");
        job.setCompany("Acme");
        job.setDescription("Java");
        when(jobMapper.selectById(5L)).thenReturn(job);
        ForeignProfileEntity profile = new ForeignProfileEntity();
        profile.setSummary("Java developer");
        when(profileMapper.selectList(null)).thenReturn(List.of(profile));
        when(aiService.sendRequest(any())).thenThrow(new IllegalStateException("缺少必要配置: API_KEY"));

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> service.match(5L));
        assertTrue(error.getMessage().contains("AI 未配置"), error.getMessage());
    }

    @Test
    void matchParsesScoreAndReason() {
        ForeignJobEntity job = new ForeignJobEntity();
        job.setId(5L);
        job.setTitle("Backend Engineer");
        job.setCompany("Acme");
        job.setDescription("Java");
        when(jobMapper.selectById(5L)).thenReturn(job);
        ForeignProfileEntity profile = new ForeignProfileEntity();
        profile.setSummary("Java developer");
        when(profileMapper.selectList(null)).thenReturn(List.of(profile));
        when(aiService.sendRequest(any())).thenReturn("{\"score\": 82, \"reason\": \"技能匹配\"}");

        ForeignJobEntity matched = service.match(5L);
        assertEquals(82, matched.getMatchScore());
        assertEquals("技能匹配", matched.getMatchReason());
    }
}
