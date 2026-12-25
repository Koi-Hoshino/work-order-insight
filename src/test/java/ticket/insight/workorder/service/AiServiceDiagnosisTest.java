package ticket.insight.workorder.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ticket.insight.workorder.entity.Ticket;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 诊断阶段的安全门禁与引用校验。纯逻辑，不依赖数据库与模型接口。
 */
class AiServiceDiagnosisTest {

    private final AiService aiService = new AiService();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("高风险且未核实的工单会被拦截诊断")
    void riskBlockedWhenHighAndUnverified() {
        Ticket ticket = new Ticket();
        ticket.setRiskLevel("HIGH");
        ticket.setRiskVerified(0);
        assertTrue(aiService.isRiskBlocked(ticket));

        ticket.setRiskVerified(1);
        assertFalse(aiService.isRiskBlocked(ticket));

        ticket.setRiskLevel("LOW");
        ticket.setRiskVerified(0);
        assertFalse(aiService.isRiskBlocked(ticket));
    }

    @Test
    @DisplayName("越界、空、非数字的引用会被过滤，无有效证据的原因被丢弃")
    void parseCausesDropsInvalidEvidence() throws Exception {
        String json = "{\"causes\":["
                + "{\"cause\":\"色标传感器镜面被遮挡\",\"evidence\":[1,9],\"steps\":\"清洁镜面\",\"confidence\":\"高\"},"
                + "{\"cause\":\"缺少有效证据的原因\",\"evidence\":[0,3],\"steps\":\"无效\",\"confidence\":\"中\"},"
                + "{\"cause\":\"\",\"evidence\":[1],\"steps\":\"空原因\"},"
                + "{\"cause\":\"薄膜张力设置不当\",\"evidence\":[2,2],\"steps\":\"调整张力\",\"confidence\":\"中\"}"
                + "]}";
        JsonNode node = mapper.readTree(json).path("causes");
        List<Map<String, Object>> causes = aiService.parseCauses(node, 2);

        assertEquals(2, causes.size());
        assertEquals("色标传感器镜面被遮挡", causes.get(0).get("cause"));
        assertEquals(List.of(1), causes.get(0).get("evidence"));
        assertEquals("薄膜张力设置不当", causes.get(1).get("cause"));
        assertEquals(List.of(2), causes.get(1).get("evidence"));
    }

    @Test
    @DisplayName("最多返回 3 条候选原因")
    void parseCausesLimitsToThree() throws Exception {
        String json = "{\"causes\":["
                + "{\"cause\":\"A\",\"evidence\":[1]},"
                + "{\"cause\":\"B\",\"evidence\":[1]},"
                + "{\"cause\":\"C\",\"evidence\":[1]},"
                + "{\"cause\":\"D\",\"evidence\":[1]}"
                + "]}";
        List<Map<String, Object>> causes = aiService.parseCauses(mapper.readTree(json).path("causes"), 1);
        assertEquals(3, causes.size());
    }
}
