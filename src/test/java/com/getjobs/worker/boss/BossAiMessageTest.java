package com.getjobs.worker.boss;

import com.getjobs.application.entity.AiEntity;
import com.getjobs.application.service.AiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Exercises only prompt generation with a mocked AI service. No browser or network is used. */
class BossAiMessageTest {
    private AiService ai;
    private AiEntity settings;
    private Boss boss;

    @BeforeEach
    void setup() {
        ai = mock(AiService.class);
        settings = new AiEntity();
        settings.setIntroduce("候选人提高效率40%，保留%s和$1\\路径");
        when(ai.getAiConfig()).thenReturn(settings);
        when(ai.sendRequest(anyString())).thenReturn("您好，希望沟通。");
        boss = new Boss(null, ai, null);
        BossConfig config = new BossConfig();
        config.setSayHi("默认招呼语");
        boss.setConfig(config);
    }

    @Test
    void literalPercentDoesNotCrashOrCorruptInsertedArguments() throws Exception {
        settings.setPrompt("匹配度至少40%。个人：%s；关键词：%s；职位：%s；JD：%s；参考：%s；转义：%%；末尾%");
        generate();
        assertEquals("匹配度至少40%。个人：" + settings.getIntroduce()
                + "；关键词：Java；职位：开发工程师；JD：JD含50%、%s、%%和%1$s；参考：默认招呼语；转义：%；末尾%", request());
    }

    @Test
    void plainPromptStillReceivesCandidateAndJobContext() throws Exception {
        settings.setPrompt("只匹配达到40%的岗位，输出招呼语。");
        generate();
        String rendered = request();
        assertTrue(rendered.startsWith(settings.getPrompt()));
        assertTrue(rendered.contains("个人介绍：" + settings.getIntroduce()));
        assertTrue(rendered.contains("关键词：Java"));
        assertTrue(rendered.contains("职位名称：开发工程师"));
        assertTrue(rendered.contains("职位描述：JD含50%、%s、%%和%1$s"));
        assertTrue(rendered.contains("参考语：默认招呼语"));
    }

    @Test
    void positionalSlotsCanRepeatAndMixWithOrdinarySlots() throws Exception {
        settings.setPrompt("%4$s|%1$s|%s|%2$s|%s|%3$s|%5$s|%1$s");
        generate();
        assertEquals("JD含50%、%s、%%和%1$s|" + settings.getIntroduce() + "|" + settings.getIntroduce()
                + "|Java|Java|开发工程师|默认招呼语|" + settings.getIntroduce(), request());
    }

    @Test
    void blankPromptReceivesContext() throws Exception {
        settings.setPrompt("  ");
        generate();
        assertTrue(request().contains("职位描述：JD含50%、%s、%%和%1$s"));
    }

    @Test
    void nullPromptKeepsDefaultInstructions() throws Exception {
        settings.setPrompt(null);
        generate();
        assertTrue(request().contains("不超过60字"));
    }

    @Test
    void configFailureUsesFallbackGreeting() throws Exception {
        when(ai.getAiConfig()).thenThrow(new IllegalStateException("test failure"));
        Object decision = generate();
        assertEquals("默认招呼语", component(decision, "message"));
        assertEquals(false, component(decision, "skipCurrentJob"));
        verify(ai, never()).sendRequest(anyString());
    }

    @Test
    void truePrefixIsRemovedFromGreeting() throws Exception {
        when(ai.sendRequest(anyString())).thenReturn("true，您好，希望沟通。");
        assertEquals("您好，希望沟通。", component(generate(), "message"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "'TRUE: 您好',您好", "'true 您好',您好", "true,默认招呼语",
            "'   ',默认招呼语", "trueValue,trueValue", "'您好，true 是标记', '您好，true 是标记'"
    })
    void handlesDecisionPrefixesWithoutRemovingOrdinaryText(String response, String expected) throws Exception {
        when(ai.sendRequest(anyString())).thenReturn(response);
        assertEquals(expected, component(generate(), "message"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"false", " FALSE。 ", "`false`", "\"false\"!"})
    void standaloneFalseStillRejectsOnlyCurrentJob(String response) throws Exception {
        when(ai.sendRequest(anyString())).thenReturn(response);
        Object decision = generate();
        assertEquals(true, component(decision, "skipCurrentJob"));
        assertNull(component(decision, "message"));
    }

    @Test
    void nullResponseUsesFallback() throws Exception {
        when(ai.sendRequest(anyString())).thenReturn(null);
        assertEquals("默认招呼语", component(generate(), "message"));
    }

    @Test
    void requestFailureUsesFallback() throws Exception {
        when(ai.sendRequest(anyString())).thenThrow(new IllegalStateException("test request failure"));
        assertEquals("默认招呼语", component(generate(), "message"));
    }

    @Test
    void unsupportedDirectivesStayLiteralAndMissingSlotsAreAppended() throws Exception {
        settings.setPrompt("%1$s|%d|%0$s|%6$s|%999999999999$s|%%s|%");
        generate();
        assertEquals(settings.getIntroduce() + "|%d|%0$s|%6$s|%999999999999$s|%s|%"
                + "\n关键词：Java\n职位名称：开发工程师\n职位描述：JD含50%、%s、%%和%1$s\n参考语：默认招呼语", request());
    }

    @Test
    void extraOrdinarySlotsRemainLiteral() throws Exception {
        settings.setPrompt("%s|%s|%s|%s|%s|%s");
        generate();
        assertEquals(settings.getIntroduce() + "|Java|开发工程师|JD含50%、%s、%%和%1$s|默认招呼语|%s", request());
    }

    private Object component(Object decision, String name) throws Exception {
        var accessor = decision.getClass().getDeclaredMethod(name);
        accessor.setAccessible(true);
        return accessor.invoke(decision);
    }

    private Object generate() throws Exception {
        var method = Boss.class.getDeclaredMethod("generateAiMessage", String.class, String.class, String.class);
        method.setAccessible(true);
        return method.invoke(boss, "Java", "开发工程师", "JD含50%、%s、%%和%1$s");
    }

    private String request() {
        var captor = ArgumentCaptor.forClass(String.class);
        verify(ai).sendRequest(captor.capture());
        return captor.getValue();
    }
}
