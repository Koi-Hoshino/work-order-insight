package ticket.insight.workorder.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 高风险关键词与否定词的判定规则。纯逻辑，不依赖数据库与模型接口。
 */
class AiServiceRiskTest {

    private final AiService aiService = new AiService();

    @Test
    @DisplayName("直接描述风险现象时命中对应关键词")
    void matchDirectRiskWord() {
        assertEquals("冒烟", aiService.matchRiskWord("设备封口处冒烟，膜被烫化"));
        assertEquals("漏电", aiService.matchRiskWord("机壳漏电，手碰到有麻感"));
    }

    @Test
    @DisplayName("否定词在关键词前六个字内时不判为高风险")
    void ignoreNegatedRiskWord() {
        assertNull(aiService.matchRiskWord("没有闻到焦糊味"));
        assertNull(aiService.matchRiskWord("未发现漏电现象"));
        assertNull(aiService.matchRiskWord("已排除冒烟可能"));
    }

    @Test
    @DisplayName("同句里既有否定又有真实命中时仍判为高风险")
    void matchWhenNegatedAndRealCoexist() {
        assertEquals("冒烟", aiService.matchRiskWord("上次维修出现过冒烟，本次运行稳定"));
        assertEquals("焦糊", aiService.matchRiskWord("没有冒烟，但有焦糊味"));
    }

    @Test
    @DisplayName("没有任何风险词时返回空")
    void matchNothing() {
        assertNull(aiService.matchRiskWord("封口不牢，一撕就开"));
        assertNull(aiService.matchRiskWord(null));
    }
}
